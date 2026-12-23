package com.aistudio.nightcam.camera

import android.net.Uri
import android.util.Range
import android.util.Size

enum class CaptureMode(val label: String) {
    PHOTO("PHOTO"),
    NIGHT("NIGHT"),
    VIDEO("VIDEO")
}

enum class ProControlTab(val label: String) {
    SHUTTER("SS"),
    ISO("ISO"),
    ZOOM("ZOOM"),
    LIGHT("LIGHT")
}

enum class NightFilter(val shortLabel: String, val displayName: String, val shaderMode: Int) {
    NATURAL("NAT", "Natural Boost", 0),
    NVG("NVG", "Night Vision Green", 1),
    AMBER("AMB", "Night Amber", 2),
    MONO("BW", "Low-Light Mono", 3)
}

enum class ShutterResetMode(val title: String) {
    SESSION_FLUSH("Session Flush"),
    FULL_DEVICE_REOPEN("Full Hardware Reopen")
}

enum class VideoQuality(
    val shortLabel: String,
    val width: Int,
    val height: Int,
    val bitrateBps: Int
) {
    P360("360p", 640, 360, 2_500_000),
    P480("480p", 854, 480, 4_500_000),
    P720("720p", 1280, 720, 8_000_000),
    P1080("1080p", 1920, 1080, 16_000_000),
    P1440("2K", 2560, 1440, 28_000_000),
    P2160("4K", 3840, 2160, 48_000_000);

    val dimensionLabel: String get() = "${width}×${height}"
}

enum class VideoFps(val label: String, val fps: Int?) {
    AUTO("AUTO", null),
    FPS_15("15", 15),
    FPS_24("24", 24),
    FPS_30("30", 30),
    FPS_60("60", 60)
}

enum class SelfTimer(val label: String, val seconds: Int) {
    OFF("OFF", 0),
    S3("3s", 3),
    S10("10s", 10)
}

sealed interface FeedStatus {
    data object Idle : FeedStatus
    data object Live : FeedStatus
    data class Resetting(val message: String) : FeedStatus
    data class Capturing(val progress: Float, val remainingSec: Float?) : FeedStatus
    data object Enhancing : FeedStatus
    data class Recording(val elapsedSec: Long, val hasAudio: Boolean) : FeedStatus
    data class Error(val message: String) : FeedStatus
}

data class CameraCapabilities(
    val cameraId: String = "0",
    val isBackFacing: Boolean = true,
    val hardwareLevelName: String = "UNKNOWN",
    val supportsManualSensor: Boolean = false,
    val hasFlash: Boolean = false,
    val sensorOrientation: Int = 90,
    val minShutterNs: Long = 100_000L, // 1/10000s default fallback
    val maxShutterNs: Long = 30_000_000_000L, // 30s fallback
    val minIso: Int = 50,
    val maxIso: Int = 3200,
    val maxDigitalZoom: Float = 4.0f,
    val exposureCompRange: Range<Int> = Range(-2, 2),
    val exposureCompStep: Float = 0.5f,
    val supportedVideoQualities: Set<VideoQuality> = emptySet(),
    val availableFpsRanges: List<Range<Int>> = emptyList(),
    val supportedFpsByQuality: Map<VideoQuality, Set<VideoFps>> = emptyMap(),
    val previewSize: Size = Size(1280, 720),
    val photoSize: Size = Size(1920, 1080)
) {
    fun isQualitySupported(quality: VideoQuality): Boolean {
        return supportedVideoQualities.contains(quality)
    }

    fun isFpsSupported(quality: VideoQuality, fps: VideoFps): Boolean {
        if (fps == VideoFps.AUTO) return true
        return supportedFpsByQuality[quality]?.contains(fps) ?: true
    }
}

data class FocusReticle(
    val normalizedX: Float,
    val normalizedY: Float,
    val locked: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

data class CaptureMediaItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val isVideo: Boolean,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val durationMs: Long,
    val dateAddedSec: Long
)

data class CameraSettings(
    val autoFlushOnShutterChange: Boolean = true,
    val shutterResetMode: ShutterResetMode = ShutterResetMode.SESSION_FLUSH,
    val bakeLightEnhance: Boolean = true,
    val showGrid: Boolean = true,
    val recordAudio: Boolean = true,
    val selfTimer: SelfTimer = SelfTimer.OFF,
    val lastVideoQuality: VideoQuality = VideoQuality.P1080,
    val lastVideoFps: VideoFps = VideoFps.FPS_30
)

data class CameraUiState(
    val mode: CaptureMode = CaptureMode.NIGHT,
    val activeTab: ProControlTab? = ProControlTab.SHUTTER,
    val capabilities: CameraCapabilities = CameraCapabilities(),
    val settings: CameraSettings = CameraSettings(),
    val shutterNs: Long? = null, // null = AUTO
    val previewDragShutterNs: Long? = null, // shown while sliding before flush
    val iso: Int? = null, // null = AUTO
    val zoomRatio: Float = 1.0f,
    val lightEnhance: Float = 0.35f, // 0f..1f (maps to 1.0x..6.0x live GPU gain boost)
    val nightFilter: NightFilter = NightFilter.NATURAL,
    val torchEnabled: Boolean = false,
    val videoQuality: VideoQuality = VideoQuality.P1080,
    val videoFps: VideoFps = VideoFps.FPS_30,
    val feedStatus: FeedStatus = FeedStatus.Idle,
    val timerCountdownSec: Int? = null,
    val focusReticle: FocusReticle? = null,
    val liveShutterNs: Long? = null,
    val liveIso: Int? = null,
    val liveFpsEstimate: Float = 0f,
    val toastMessage: String? = null,
    val lastCapture: CaptureMediaItem? = null,
    val galleryItems: List<CaptureMediaItem> = emptyList(),
    val showVideoSheet: Boolean = false,
    val showSettingsSheet: Boolean = false,
    val showGallerySheet: Boolean = false,
    val shutterFlushCount: Int = 0,
    val lastFlushMs: Long = 0L
) {
    val effectiveShutterNs: Long? get() = previewDragShutterNs ?: shutterNs
}
