package com.f2w.nightcam2027.ui.camera

import android.app.Application
import android.view.Surface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.f2w.nightcam2027.NoctisCamApp
import com.f2w.nightcam2027.camera.Camera2Engine
import com.f2w.nightcam2027.camera.CameraCapabilities
import com.f2w.nightcam2027.camera.CameraSettings
import com.f2w.nightcam2027.camera.CameraUiState
import com.f2w.nightcam2027.camera.CaptureMediaItem
import com.f2w.nightcam2027.camera.CaptureMode
import com.f2w.nightcam2027.camera.FeedStatus
import com.f2w.nightcam2027.camera.FocusReticle
import com.f2w.nightcam2027.camera.NightFilter
import com.f2w.nightcam2027.camera.PhotoEnhancer
import com.f2w.nightcam2027.camera.ProControlTab
import com.f2w.nightcam2027.camera.SelfTimer
import com.f2w.nightcam2027.camera.ShutterFormatters
import com.f2w.nightcam2027.camera.ShutterResetMode
import com.f2w.nightcam2027.camera.VideoFps
import com.f2w.nightcam2027.camera.VideoQuality
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class CameraViewModel(application: Application) : AndroidViewModel(application), Camera2Engine.EngineListener {

    private val app = application as NoctisCamApp
    private val preferences = app.preferences
    private val galleryRepo = app.galleryRepository

    val engine = Camera2Engine(application.applicationContext, this)

    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private var toastJob: Job? = null
    private var timerJob: Job? = null
    private var focusClearJob: Job? = null
    private var isCameraPermissionGranted = false

    init {
        viewModelScope.launch {
            preferences.settingsFlow.collect { saved ->
                engine.updateResetMode(saved.shutterResetMode)
                _uiState.update { current ->
                    val useSavedVideo = current.shutterFlushCount == 0 && current.feedStatus is FeedStatus.Idle
                    current.copy(
                        settings = saved,
                        videoQuality = if (useSavedVideo) saved.lastVideoQuality else current.videoQuality,
                        videoFps = if (useSavedVideo) saved.lastVideoFps else current.videoFps
                    )
                }
            }
        }
        refreshGallery()
    }

    fun setCameraPermissionState(granted: Boolean) {
        isCameraPermissionGranted = granted
    }

    fun onCameraPermissionResult(granted: Boolean) {
        isCameraPermissionGranted = granted
        if (granted) {
            engine.start(preferredBack = _uiState.value.capabilities.isBackFacing)
        }
    }

    fun onResume() {
        if (isCameraPermissionGranted) {
            engine.start(preferredBack = _uiState.value.capabilities.isBackFacing)
        }
    }

    fun onPause() {
        timerJob?.cancel()
        _uiState.update { it.copy(timerCountdownSec = null) }
        engine.stop()
    }

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
        toastJob?.cancel()
        focusClearJob?.cancel()
        engine.destroy()
    }

    fun attachPreviewSurface(surface: Surface) {
        engine.attachPreviewSurface(surface)
    }

    fun detachPreviewSurface() {
        engine.detachPreviewSurface()
    }

    fun updateDisplayRotation(rotation: Int) {
        engine.updateDisplayRotation(rotation)
    }

    fun updateLivePreviewFps(fps: Float) {
        _uiState.update { it.copy(liveFpsEstimate = fps) }
    }

    fun setMode(mode: CaptureMode) {
        if (_uiState.value.feedStatus is FeedStatus.Recording) return
        val newEnhance = when (mode) {
            CaptureMode.NIGHT -> if (_uiState.value.lightEnhance < 0.25f) 0.35f else _uiState.value.lightEnhance
            CaptureMode.PHOTO -> _uiState.value.lightEnhance
            CaptureMode.VIDEO -> _uiState.value.lightEnhance
        }
        _uiState.update {
            it.copy(
                mode = mode,
                lightEnhance = newEnhance
            )
        }
        engine.setLightEnhance(newEnhance)
        engine.updateMode(mode)
    }

    fun selectProTab(tab: ProControlTab) {
        _uiState.update { current ->
            current.copy(activeTab = if (current.activeTab == tab) null else tab)
        }
    }

    // --- Shutter speed (triggers force stop & refresh per user request) ---

    fun onShutterDrag(newShutterNs: Long) {
        _uiState.update { it.copy(previewDragShutterNs = newShutterNs) }
    }

    fun commitShutterSpeed(newShutterNs: Long?) {
        val state = _uiState.value
        val clamped = newShutterNs?.coerceIn(state.capabilities.minShutterNs, state.capabilities.maxShutterNs)
        _uiState.update {
            it.copy(
                shutterNs = clamped,
                previewDragShutterNs = null
            )
        }
        engine.setShutterSpeed(
            newShutterNs = clamped,
            forceFlush = state.settings.autoFlushOnShutterChange
        )
    }

    fun stepShutter(direction: Int) {
        val state = _uiState.value
        val next = ShutterFormatters.stepShutter(
            currentNs = state.shutterNs,
            direction = direction,
            minNs = state.capabilities.minShutterNs,
            maxNs = state.capabilities.maxShutterNs
        )
        commitShutterSpeed(next)
    }

    fun manualFlushFeed() {
        engine.manualHardFlush()
    }

    // --- ISO ---

    fun setIso(newIso: Int?) {
        val caps = _uiState.value.capabilities
        val clamped = newIso?.coerceIn(caps.minIso, caps.maxIso)
        _uiState.update { it.copy(iso = clamped) }
        engine.setIso(clamped)
    }

    fun stepIso(direction: Int) {
        val state = _uiState.value
        val next = ShutterFormatters.stepIso(
            currentIso = state.iso,
            direction = direction,
            minIso = state.capabilities.minIso,
            maxIso = state.capabilities.maxIso
        )
        setIso(next)
    }

    // --- Zoom ---

    fun setZoom(zoom: Float) {
        val maxZ = _uiState.value.capabilities.maxDigitalZoom.coerceAtLeast(1.0f)
        val clamped = zoom.coerceIn(1.0f, maxZ)
        _uiState.update { it.copy(zoomRatio = clamped) }
        engine.setZoom(clamped)
    }

    fun stepZoom(delta: Float) {
        setZoom(_uiState.value.zoomRatio + delta)
    }

    // --- Real-time Light Enhancement ---

    fun setLightEnhance(level: Float) {
        val clamped = level.coerceIn(0f, 1f)
        _uiState.update { it.copy(lightEnhance = clamped) }
        engine.setLightEnhance(clamped)
    }

    fun cycleNightFilter() {
        val all = NightFilter.entries
        val next = all[(_uiState.value.nightFilter.ordinal + 1) % all.size]
        _uiState.update { it.copy(nightFilter = next) }
        showToast(next.displayName)
    }

    fun setNightFilter(filter: NightFilter) {
        _uiState.update { it.copy(nightFilter = filter) }
    }

    fun toggleTorch() {
        if (!_uiState.value.capabilities.hasFlash) return
        val next = !_uiState.value.torchEnabled
        _uiState.update { it.copy(torchEnabled = next) }
        engine.setTorch(next)
    }

    fun switchCamera() {
        if (_uiState.value.feedStatus is FeedStatus.Recording) return
        _uiState.update { it.copy(torchEnabled = false, zoomRatio = 1.0f) }
        engine.setTorch(false)
        engine.setZoom(1.0f)
        engine.switchCamera()
    }

    fun onTapFocus(normX: Float, normY: Float) {
        _uiState.update {
            it.copy(focusReticle = FocusReticle(normX, normY, locked = false))
        }
        engine.triggerTapToFocus(normX, normY)
        focusClearJob?.cancel()
        focusClearJob = viewModelScope.launch {
            delay(500L)
            _uiState.update { current ->
                current.copy(focusReticle = current.focusReticle?.copy(locked = true))
            }
            delay(1400L)
            _uiState.update { it.copy(focusReticle = null) }
        }
    }

    // --- Capture & Video Recording ---

    fun onPrimaryShutterClicked(hasAudioPermission: Boolean) {
        val state = _uiState.value
        if (state.feedStatus is FeedStatus.Recording) {
            engine.stopVideoRecording()
            return
        }
        if (state.feedStatus is FeedStatus.Capturing || state.feedStatus is FeedStatus.Enhancing) {
            return
        }
        if (timerJob?.isActive == true) {
            timerJob?.cancel()
            _uiState.update { it.copy(timerCountdownSec = null) }
            return
        }

        if (state.mode == CaptureMode.VIDEO) {
            val useAudio = state.settings.recordAudio && hasAudioPermission
            if (state.settings.recordAudio && !hasAudioPermission) {
                showToast("Recording without audio (mic denied)")
            }
            engine.startVideoRecording(withAudio = useAudio)
            return
        }

        val delaySec = state.settings.selfTimer.seconds
        if (delaySec > 0) {
            timerJob = viewModelScope.launch {
                for (rem in delaySec downTo 1) {
                    _uiState.update { it.copy(timerCountdownSec = rem) }
                    delay(1000L)
                }
                _uiState.update { it.copy(timerCountdownSec = null) }
                engine.capturePhoto()
            }
        } else {
            engine.capturePhoto()
        }
    }

    // --- Video quality (360p to 4K) & FPS ---

    fun setVideoQuality(quality: VideoQuality) {
        val caps = _uiState.value.capabilities
        val curFps = _uiState.value.videoFps
        val safeFps = if (caps.isFpsSupported(quality, curFps)) curFps else VideoFps.FPS_30.takeIf {
            caps.isFpsSupported(quality, it)
        } ?: VideoFps.AUTO
        _uiState.update { it.copy(videoQuality = quality, videoFps = safeFps) }
        engine.updateVideoSettings(quality, safeFps)
        viewModelScope.launch {
            preferences.updateVideoQuality(quality)
            preferences.updateVideoFps(safeFps)
        }
    }

    fun setVideoFps(fps: VideoFps) {
        _uiState.update { it.copy(videoFps = fps) }
        engine.updateVideoSettings(_uiState.value.videoQuality, fps)
        viewModelScope.launch {
            preferences.updateVideoFps(fps)
        }
    }

    // --- Settings ---

    fun setAutoFlush(enabled: Boolean) {
        viewModelScope.launch { preferences.updateAutoFlush(enabled) }
    }

    fun setShutterResetMode(mode: ShutterResetMode) {
        engine.updateResetMode(mode)
        viewModelScope.launch { preferences.updateResetMode(mode) }
    }

    fun setBakeLightEnhance(enabled: Boolean) {
        viewModelScope.launch { preferences.updateBakeEnhance(enabled) }
    }

    fun toggleGrid() {
        val next = !_uiState.value.settings.showGrid
        viewModelScope.launch { preferences.updateShowGrid(next) }
    }

    fun setShowGrid(enabled: Boolean) {
        viewModelScope.launch { preferences.updateShowGrid(enabled) }
    }

    fun setRecordAudio(enabled: Boolean) {
        viewModelScope.launch { preferences.updateRecordAudio(enabled) }
    }

    fun cycleSelfTimer() {
        val all = SelfTimer.entries
        val next = all[(_uiState.value.settings.selfTimer.ordinal + 1) % all.size]
        viewModelScope.launch { preferences.updateSelfTimer(next) }
        showToast("Timer: ${next.label}")
    }

    fun setSelfTimer(timer: SelfTimer) {
        viewModelScope.launch { preferences.updateSelfTimer(timer) }
    }

    // --- Sheets ---

    fun setShowVideoSheet(show: Boolean) {
        _uiState.update { it.copy(showVideoSheet = show) }
    }

    fun setShowSettingsSheet(show: Boolean) {
        _uiState.update { it.copy(showSettingsSheet = show) }
    }

    fun setShowGallerySheet(show: Boolean) {
        _uiState.update { it.copy(showGallerySheet = show) }
        if (show) refreshGallery()
    }

    fun refreshGallery() {
        viewModelScope.launch {
            val items = galleryRepo.loadCaptures()
            _uiState.update {
                it.copy(
                    galleryItems = items,
                    lastCapture = items.firstOrNull()
                )
            }
        }
    }

    fun deleteCapture(item: CaptureMediaItem) {
        viewModelScope.launch {
            if (galleryRepo.deleteCapture(item)) {
                showToast("Deleted")
                refreshGallery()
            }
        }
    }

    // --- Camera2Engine.EngineListener ---

    override fun onCapabilitiesUpdated(capabilities: CameraCapabilities) {
        _uiState.update { current ->
            val validQuality = if (capabilities.isQualitySupported(current.videoQuality)) {
                current.videoQuality
            } else {
                VideoQuality.P1080.takeIf { capabilities.isQualitySupported(it) }
                    ?: capabilities.supportedVideoQualities.firstOrNull()
                    ?: VideoQuality.P720
            }
            val validFps = if (capabilities.isFpsSupported(validQuality, current.videoFps)) {
                current.videoFps
            } else {
                VideoFps.AUTO
            }
            current.copy(
                capabilities = capabilities,
                videoQuality = validQuality,
                videoFps = validFps,
                zoomRatio = current.zoomRatio.coerceIn(1f, capabilities.maxDigitalZoom.coerceAtLeast(1f))
            )
        }
    }

    override fun onFeedStatusChanged(status: FeedStatus) {
        _uiState.update { it.copy(feedStatus = status) }
    }

    override fun onLiveTelemetry(shutterNs: Long?, iso: Int?) {
        _uiState.update { it.copy(liveShutterNs = shutterNs, liveIso = iso) }
    }

    override fun onShutterFlushed(durationMs: Long) {
        _uiState.update {
            it.copy(
                shutterFlushCount = it.shutterFlushCount + 1,
                lastFlushMs = durationMs
            )
        }
    }

    override fun onPhotoCaptured(
        jpegBytes: ByteArray,
        jpegOrientation: Int,
        shutterLabel: String,
        isoLabel: String
    ) {
        val state = _uiState.value
        viewModelScope.launch {
            val saved = PhotoEnhancer.savePhoto(
                context = app.applicationContext,
                jpegBytes = jpegBytes,
                lightEnhance = state.lightEnhance,
                nightFilter = state.nightFilter,
                applyEnhance = state.settings.bakeLightEnhance,
                jpegOrientationFallback = jpegOrientation,
                shutterLabel = shutterLabel,
                isoLabel = isoLabel
            )
            if (saved != null) {
                showToast("Photo saved to NoctisCam")
                refreshGallery()
            } else {
                showToast("Failed to save photo")
            }
        }
    }

    override fun onVideoSaved(item: CaptureMediaItem) {
        showToast("Video saved (${item.width}×${item.height})")
        refreshGallery()
    }

    override fun onError(message: String) {
        showToast(message)
    }

    private fun showToast(message: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = message) }
        toastJob = viewModelScope.launch {
            delay(2200L)
            _uiState.update { it.copy(toastMessage = null) }
        }
    }
}
