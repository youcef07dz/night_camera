package com.aistudio.nightcam.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aistudio.nightcam.camera.CameraSettings
import com.aistudio.nightcam.camera.SelfTimer
import com.aistudio.nightcam.camera.ShutterResetMode
import com.aistudio.nightcam.camera.VideoFps
import com.aistudio.nightcam.camera.VideoQuality
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.cameraPrefsStore by preferencesDataStore(name = "noctis_cam_prefs")

class CameraPreferences(private val context: Context) {

    private object Keys {
        val AUTO_FLUSH = booleanPreferencesKey("auto_flush_shutter")
        val RESET_MODE = stringPreferencesKey("shutter_reset_mode")
        val BAKE_ENHANCE = booleanPreferencesKey("bake_light_enhance")
        val SHOW_GRID = booleanPreferencesKey("show_grid")
        val RECORD_AUDIO = booleanPreferencesKey("record_audio")
        val SELF_TIMER = stringPreferencesKey("self_timer")
        val VIDEO_QUALITY = stringPreferencesKey("last_video_quality")
        val VIDEO_FPS = stringPreferencesKey("last_video_fps")
    }

    val settingsFlow: Flow<CameraSettings> = context.cameraPrefsStore.data.map { prefs ->
        val resetMode = prefs[Keys.RESET_MODE]?.let { name ->
            ShutterResetMode.entries.firstOrNull { it.name == name }
        } ?: ShutterResetMode.SESSION_FLUSH

        val selfTimer = prefs[Keys.SELF_TIMER]?.let { name ->
            SelfTimer.entries.firstOrNull { it.name == name }
        } ?: SelfTimer.OFF

        val videoQuality = prefs[Keys.VIDEO_QUALITY]?.let { name ->
            VideoQuality.entries.firstOrNull { it.name == name }
        } ?: VideoQuality.P1080

        val videoFps = prefs[Keys.VIDEO_FPS]?.let { name ->
            VideoFps.entries.firstOrNull { it.name == name }
        } ?: VideoFps.FPS_30

        CameraSettings(
            autoFlushOnShutterChange = prefs[Keys.AUTO_FLUSH] ?: true,
            shutterResetMode = resetMode,
            bakeLightEnhance = prefs[Keys.BAKE_ENHANCE] ?: true,
            showGrid = prefs[Keys.SHOW_GRID] ?: true,
            recordAudio = prefs[Keys.RECORD_AUDIO] ?: true,
            selfTimer = selfTimer,
            lastVideoQuality = videoQuality,
            lastVideoFps = videoFps
        )
    }

    suspend fun updateAutoFlush(enabled: Boolean) {
        context.cameraPrefsStore.edit { it[Keys.AUTO_FLUSH] = enabled }
    }

    suspend fun updateResetMode(mode: ShutterResetMode) {
        context.cameraPrefsStore.edit { it[Keys.RESET_MODE] = mode.name }
    }

    suspend fun updateBakeEnhance(enabled: Boolean) {
        context.cameraPrefsStore.edit { it[Keys.BAKE_ENHANCE] = enabled }
    }

    suspend fun updateShowGrid(enabled: Boolean) {
        context.cameraPrefsStore.edit { it[Keys.SHOW_GRID] = enabled }
    }

    suspend fun updateRecordAudio(enabled: Boolean) {
        context.cameraPrefsStore.edit { it[Keys.RECORD_AUDIO] = enabled }
    }

    suspend fun updateSelfTimer(timer: SelfTimer) {
        context.cameraPrefsStore.edit { it[Keys.SELF_TIMER] = timer.name }
    }

    suspend fun updateVideoQuality(quality: VideoQuality) {
        context.cameraPrefsStore.edit { it[Keys.VIDEO_QUALITY] = quality.name }
    }

    suspend fun updateVideoFps(fps: VideoFps) {
        context.cameraPrefsStore.edit { it[Keys.VIDEO_FPS] = fps.name }
    }
}
