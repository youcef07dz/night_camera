package com.f2w.nightcam2027.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.StreamConfigurationMap
import android.media.ImageReader
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Range
import android.util.Size
import android.view.Surface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure Camera2 manual engine engineered specifically for ARMv7 low-light photography and video.
 * Key feature: force-stops, aborts in-flight captures, and rebuilds either the CaptureSession
 * or the entire CameraDevice whenever shutter speed changes so long exposures never lag when
 * returning to faster speeds.
 */
class Camera2Engine(
    private val context: Context,
    private val listener: EngineListener
) {

    interface EngineListener {
        fun onCapabilitiesUpdated(capabilities: CameraCapabilities)
        fun onFeedStatusChanged(status: FeedStatus)
        fun onLiveTelemetry(shutterNs: Long?, iso: Int?)
        fun onShutterFlushed(durationMs: Long)
        fun onPhotoCaptured(jpegBytes: ByteArray, jpegOrientation: Int, shutterLabel: String, isoLabel: String)
        fun onVideoSaved(item: CaptureMediaItem)
        fun onError(message: String)
    }

    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val opMutex = Mutex()

    private var handlerThread: HandlerThread? = null
    private var bgHandler: Handler? = null

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var deviceClosedLatch: CountDownLatch? = null
    private var sessionClosedLatch: CountDownLatch? = null
    private var imageReader: ImageReader? = null
    private var mediaRecorder: MediaRecorder? = null
    private var activeVideoPfd: ParcelFileDescriptor? = null
    private var activeVideoFile: File? = null
    private var activeVideoUri: Uri? = null
    private var activeVideoFileName: String = ""
    private var activeVideoQuality: VideoQuality = VideoQuality.P1080
    private var activeVideoHasAudio: Boolean = false
    private var recordingTimerJob: Job? = null
    private var longExposureJob: Job? = null

    @Volatile private var previewSurface: Surface? = null
    @Volatile private var currentCameraId: String? = null
    @Volatile private var currentCharacteristics: CameraCharacteristics? = null
    @Volatile private var capabilities: CameraCapabilities = CameraCapabilities()
    @Volatile private var previewMinFrameDurationNs: Long = 33_333_333L // Safe 30fps default
    @Volatile private var isRecording: Boolean = false
    @Volatile private var isEngineStarted: Boolean = false
    @Volatile private var isOpeningOrOpen: Boolean = false
    @Volatile private var activeFlushToken: Int = 0
    @Volatile private var consecutiveCaptureFailures: Int = 0

    // Live manual parameters
    @Volatile private var shutterNs: Long? = null
    @Volatile private var iso: Int? = null
    @Volatile private var zoomRatio: Float = 1.0f
    @Volatile private var torchEnabled: Boolean = false
    @Volatile private var lightEnhance: Float = 0.35f
    @Volatile private var captureMode: CaptureMode = CaptureMode.NIGHT
    @Volatile private var videoQuality: VideoQuality = VideoQuality.P1080
    @Volatile private var videoFps: VideoFps = VideoFps.FPS_30
    @Volatile private var resetMode: ShutterResetMode = ShutterResetMode.SESSION_FLUSH

    @Volatile private var lastMeteredShutterNs: Long = 1_000_000_000L / 30L
    @Volatile private var lastMeteredIso: Int = 400
    @Volatile private var activeDisplayRotation: Int = Surface.ROTATION_0
    @Volatile private var pendingFocusRect: MeteringRectangle? = null

    private var lastTelemetryEmitMs = 0L

    fun startThread() {
        if (handlerThread == null) {
            handlerThread = HandlerThread("NoctisCamera2").apply { start() }
            bgHandler = Handler(handlerThread!!.looper)
        }
    }

    fun attachPreviewSurface(surface: Surface) {
        previewSurface = surface
        if (isEngineStarted) {
            engineScope.launch {
                opMutex.withLock {
                    if (cameraDevice == null) {
                        openCameraInternal(preferredBack = capabilities.isBackFacing)
                    } else if (!isRecording && surface.isValid) {
                        val ok = rebuildPreviewSessionInternal(showStatus = false)
                        if (ok) listener.onFeedStatusChanged(FeedStatus.Live)
                    }
                }
            }
        }
    }

    fun detachPreviewSurface() {
        previewSurface = null
    }

    fun start(preferredBack: Boolean = true) {
        startThread()
        isEngineStarted = true
        engineScope.launch {
            opMutex.withLock {
                // Idempotent guard: avoid triple-opening camera during Activity onCreate + ON_RESUME
                if (cameraDevice != null && capabilities.isBackFacing == preferredBack) {
                    if (captureSession == null && previewSurface?.isValid == true) {
                        val ok = rebuildPreviewSessionInternal(showStatus = false)
                        if (ok) listener.onFeedStatusChanged(FeedStatus.Live)
                    }
                    return@withLock
                }
                if (isOpeningOrOpen && cameraDevice != null) {
                    return@withLock
                }
                openCameraInternal(preferredBack)
            }
        }
    }

    fun stop() {
        isEngineStarted = false
        recordingTimerJob?.cancel()
        longExposureJob?.cancel()
        engineScope.launch {
            opMutex.withLock {
                if (isRecording) {
                    stopRecordingInternal(discard = false)
                }
                closeSessionAndDeviceInternal()
                listener.onFeedStatusChanged(FeedStatus.Idle)
            }
        }
    }

    fun destroy() {
        isEngineStarted = false
        recordingTimerJob?.cancel()
        longExposureJob?.cancel()
        engineScope.launch {
            opMutex.withLock {
                if (isRecording) {
                    stopRecordingInternal(discard = false)
                }
                closeSessionAndDeviceInternal()
            }
            handlerThread?.quitSafely()
            handlerThread = null
            bgHandler = null
            engineScope.cancel()
        }
    }

    fun switchCamera() {
        val targetBack = !capabilities.isBackFacing
        engineScope.launch {
            opMutex.withLock {
                if (isRecording) return@withLock
                listener.onFeedStatusChanged(FeedStatus.Resetting("SWITCHING LENS…"))
                closeSessionAndDeviceInternal()
                openCameraInternal(targetBack)
            }
        }
    }

    fun updateDisplayRotation(rotation: Int) {
        activeDisplayRotation = rotation
    }

    fun updateResetMode(mode: ShutterResetMode) {
        resetMode = mode
    }

    fun updateMode(mode: CaptureMode) {
        captureMode = mode
        if (!isRecording && cameraDevice != null && previewSurface != null) {
            engineScope.launch {
                opMutex.withLock {
                    applyRepeatingRequestSafe()
                }
            }
        }
    }

    fun updateVideoSettings(quality: VideoQuality, fps: VideoFps) {
        videoQuality = quality
        videoFps = fps
        if (!isRecording && cameraDevice != null && captureMode == CaptureMode.VIDEO) {
            engineScope.launch {
                opMutex.withLock {
                    applyRepeatingRequestSafe()
                }
            }
        }
    }

    /**
     * Signature feature: whenever shutter speed changes, force-stop and flush the camera feed
     * so long-exposure buffers (e.g. 4s-30s) never clog or lag when returning to fast speeds (e.g. 1/60s).
     */
    fun setShutterSpeed(newShutterNs: Long?, forceFlush: Boolean) {
        shutterNs = newShutterNs
        if (newShutterNs != null && newShutterNs > 0L) {
            lastMeteredShutterNs = newShutterNs
        }
        val token = ++activeFlushToken
        engineScope.launch {
            if (token != activeFlushToken) return@launch
            opMutex.withLock {
                if (token != activeFlushToken) return@withLock
                if (cameraDevice == null || previewSurface == null) return@withLock

                if (isRecording) {
                    // Never tear down MediaRecorder mid-recording; just update repeating request safely
                    applyRepeatingRequestSafe()
                    return@withLock
                }

                if (forceFlush) {
                    val startMs = System.currentTimeMillis()
                    val label = if (newShutterNs == null) "AUTO" else ShutterFormatters.formatShutter(newShutterNs)
                    listener.onFeedStatusChanged(
                        FeedStatus.Resetting(
                            if (resetMode == ShutterResetMode.FULL_DEVICE_REOPEN) {
                                "REOPENING CAM ($label)…"
                            } else {
                                "FLUSHING FEED ($label)…"
                            }
                        )
                    )
                    if (resetMode == ShutterResetMode.FULL_DEVICE_REOPEN) {
                        val back = capabilities.isBackFacing
                        closeSessionAndDeviceInternal()
                        // Brief hardware settle for older ARMv7 ISP/HAL drivers after onClosed()
                        delay(120L)
                        openCameraInternal(back)
                    } else {
                        val rebuilt = forceAbortAndRebuildSessionInternal()
                        if (!rebuilt) {
                            // Automatic recovery fallback if session flush failed on a quirky HAL
                            listener.onFeedStatusChanged(FeedStatus.Resetting("RECOVERING CAM…"))
                            val back = capabilities.isBackFacing
                            closeSessionAndDeviceInternal()
                            delay(140L)
                            openCameraInternal(back)
                        }
                    }
                    val elapsed = System.currentTimeMillis() - startMs
                    listener.onShutterFlushed(elapsed)
                    if (captureSession != null) {
                        listener.onFeedStatusChanged(FeedStatus.Live)
                    } else {
                        listener.onError("Camera feed could not restart — tap refresh")
                        listener.onFeedStatusChanged(FeedStatus.Error("Feed stopped"))
                    }
                } else {
                    applyRepeatingRequestSafe()
                }
            }
        }
    }

    /**
     * Manual hard refresh trigger from the top HUD button.
     */
    fun manualHardFlush() {
        engineScope.launch {
            opMutex.withLock {
                if (isRecording) return@withLock
                val startMs = System.currentTimeMillis()
                listener.onFeedStatusChanged(FeedStatus.Resetting("HARD RESET…"))
                val back = capabilities.isBackFacing
                closeSessionAndDeviceInternal()
                delay(90L)
                openCameraInternal(back)
                listener.onShutterFlushed(System.currentTimeMillis() - startMs)
            }
        }
    }

    fun setIso(newIso: Int?) {
        iso = newIso
        if (newIso != null) lastMeteredIso = newIso
        engineScope.launch {
            opMutex.withLock {
                applyRepeatingRequestSafe()
            }
        }
    }

    fun setZoom(newZoom: Float) {
        zoomRatio = newZoom.coerceIn(1.0f, capabilities.maxDigitalZoom.coerceAtLeast(1.0f))
        engineScope.launch {
            opMutex.withLock {
                applyRepeatingRequestSafe()
            }
        }
    }

    fun setTorch(enabled: Boolean) {
        torchEnabled = enabled
        engineScope.launch {
            opMutex.withLock {
                applyRepeatingRequestSafe()
            }
        }
    }

    fun setLightEnhance(level: Float) {
        lightEnhance = level.coerceIn(0f, 1f)
        // Also nudge hardware AE compensation gently when in Auto mode for cleaner real signal
        if (shutterNs == null && iso == null) {
            engineScope.launch {
                opMutex.withLock {
                    applyRepeatingRequestSafe()
                }
            }
        }
    }

    fun triggerTapToFocus(normX: Float, normY: Float) {
        val chars = currentCharacteristics ?: return
        val activeArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return
        val x = (normX.coerceIn(0.05f, 0.95f) * activeArray.width()).roundToInt()
        val y = (normY.coerceIn(0.05f, 0.95f) * activeArray.height()).roundToInt()
        val halfBox = (min(activeArray.width(), activeArray.height()) * 0.08f).roundToInt().coerceAtLeast(40)
        val rect = Rect(
            (x - halfBox).coerceIn(activeArray.left, activeArray.right - 1),
            (y - halfBox).coerceIn(activeArray.top, activeArray.bottom - 1),
            (x + halfBox).coerceIn(activeArray.left + 1, activeArray.right),
            (y + halfBox).coerceIn(activeArray.top + 1, activeArray.bottom)
        )
        pendingFocusRect = MeteringRectangle(rect, MeteringRectangle.METERING_WEIGHT_MAX - 1)

        engineScope.launch {
            opMutex.withLock {
                val device = cameraDevice ?: return@withLock
                val session = captureSession ?: return@withLock
                val preview = previewSurface ?: return@withLock
                try {
                    val template = if (isRecording) CameraDevice.TEMPLATE_RECORD else CameraDevice.TEMPLATE_PREVIEW
                    val builder = device.createCaptureRequest(template)
                    builder.addTarget(preview)
                    if (isRecording) {
                        mediaRecorder?.surface?.let { builder.addTarget(it) }
                    }
                    configureCommonRequestParams(builder, isStillCapture = false)
                    val maxAfRegions = chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF) ?: 0
                    if (maxAfRegions > 0) {
                        pendingFocusRect?.let { mr ->
                            builder.set(CaptureRequest.CONTROL_AF_REGIONS, arrayOf(mr))
                        }
                    }
                    builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO)
                    builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_START)
                    session.capture(builder.build(), captureCallback, bgHandler)
                    applyRepeatingRequestSafe()
                } catch (_: Exception) {
                    // Ignore focus errors on fixed-focus lenses
                }
            }
        }
    }

    fun capturePhoto() {
        engineScope.launch {
            opMutex.withLock {
                val device = cameraDevice ?: return@withLock
                val session = captureSession ?: return@withLock
                val reader = imageReader ?: return@withLock
                if (isRecording) return@withLock

                val capturedShutter = shutterNs
                val capturedIso = iso
                val shutterLabel = ShutterFormatters.formatShutter(capturedShutter ?: lastMeteredShutterNs)
                val isoLabel = ShutterFormatters.formatIso(capturedIso ?: lastMeteredIso)

                val jpegOrientation = computeJpegOrientation()

                val exposureSec = if (capturedShutter != null && capturedShutter >= 500_000_000L && capabilities.supportsManualSensor) {
                    (capturedShutter / 1_000_000_000f)
                } else {
                    0f
                }

                longExposureJob?.cancel()
                if (exposureSec >= 0.5f) {
                    longExposureJob = launch {
                        val totalMs = (exposureSec * 1000f).toLong().coerceAtLeast(500L)
                        val start = System.currentTimeMillis()
                        while (true) {
                            val elapsed = System.currentTimeMillis() - start
                            if (elapsed >= totalMs) break
                            val progress = (elapsed.toFloat() / totalMs.toFloat()).coerceIn(0f, 0.99f)
                            val rem = ((totalMs - elapsed) / 1000f).coerceAtLeast(0.1f)
                            listener.onFeedStatusChanged(FeedStatus.Capturing(progress, rem))
                            delay(80L)
                        }
                    }
                } else {
                    listener.onFeedStatusChanged(FeedStatus.Capturing(0.5f, null))
                }

                try {
                    val stillBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
                    stillBuilder.addTarget(reader.surface)
                    stillBuilder.set(CaptureRequest.JPEG_ORIENTATION, jpegOrientation)
                    stillBuilder.set(CaptureRequest.JPEG_QUALITY, 94.toByte())
                    configureCommonRequestParams(stillBuilder, isStillCapture = true)

                    // On still capture, flash torch stays on if user enabled torch manually
                    if (torchEnabled && capabilities.hasFlash) {
                        stillBuilder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH)
                    } else {
                        stillBuilder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
                    }

                    val imageLatch = CountDownLatch(1)
                    var capturedBytes: ByteArray? = null

                    reader.setOnImageAvailableListener({ r ->
                        val image = try {
                            r.acquireLatestImage()
                        } catch (_: Exception) {
                            null
                        }
                        if (image != null) {
                            try {
                                val buffer = image.planes[0].buffer
                                val bytes = ByteArray(buffer.remaining())
                                buffer.get(bytes)
                                capturedBytes = bytes
                            } finally {
                                image.close()
                                imageLatch.countDown()
                            }
                        } else {
                            imageLatch.countDown()
                        }
                    }, bgHandler)

                    session.capture(stillBuilder.build(), object : CameraCaptureSession.CaptureCallback() {
                        override fun onCaptureFailed(
                            session: CameraCaptureSession,
                            request: CaptureRequest,
                            failure: android.hardware.camera2.CaptureFailure
                        ) {
                            imageLatch.countDown()
                        }
                    }, bgHandler)

                    val waitTimeoutMs = ((exposureSec * 1000L).toLong() + 5000L).coerceAtLeast(5000L)
                    imageLatch.await(waitTimeoutMs, TimeUnit.MILLISECONDS)
                    longExposureJob?.cancel()

                    val bytes = capturedBytes
                    if (bytes != null && bytes.isNotEmpty()) {
                        listener.onFeedStatusChanged(FeedStatus.Enhancing)
                        listener.onPhotoCaptured(bytes, jpegOrientation, shutterLabel, isoLabel)
                    } else {
                        listener.onError("Capture timed out on camera sensor")
                    }

                    // Restore clean live preview after capture
                    if (capturedShutter != null && capturedShutter >= 500_000_000L) {
                        forceAbortAndRebuildSessionInternal()
                    }
                    listener.onFeedStatusChanged(FeedStatus.Live)
                } catch (e: Exception) {
                    longExposureJob?.cancel()
                    listener.onError(e.message ?: "Photo capture failed")
                    listener.onFeedStatusChanged(FeedStatus.Live)
                }
            }
        }
    }

    fun startVideoRecording(withAudio: Boolean) {
        engineScope.launch {
            opMutex.withLock {
                if (isRecording) return@withLock
                val device = cameraDevice ?: return@withLock
                val preview = previewSurface ?: return@withLock

                val targetSize = resolveSupportedVideoSize(videoQuality)
                val targetFps = resolveBestFpsForRecording(videoFps)
                val bitrate = computeBitrateForSize(targetSize, targetFps)
                activeVideoQuality = videoQuality
                activeVideoHasAudio = withAudio

                val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    MediaRecorder(context)
                } else {
                    @Suppress("DEPRECATION")
                    MediaRecorder()
                }

                try {
                    val outputFd = prepareVideoOutput(targetSize)
                    if (withAudio) {
                        recorder.setAudioSource(MediaRecorder.AudioSource.CAMCORDER)
                    }
                    recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
                    recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && outputFd != null) {
                        recorder.setOutputFile(outputFd.fileDescriptor)
                    } else {
                        val file = activeVideoFile ?: throw IllegalStateException("Could not allocate video output file")
                        recorder.setOutputFile(file.absolutePath)
                    }

                    recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                    recorder.setVideoEncodingBitRate(bitrate)
                    recorder.setVideoFrameRate(targetFps)
                    recorder.setVideoSize(targetSize.width, targetSize.height)
                    if (withAudio) {
                        recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                        recorder.setAudioEncodingBitRate(128_000)
                        recorder.setAudioSamplingRate(44_100)
                    }
                    recorder.setOrientationHint(computeJpegOrientation())
                    recorder.prepare()
                    mediaRecorder = recorder

                    // Close old preview session before attaching MediaRecorder surface
                    abortAndCloseSessionInternal()

                    val recorderSurface = recorder.surface
                    val newSession = createCaptureSessionSync(device, listOf(preview, recorderSurface))
                    if (newSession == null) {
                        cleanupFailedRecorder()
                        rebuildPreviewSessionInternal(showStatus = false)
                        listener.onError("Could not start video session for ${videoQuality.shortLabel}")
                        return@withLock
                    }
                    captureSession = newSession

                    val recBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
                    recBuilder.addTarget(preview)
                    recBuilder.addTarget(recorderSurface)
                    configureCommonRequestParams(recBuilder, isStillCapture = false, isVideoRecording = true)
                    val fpsRange = selectClosestFpsRange(videoFps)
                    if (fpsRange != null) {
                        recBuilder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange)
                    }
                    newSession.setRepeatingRequest(recBuilder.build(), captureCallback, bgHandler)

                    recorder.start()
                    isRecording = true
                    val startMs = System.currentTimeMillis()
                    listener.onFeedStatusChanged(FeedStatus.Recording(0L, withAudio))
                    recordingTimerJob?.cancel()
                    recordingTimerJob = launch {
                        while (isRecording) {
                            val sec = (System.currentTimeMillis() - startMs) / 1000L
                            listener.onFeedStatusChanged(FeedStatus.Recording(sec, withAudio))
                            delay(250L)
                        }
                    }
                } catch (e: Exception) {
                    cleanupFailedRecorder()
                    rebuildPreviewSessionInternal(showStatus = false)
                    listener.onError(e.message ?: "Video recording failed to start")
                    listener.onFeedStatusChanged(FeedStatus.Live)
                }
            }
        }
    }

    fun stopVideoRecording() {
        engineScope.launch {
            opMutex.withLock {
                if (!isRecording) return@withLock
                stopRecordingInternal(discard = false)
                rebuildPreviewSessionInternal(showStatus = false)
                listener.onFeedStatusChanged(FeedStatus.Live)
            }
        }
    }

    private suspend fun stopRecordingInternal(discard: Boolean) {
        recordingTimerJob?.cancel()
        isRecording = false

        try {
            captureSession?.stopRepeating()
            captureSession?.abortCaptures()
        } catch (_: Exception) {
        }

        val recorder = mediaRecorder
        mediaRecorder = null
        var stoppedCleanly = false
        if (recorder != null) {
            try {
                recorder.stop()
                stoppedCleanly = true
            } catch (_: RuntimeException) {
                // Too-short recordings (<~0.5s) throw RuntimeException on stop
            } finally {
                try {
                    recorder.reset()
                    recorder.release()
                } catch (_: Exception) {
                }
            }
        }

        val pfd = activeVideoPfd
        activeVideoPfd = null
        try {
            pfd?.close()
        } catch (_: Exception) {
        }

        if (discard || !stoppedCleanly) {
            discardPendingVideo()
            if (!discard) {
                listener.onError("Recording too short — discarded")
            }
            return
        }

        val savedItem = finalizeSavedVideo()
        if (savedItem != null) {
            listener.onVideoSaved(savedItem)
        }
    }

    private fun prepareVideoOutput(size: Size): ParcelFileDescriptor? {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "NOCTIS_$timestamp.mp4"
        activeVideoFileName = fileName

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/NoctisCam")
                put(MediaStore.Video.Media.IS_PENDING, 1)
                put(MediaStore.Video.Media.WIDTH, size.width)
                put(MediaStore.Video.Media.HEIGHT, size.height)
            }
            val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create MediaStore video entry")
            activeVideoUri = uri
            activeVideoFile = null
            context.contentResolver.openFileDescriptor(uri, "rw")
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                "NoctisCam"
            )
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, fileName)
            activeVideoFile = file
            activeVideoUri = null
            null
        }
    }

    private fun finalizeSavedVideo(): CaptureMediaItem? {
        val nowSec = System.currentTimeMillis() / 1000L
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val uri = activeVideoUri ?: return null
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.IS_PENDING, 0)
            }
            try {
                context.contentResolver.update(uri, values, null, null)
            } catch (_: Exception) {
            }
            var durationMs = 0L
            var sizeBytes = 0L
            try {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    sizeBytes = pfd.statSize.coerceAtLeast(0L)
                }
                val mmr = MediaMetadataRetriever()
                mmr.setDataSource(context, uri)
                durationMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                mmr.release()
            } catch (_: Exception) {
            }
            activeVideoUri = null
            CaptureMediaItem(
                id = uri.lastPathSegment?.toLongOrNull() ?: System.currentTimeMillis(),
                uri = uri,
                displayName = activeVideoFileName,
                isVideo = true,
                width = activeVideoQuality.width,
                height = activeVideoQuality.height,
                sizeBytes = sizeBytes,
                durationMs = durationMs,
                dateAddedSec = nowSec
            )
        } else {
            val file = activeVideoFile ?: return null
            if (!file.exists() || file.length() <= 0L) return null
            MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf("video/mp4"), null)
            var durationMs = 0L
            try {
                val mmr = MediaMetadataRetriever()
                mmr.setDataSource(file.absolutePath)
                durationMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                mmr.release()
            } catch (_: Exception) {
            }
            activeVideoFile = null
            CaptureMediaItem(
                id = System.currentTimeMillis(),
                uri = Uri.fromFile(file),
                displayName = activeVideoFileName,
                isVideo = true,
                width = activeVideoQuality.width,
                height = activeVideoQuality.height,
                sizeBytes = file.length(),
                durationMs = durationMs,
                dateAddedSec = nowSec
            )
        }
    }

    private fun discardPendingVideo() {
        val uri = activeVideoUri
        activeVideoUri = null
        if (uri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                context.contentResolver.delete(uri, null, null)
            } catch (_: Exception) {
            }
        }
        val file = activeVideoFile
        activeVideoFile = null
        try {
            if (file != null && file.exists()) file.delete()
        } catch (_: Exception) {
        }
    }

    private fun cleanupFailedRecorder() {
        val recorder = mediaRecorder
        mediaRecorder = null
        try {
            recorder?.reset()
            recorder?.release()
        } catch (_: Exception) {
        }
        try {
            activeVideoPfd?.close()
        } catch (_: Exception) {
        }
        activeVideoPfd = null
        discardPendingVideo()
    }

    @SuppressLint("MissingPermission")
    private suspend fun openCameraInternal(preferredBack: Boolean) {
        startThread()
        val handler = bgHandler ?: return
        val selectedId = selectCameraId(preferredBack)
        if (selectedId == null) {
            listener.onError("No camera sensor found on this device")
            listener.onFeedStatusChanged(FeedStatus.Error("No camera found"))
            return
        }

        val chars = try {
            cameraManager.getCameraCharacteristics(selectedId)
        } catch (e: CameraAccessException) {
            listener.onError("Cannot query camera sensor: ${e.message}")
            return
        }

        currentCameraId = selectedId
        currentCharacteristics = chars
        val caps = buildCapabilities(selectedId, chars)
        capabilities = caps
        listener.onCapabilitiesUpdated(caps)

        // Setup compact ARMv7-friendly JPEG ImageReader (maxImages = 2)
        imageReader?.close()
        imageReader = ImageReader.newInstance(
            caps.photoSize.width,
            caps.photoSize.height,
            ImageFormat.JPEG,
            2
        )

        val openLatch = CountDownLatch(1)
        val closeLatch = CountDownLatch(1)
        deviceClosedLatch = closeLatch
        var openedDevice: CameraDevice? = null
        var openError: String? = null
        isOpeningOrOpen = true

        try {
            cameraManager.openCamera(selectedId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    openedDevice = camera
                    openLatch.countDown()
                }

                override fun onClosed(camera: CameraDevice) {
                    if (cameraDevice === camera) cameraDevice = null
                    isOpeningOrOpen = false
                    closeLatch.countDown()
                }

                override fun onDisconnected(camera: CameraDevice) {
                    val wasActive = (cameraDevice === camera)
                    try {
                        camera.close()
                    } catch (_: Exception) {
                    }
                    if (wasActive) {
                        cameraDevice = null
                        isOpeningOrOpen = false
                        listener.onFeedStatusChanged(FeedStatus.Error("Camera disconnected"))
                    }
                    openLatch.countDown()
                    closeLatch.countDown()
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    openError = "Camera error ($error)"
                    val wasActive = (cameraDevice === camera)
                    try {
                        camera.close()
                    } catch (_: Exception) {
                    }
                    if (wasActive) {
                        cameraDevice = null
                        captureSession = null
                        isOpeningOrOpen = false
                        listener.onError("Camera hardware error ($error) — tap refresh")
                        listener.onFeedStatusChanged(FeedStatus.Error("Camera error $error"))
                    }
                    openLatch.countDown()
                    closeLatch.countDown()
                }
            }, handler)
        } catch (e: Exception) {
            isOpeningOrOpen = false
            listener.onError(e.message ?: "Failed to open camera")
            listener.onFeedStatusChanged(FeedStatus.Error("Open failed"))
            return
        }

        openLatch.await(3500L, TimeUnit.MILLISECONDS)
        val device = openedDevice
        if (device == null) {
            isOpeningOrOpen = false
            listener.onError(openError ?: "Camera open timed out")
            listener.onFeedStatusChanged(FeedStatus.Error("Open timeout"))
            return
        }

        cameraDevice = device
        consecutiveCaptureFailures = 0
        val surface = previewSurface
        if (surface != null && surface.isValid) {
            val ok = rebuildPreviewSessionInternal(showStatus = false)
            if (ok) {
                listener.onFeedStatusChanged(FeedStatus.Live)
            } else {
                listener.onFeedStatusChanged(FeedStatus.Error("Preview config failed"))
            }
        }
    }

    private suspend fun forceAbortAndRebuildSessionInternal(): Boolean {
        abortAndCloseSessionInternal(waitForClose = true)
        // Brief HAL buffer drain pause after onClosed() so ARMv7 drivers cleanly release BufferQueue slots
        delay(60L)
        return rebuildPreviewSessionInternal(showStatus = false)
    }

    private fun abortAndCloseSessionInternal(waitForClose: Boolean = true) {
        val oldSession = captureSession
        val latch = sessionClosedLatch
        captureSession = null
        sessionClosedLatch = null
        if (oldSession != null) {
            try {
                oldSession.stopRepeating()
            } catch (_: Exception) {
            }
            try {
                oldSession.abortCaptures()
            } catch (_: Exception) {
            }
            try {
                oldSession.close()
            } catch (_: Exception) {
            }
            if (waitForClose && latch != null) {
                try {
                    latch.await(900L, TimeUnit.MILLISECONDS)
                } catch (_: InterruptedException) {
                }
            }
        }
    }

    private fun closeSessionAndDeviceInternal() {
        abortAndCloseSessionInternal(waitForClose = true)
        val oldDevice = cameraDevice
        val dLatch = deviceClosedLatch
        cameraDevice = null
        deviceClosedLatch = null
        isOpeningOrOpen = false
        if (oldDevice != null) {
            try {
                oldDevice.close()
            } catch (_: Exception) {
            }
            if (dLatch != null) {
                try {
                    dLatch.await(1200L, TimeUnit.MILLISECONDS)
                } catch (_: InterruptedException) {
                }
            }
        }
        imageReader?.close()
        imageReader = null
    }

    private fun rebuildPreviewSessionInternal(showStatus: Boolean): Boolean {
        val device = cameraDevice ?: return false
        val preview = previewSurface ?: return false
        val reader = imageReader ?: return false
        if (!preview.isValid) return false

        if (showStatus) {
            listener.onFeedStatusChanged(FeedStatus.Resetting("STARTING FEED…"))
        }

        if (captureSession != null) {
            abortAndCloseSessionInternal(waitForClose = true)
        }
        val newSession = createCaptureSessionSync(device, listOf(preview, reader.surface)) ?: return false
        captureSession = newSession
        return applyRepeatingRequestSafe()
    }

    @Suppress("DEPRECATION")
    private fun createCaptureSessionSync(
        device: CameraDevice,
        surfaces: List<Surface>
    ): CameraCaptureSession? {
        val handler = bgHandler ?: return null
        if (surfaces.any { !it.isValid }) return null
        val configLatch = CountDownLatch(1)
        val closeLatch = CountDownLatch(1)
        var created: CameraCaptureSession? = null
        try {
            device.createCaptureSession(surfaces, object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    created = session
                    configLatch.countDown()
                }

                override fun onConfigureFailed(session: CameraCaptureSession) {
                    try {
                        session.close()
                    } catch (_: Exception) {
                    }
                    closeLatch.countDown()
                    configLatch.countDown()
                }

                override fun onClosed(session: CameraCaptureSession) {
                    if (captureSession === session) captureSession = null
                    closeLatch.countDown()
                }
            }, handler)
            configLatch.await(3000L, TimeUnit.MILLISECONDS)
        } catch (e: Exception) {
            listener.onError("Session error: ${e.message ?: "configure failed"}")
            return null
        }
        if (created != null) {
            sessionClosedLatch = closeLatch
        }
        return created
    }

    private fun applyRepeatingRequestSafe(): Boolean {
        val device = cameraDevice ?: return false
        val session = captureSession ?: return false
        val preview = previewSurface ?: return false
        if (!preview.isValid) return false
        return try {
            val template = if (isRecording) CameraDevice.TEMPLATE_RECORD else CameraDevice.TEMPLATE_PREVIEW
            val builder = device.createCaptureRequest(template)
            builder.addTarget(preview)
            if (isRecording) {
                mediaRecorder?.surface?.let { if (it.isValid) builder.addTarget(it) }
            }
            configureCommonRequestParams(builder, isStillCapture = false, isVideoRecording = isRecording)
            session.setRepeatingRequest(builder.build(), captureCallback, bgHandler)
            true
        } catch (e: Exception) {
            listener.onError("Feed update failed: ${e.message ?: "unknown"}")
            false
        }
    }

    private fun configureCommonRequestParams(
        builder: CaptureRequest.Builder,
        isStillCapture: Boolean,
        isVideoRecording: Boolean = false
    ) {
        val chars = currentCharacteristics ?: return
        val caps = capabilities

        // AF mode
        val afModes = chars.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES) ?: intArrayOf()
        when {
            isVideoRecording && afModes.contains(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO) ->
                builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
            afModes.contains(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE) ->
                builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            afModes.contains(CaptureRequest.CONTROL_AF_MODE_AUTO) ->
                builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO)
        }

        // Torch / Night Assist LED
        if (caps.hasFlash) {
            builder.set(
                CaptureRequest.FLASH_MODE,
                if (torchEnabled) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
            )
        }

        // Manual Shutter & ISO when supported by sensor
        val wantsManual = (shutterNs != null || iso != null) && caps.supportsManualSensor
        if (wantsManual) {
            builder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
            builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)

            val rawShutter = (shutterNs ?: lastMeteredShutterNs).coerceAtLeast(caps.minShutterNs)
            var clampedShutter = rawShutter.coerceIn(caps.minShutterNs, caps.maxShutterNs)

            // Keep live video frame rate smooth when recording
            if (isVideoRecording) {
                val recFps = videoFps.fps ?: 30
                val maxVideoShutter = 1_000_000_000L / recFps.toLong()
                clampedShutter = clampedShutter.coerceAtMost(maxVideoShutter)
            } else if (!isStillCapture) {
                // Keep live preview responsive (max 1.5s) while full still captures use up to hardware max (30s)
                val previewMax = min(caps.maxShutterNs, 1_500_000_000L)
                clampedShutter = clampedShutter.coerceAtMost(previewMax)
            }

            val rawIso = (iso ?: lastMeteredIso).coerceAtLeast(caps.minIso)
            val clampedIso = rawIso.coerceIn(caps.minIso, caps.maxIso)

            builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, clampedShutter)
            builder.set(CaptureRequest.SENSOR_SENSITIVITY, clampedIso)

            // Respect actual preview output minFrameDuration (fixes 16.6ms violation on 30fps ARMv7 sensors)
            val maxFrameDur = chars.get(CameraCharacteristics.SENSOR_INFO_MAX_FRAME_DURATION) ?: 30_000_000_000L
            val baseMinFrameDur = if (isStillCapture) 16_666_666L else previewMinFrameDurationNs
            val targetFrameDur = max(clampedShutter, baseMinFrameDur).coerceAtMost(maxFrameDur)
            builder.set(CaptureRequest.SENSOR_FRAME_DURATION, targetFrameDur)
        } else {
            builder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
            builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)

            // Push hardware exposure compensation subtly when light enhance is raised
            val compRange = caps.exposureCompRange
            if (compRange.upper > compRange.lower) {
                val boostFraction = if (captureMode == CaptureMode.NIGHT) lightEnhance else lightEnhance * 0.6f
                val targetEvSteps = (boostFraction * compRange.upper).roundToInt().coerceIn(compRange.lower, compRange.upper)
                builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, targetEvSteps)
            }

            if (isVideoRecording) {
                selectClosestFpsRange(videoFps)?.let {
                    builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it)
                }
            }
        }

        // High-quality noise reduction in Night mode
        val nrModes = chars.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES) ?: intArrayOf()
        if (captureMode == CaptureMode.NIGHT && nrModes.contains(CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY)) {
            builder.set(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY)
        } else if (nrModes.contains(CaptureRequest.NOISE_REDUCTION_MODE_FAST)) {
            builder.set(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_FAST)
        }

        // Zoom — API 30+ uses CONTROL_ZOOM_RATIO; API 24-29 ARMv7 uses SCALER_CROP_REGION
        applyZoom(builder, chars, zoomRatio)
    }

    private fun applyZoom(
        builder: CaptureRequest.Builder,
        chars: CameraCharacteristics,
        requestedZoom: Float
    ) {
        val clampedZoom = requestedZoom.coerceIn(1.0f, capabilities.maxDigitalZoom.coerceAtLeast(1.0f))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, clampedZoom)
                return
            } catch (_: IllegalArgumentException) {
            }
        }
        val activeArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return
        val cropW = (activeArray.width() / clampedZoom).roundToInt().coerceAtLeast(16)
        val cropH = (activeArray.height() / clampedZoom).roundToInt().coerceAtLeast(16)
        val left = ((activeArray.width() - cropW) / 2).coerceAtLeast(0)
        val top = ((activeArray.height() - cropH) / 2).coerceAtLeast(0)
        builder.set(
            CaptureRequest.SCALER_CROP_REGION,
            Rect(
                activeArray.left + left,
                activeArray.top + top,
                activeArray.left + left + cropW,
                activeArray.top + top + cropH
            )
        )
    }

    private val captureCallback = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(
            session: CameraCaptureSession,
            request: CaptureRequest,
            result: TotalCaptureResult
        ) {
            consecutiveCaptureFailures = 0
            val expTime = result.get(CaptureResult.SENSOR_EXPOSURE_TIME)
            val sens = result.get(CaptureResult.SENSOR_SENSITIVITY)
            if (expTime != null && expTime > 0L) lastMeteredShutterNs = expTime
            if (sens != null && sens > 0) lastMeteredIso = sens

            val now = System.currentTimeMillis()
            if (now - lastTelemetryEmitMs >= 200L) {
                lastTelemetryEmitMs = now
                listener.onLiveTelemetry(expTime, sens)
            }
        }

        override fun onCaptureFailed(
            session: CameraCaptureSession,
            request: CaptureRequest,
            failure: android.hardware.camera2.CaptureFailure
        ) {
            // Ignore aborted frames caused by intentional shutter flush
            if (failure.reason == android.hardware.camera2.CaptureFailure.REASON_FLUSHED) return
            consecutiveCaptureFailures++
            if (consecutiveCaptureFailures >= 3 && (shutterNs != null || iso != null)) {
                consecutiveCaptureFailures = 0
                shutterNs = null
                iso = null
                listener.onError("Sensor rejected manual shutter — reverted to AUTO")
                engineScope.launch {
                    opMutex.withLock {
                        applyRepeatingRequestSafe()
                    }
                }
            }
        }
    }

    private fun selectCameraId(preferBack: Boolean): String? {
        val ids = try {
            cameraManager.cameraIdList
        } catch (_: Exception) {
            return null
        }
        val wantedFacing = if (preferBack) CameraCharacteristics.LENS_FACING_BACK else CameraCharacteristics.LENS_FACING_FRONT
        for (id in ids) {
            try {
                val chars = cameraManager.getCameraCharacteristics(id)
                if (chars.get(CameraCharacteristics.LENS_FACING) == wantedFacing) return id
            } catch (_: Exception) {
            }
        }
        return ids.firstOrNull()
    }

    private fun buildCapabilities(id: String, chars: CameraCharacteristics): CameraCapabilities {
        val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: CameraCharacteristics.LENS_FACING_BACK
        val hwLevel = chars.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL) ?: CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY
        val hwName = when (hwLevel) {
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
            else -> "EXTERNAL"
        }

        val capArray = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
        val hasManualCap = capArray.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)

        val expRange = chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val isoRange = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val supportsManual = hasManualCap && expRange != null && isoRange != null

        val minShutter = expRange?.lower ?: 100_000L
        val maxShutter = expRange?.upper ?: 30_000_000_000L
        val minIso = isoRange?.lower ?: 50
        val maxIso = isoRange?.upper ?: 3200

        val maxZoom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.upper
                ?: chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM)
                ?: 1.0f
        } else {
            chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1.0f
        }

        val aeCompRange = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE) ?: Range(-2, 2)
        val aeCompStep = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)?.toFloat() ?: 0.5f

        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val fpsRanges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.toList().orEmpty()

        val supportedQualities = mutableSetOf<VideoQuality>()
        val fpsByQuality = mutableMapOf<VideoQuality, Set<VideoFps>>()

        val recorderSizes = map?.getOutputSizes(MediaRecorder::class.java)?.toList().orEmpty()
        for (q in VideoQuality.entries) {
            val match = recorderSizes.firstOrNull {
                abs(it.width - q.width) <= 80 && abs(it.height - q.height) <= 80
            }
            if (match != null) {
                supportedQualities.add(q)
                val minFrameDurNs = try {
                    map?.getOutputMinFrameDuration(MediaRecorder::class.java, match) ?: 0L
                } catch (_: Exception) {
                    0L
                }
                val maxPossibleFps = if (minFrameDurNs > 0L) (1_000_000_000.0 / minFrameDurNs).roundToInt() else 60
                val supportedFps = mutableSetOf(VideoFps.AUTO)
                for (fpsEnum in VideoFps.entries) {
                    val f = fpsEnum.fps ?: continue
                    val inRange = fpsRanges.any { it.upper >= f }
                    if (f <= maxPossibleFps && (inRange || fpsRanges.isEmpty())) {
                        supportedFps.add(fpsEnum)
                    }
                }
                fpsByQuality[q] = supportedFps
            }
        }
        if (supportedQualities.isEmpty()) {
            supportedQualities.add(VideoQuality.P720)
            fpsByQuality[VideoQuality.P720] = setOf(VideoFps.AUTO, VideoFps.FPS_30)
        }

        val previewSize = chooseOptimalPreviewSize(map)
        val photoSize = chooseOptimalPhotoSize(map)
        previewMinFrameDurationNs = try {
            val minDur = map?.getOutputMinFrameDuration(android.graphics.SurfaceTexture::class.java, previewSize) ?: 0L
            if (minDur > 0L) minDur else 33_333_333L
        } catch (_: Exception) {
            33_333_333L
        }

        return CameraCapabilities(
            cameraId = id,
            isBackFacing = facing == CameraCharacteristics.LENS_FACING_BACK,
            hardwareLevelName = hwName,
            supportsManualSensor = supportsManual,
            hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true,
            sensorOrientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90,
            minShutterNs = minShutter,
            maxShutterNs = maxShutter,
            minIso = minIso,
            maxIso = maxIso,
            maxDigitalZoom = maxZoom.coerceAtLeast(1.0f),
            exposureCompRange = aeCompRange,
            exposureCompStep = aeCompStep,
            supportedVideoQualities = supportedQualities,
            availableFpsRanges = fpsRanges,
            supportedFpsByQuality = fpsByQuality,
            previewSize = previewSize,
            photoSize = photoSize
        )
    }

    private fun chooseOptimalPreviewSize(map: StreamConfigurationMap?): Size {
        val sizes = map?.getOutputSizes(android.graphics.SurfaceTexture::class.java)
            ?: return Size(1280, 720)
        // Prefer 1280x720 or 1920x1080 (16:9) — ultra responsive on ARMv7 GPUs
        val target = sizes
            .filter { it.width in 640..1920 && it.height in 360..1080 }
            .minByOrNull { abs(it.width - 1280) + abs(it.height - 720) }
        return target ?: sizes.firstOrNull() ?: Size(1280, 720)
    }

    private fun chooseOptimalPhotoSize(map: StreamConfigurationMap?): Size {
        val sizes = map?.getOutputSizes(ImageFormat.JPEG) ?: return Size(1920, 1080)
        // Cap JPEG around 12MP for smooth, zero-OOM ARMv7 capture & enhancement
        val capped = sizes.filter { it.width.toLong() * it.height.toLong() <= 13_000_000L }
        return capped.maxByOrNull { it.width.toLong() * it.height.toLong() }
            ?: sizes.minByOrNull { abs(it.width - 1920) }
            ?: Size(1920, 1080)
    }

    private fun resolveSupportedVideoSize(quality: VideoQuality): Size {
        val map = currentCharacteristics?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val sizes = map?.getOutputSizes(MediaRecorder::class.java)?.toList().orEmpty()
        if (sizes.isEmpty()) return Size(quality.width, quality.height)
        return sizes.minByOrNull {
            abs(it.width - quality.width) + abs(it.height - quality.height)
        } ?: Size(1280, 720)
    }

    private fun resolveBestFpsForRecording(fps: VideoFps): Int {
        val wanted = fps.fps ?: return 30
        val range = selectClosestFpsRange(fps)
        return range?.upper?.coerceAtMost(wanted) ?: wanted
    }

    private fun selectClosestFpsRange(fps: VideoFps): Range<Int>? {
        val ranges = capabilities.availableFpsRanges
        if (ranges.isEmpty()) return null
        val target = fps.fps ?: return ranges.maxByOrNull { it.upper }
        return ranges.firstOrNull { it.lower == target && it.upper == target }
            ?: ranges.filter { it.upper == target }.maxByOrNull { it.lower }
            ?: ranges.minByOrNull { abs(it.upper - target) * 10 + abs(it.lower - target) }
    }

    private fun computeBitrateForSize(size: Size, fps: Int): Int {
        val base = VideoQuality.entries.minByOrNull { abs(it.width - size.width) }?.bitrateBps ?: 8_000_000
        return if (fps >= 50) (base * 1.35f).roundToInt() else if (fps <= 20) (base * 0.7f).roundToInt() else base
    }

    private fun computeJpegOrientation(): Int {
        val sensorOrientation = capabilities.sensorOrientation
        val deviceDeg = when (activeDisplayRotation) {
            Surface.ROTATION_0 -> 0
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        return if (capabilities.isBackFacing) {
            (sensorOrientation - deviceDeg + 360) % 360
        } else {
            (sensorOrientation + deviceDeg) % 360
        }
    }
}
