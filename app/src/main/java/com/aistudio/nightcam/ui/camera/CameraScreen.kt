package com.aistudio.nightcam.ui.camera

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.GridOff
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.aistudio.nightcam.NoctisCamApp
import com.aistudio.nightcam.R
import com.aistudio.nightcam.camera.CameraUiState
import com.aistudio.nightcam.camera.CaptureMode
import com.aistudio.nightcam.camera.FeedStatus
import com.aistudio.nightcam.camera.NightFilter
import com.aistudio.nightcam.camera.NightGlSurfaceView
import com.aistudio.nightcam.camera.SelfTimer
import com.aistudio.nightcam.camera.ShutterFormatters
import com.aistudio.nightcam.ui.gallery.GalleryOverlay
import com.aistudio.nightcam.ui.theme.HairlineSlate
import com.aistudio.nightcam.ui.theme.IceWhite
import com.aistudio.nightcam.ui.theme.NightAmber
import com.aistudio.nightcam.ui.theme.NoctisBlack
import com.aistudio.nightcam.ui.theme.NvgGreen
import com.aistudio.nightcam.ui.theme.ObsidianDeck
import com.aistudio.nightcam.ui.theme.ObsidianElevated
import com.aistudio.nightcam.ui.theme.SignalRed
import com.aistudio.nightcam.ui.theme.SteelText
import com.aistudio.nightcam.ui.theme.TelemetryMonoStyle
import kotlin.math.roundToInt

@Composable
fun CameraScreen(
    state: CameraUiState,
    viewModel: CameraViewModel,
    hasAudioPermission: Boolean,
    onRequestAudioPermission: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val galleryRepo = remember(context) { (context.applicationContext as NoctisCamApp).galleryRepository }

    var glViewRef by remember { mutableStateOf<NightGlSurfaceView?>(null) }
    var viewfinderSize by remember { mutableStateOf(IntSize(1, 1)) }
    val currentZoom by rememberUpdatedState(state.zoomRatio)
    var lastThumbBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(view.display?.rotation) {
        val rot = view.display?.rotation ?: android.view.Surface.ROTATION_0
        viewModel.updateDisplayRotation(rot)
    }

    LaunchedEffect(state.lastCapture?.uri) {
        val item = state.lastCapture
        lastThumbBitmap = if (item != null) galleryRepo.loadThumbnail(item, maxSizePx = 160) else null
    }

    // Keep real-time GPU light enhancement & camera geometry synced to OpenGL ES 2.0 renderer
    LaunchedEffect(glViewRef, state.lightEnhance, state.nightFilter) {
        glViewRef?.updateEnhancement(state.lightEnhance, state.nightFilter)
    }
    LaunchedEffect(glViewRef, state.capabilities) {
        glViewRef?.updateCameraGeometry(
            bufferWidth = state.capabilities.previewSize.width,
            bufferHeight = state.capabilities.previewSize.height,
            sensorOrientation = state.capabilities.sensorOrientation,
            isFrontCamera = !state.capabilities.isBackFacing
        )
    }
    LaunchedEffect(glViewRef, state.feedStatus) {
        if (state.feedStatus is FeedStatus.Resetting) {
            glViewRef?.forceResetTexture()
        }
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(glViewRef, lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> glViewRef?.onResume()
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> glViewRef?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            glViewRef?.onPause()
            viewModel.detachPreviewSurface()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NoctisBlack)
    ) {
        // 1. Live GPU Light-Enhanced Viewfinder Surface
        AndroidView(
            factory = { ctx ->
                NightGlSurfaceView(ctx).apply {
                    surfaceReadyListener = { surface ->
                        viewModel.attachPreviewSurface(surface)
                    }
                    surfaceDestroyedListener = {
                        viewModel.detachPreviewSurface()
                    }
                    fpsListener = { fps ->
                        viewModel.updateLivePreviewFps(fps)
                    }
                    updateEnhancement(state.lightEnhance, state.nightFilter)
                    glViewRef = this
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { viewfinderSize = it }
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoomChange, _ ->
                        if (zoomChange != 1f) {
                            viewModel.setZoom(currentZoom * zoomChange)
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val w = viewfinderSize.width.coerceAtLeast(1).toFloat()
                        val h = viewfinderSize.height.coerceAtLeast(1).toFloat()
                        viewModel.onTapFocus(offset.x / w, offset.y / h)
                    }
                }
        )

        // Subtle top & bottom gradient scrims so HUD telemetry stays razor-sharp against any scene
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(NoctisBlack.copy(alpha = 0.78f), Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(290.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, NoctisBlack.copy(alpha = 0.88f))
                    )
                )
        )

        // 2. Optional Rule-of-Thirds Grid Overlay
        if (state.settings.showGrid) {
            RuleOfThirdsGrid(modifier = Modifier.fillMaxSize())
        }

        // 3. Tap-to-Focus Animated Reticle
        state.focusReticle?.let { reticle ->
            val reticleSize by animateDpAsState(
                targetValue = if (reticle.locked) 56.dp else 72.dp,
                animationSpec = spring(dampingRatio = 0.65f),
                label = "focus_reticle_size"
            )
            val px = (reticle.normalizedX * viewfinderSize.width).roundToInt()
            val py = (reticle.normalizedY * viewfinderSize.height).roundToInt()
            val halfPx = with(androidx.compose.ui.platform.LocalDensity.current) { (reticleSize / 2).roundToPx() }
            Box(
                modifier = Modifier
                    .offset { IntOffset(px - halfPx, py - halfPx) }
                    .size(reticleSize)
                    .border(
                        width = 1.5.dp,
                        color = if (reticle.locked) NvgGreen else NightAmber,
                        shape = RoundedCornerShape(6.dp)
                    )
            )
        }

        // 4. Center Self-Timer Countdown
        state.timerCountdownSec?.let { sec ->
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(112.dp)
                    .clip(CircleShape)
                    .background(NoctisBlack.copy(alpha = 0.65f))
                    .border(2.dp, NightAmber, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = sec.toString(),
                    style = MaterialTheme.typography.displaySmall.copy(fontSize = 52.sp),
                    color = NightAmber
                )
            }
        }

        // 5. Top Tactical HUD Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TopHudBar(
                state = state,
                onFlushClick = { viewModel.manualFlushFeed() },
                onGridToggle = { viewModel.toggleGrid() },
                onTimerCycle = { viewModel.cycleSelfTimer() },
                onTorchToggle = { viewModel.toggleTorch() },
                onSettingsClick = { viewModel.setShowSettingsSheet(true) }
            )

            // Secondary context chip row (Night filter / Video Quality / Live Gain)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Live Filter Cycle Pill
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ObsidianDeck.copy(alpha = 0.82f))
                        .border(
                            1.dp,
                            when (state.nightFilter) {
                                NightFilter.NVG -> NvgGreen.copy(alpha = 0.7f)
                                NightFilter.AMBER -> NightAmber.copy(alpha = 0.7f)
                                else -> HairlineSlate
                            },
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { viewModel.cycleNightFilter() }
                        .padding(horizontal = 10.dp)
                        .testTag("night_filter_pill"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = stringResource(R.string.cd_night_filter),
                        tint = if (state.nightFilter == NightFilter.NVG) NvgGreen else NightAmber,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = state.nightFilter.shortLabel,
                        style = TelemetryMonoStyle,
                        color = IceWhite
                    )
                    if (state.lightEnhance > 0.01f) {
                        Text(
                            text = ShutterFormatters.formatLightEnhance(state.lightEnhance),
                            style = TelemetryMonoStyle,
                            color = if (state.nightFilter == NightFilter.NVG) NvgGreen else NightAmber
                        )
                    }
                }

                // Video Quality & FPS Trigger Pill (in Video mode)
                if (state.mode == CaptureMode.VIDEO) {
                    Row(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(ObsidianDeck.copy(alpha = 0.9f))
                            .border(1.dp, NightAmber.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
                            .clickable(enabled = state.feedStatus !is FeedStatus.Recording) {
                                viewModel.setShowVideoSheet(true)
                            }
                            .padding(horizontal = 12.dp)
                            .testTag("video_quality_pill"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = stringResource(R.string.cd_video_quality),
                            tint = NightAmber,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "${state.videoQuality.shortLabel} · ${state.videoFps.label} FPS",
                            style = TelemetryMonoStyle,
                            color = IceWhite
                        )
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = SteelText,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                } else {
                    // Live hardware FPS + metered exposure summary
                    val fpsStr = if (state.liveFpsEstimate > 0.5f) {
                        "${state.liveFpsEstimate.roundToInt()} FPS"
                    } else {
                        "${state.capabilities.hardwareLevelName}"
                    }
                    Box(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(ObsidianDeck.copy(alpha = 0.72f))
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = fpsStr,
                            style = TelemetryMonoStyle,
                            color = SteelText
                        )
                    }
                }
            }

            // Force-Flush / Long-Exposure Status Banner
            FeedStatusBanner(status = state.feedStatus)

            // Subtle Limited HAL notice
            if (!state.capabilities.supportsManualSensor && state.feedStatus is FeedStatus.Live) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ObsidianDeck.copy(alpha = 0.78f))
                        .border(1.dp, NightAmber.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.label_hal_limited),
                        style = MaterialTheme.typography.labelSmall,
                        color = NightAmber
                    )
                }
            }
        }

        // Transient feedback toast pill
        AnimatedVisibility(
            visible = state.toastMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 24.dp)
        ) {
            state.toastMessage?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ObsidianElevated.copy(alpha = 0.94f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, HairlineSlate)
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = IceWhite,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }
        }

        // 6. Bottom Pro Control Deck + Mode Switcher + Shutter Dock
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ProControlDeck(
                state = state,
                onSelectTab = viewModel::selectProTab,
                onShutterDrag = viewModel::onShutterDrag,
                onShutterCommit = viewModel::commitShutterSpeed,
                onShutterStep = viewModel::stepShutter,
                onIsoChange = viewModel::setIso,
                onIsoStep = viewModel::stepIso,
                onZoomChange = viewModel::setZoom,
                onZoomStep = viewModel::stepZoom,
                onLightEnhanceChange = viewModel::setLightEnhance,
                onNightFilterChange = viewModel::setNightFilter
            )

            // Mode selector strip: PHOTO | NIGHT | VIDEO
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CaptureMode.entries.forEach { mode ->
                    val selected = state.mode == mode
                    Box(
                        modifier = Modifier
                            .height(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = state.feedStatus !is FeedStatus.Recording) {
                                viewModel.setMode(mode)
                                if (mode == CaptureMode.VIDEO && !hasAudioPermission) {
                                    onRequestAudioPermission()
                                }
                            }
                            .padding(horizontal = 16.dp)
                            .testTag("mode_${mode.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = when {
                                    selected && mode == CaptureMode.VIDEO -> SignalRed
                                    selected -> NightAmber
                                    else -> SteelText
                                }
                            )
                            Box(
                                modifier = Modifier
                                    .width(if (selected) 20.dp else 0.dp)
                                    .height(2.5.dp)
                                    .clip(CircleShape)
                                    .background(if (mode == CaptureMode.VIDEO) SignalRed else NightAmber)
                            )
                        }
                    }
                }
            }

            // Shutter Dock Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Gallery Last Capture Thumbnail
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ObsidianElevated)
                        .border(1.5.dp, HairlineSlate, RoundedCornerShape(14.dp))
                        .clickable { viewModel.setShowGallerySheet(true) }
                        .testTag("gallery_button"),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = lastThumbBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = stringResource(R.string.cd_gallery),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = stringResource(R.string.cd_gallery),
                            tint = SteelText,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Concentric Pro Shutter / Record Button
                ShutterButton(
                    mode = state.mode,
                    isRecording = state.feedStatus is FeedStatus.Recording,
                    isBusy = state.feedStatus is FeedStatus.Capturing || state.feedStatus is FeedStatus.Enhancing,
                    onClick = { viewModel.onPrimaryShutterClicked(hasAudioPermission) }
                )

                // Switch Front / Back Camera Button
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(ObsidianElevated.copy(alpha = 0.92f))
                        .border(1.dp, HairlineSlate, CircleShape)
                        .clickable(enabled = state.feedStatus !is FeedStatus.Recording) {
                            viewModel.switchCamera()
                        }
                        .testTag("switch_camera_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cameraswitch,
                        contentDescription = stringResource(R.string.cd_switch_camera),
                        tint = IceWhite,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        // Video Quality & FPS Bottom Sheet
        if (state.showVideoSheet) {
            VideoQualitySheet(
                capabilities = state.capabilities,
                selectedQuality = state.videoQuality,
                selectedFps = state.videoFps,
                onSelectQuality = viewModel::setVideoQuality,
                onSelectFps = viewModel::setVideoFps,
                onDismiss = { viewModel.setShowVideoSheet(false) }
            )
        }

        // Settings & ARMv7 Diagnostics Bottom Sheet
        if (state.showSettingsSheet) {
            SettingsSheet(
                settings = state.settings,
                capabilities = state.capabilities,
                shutterFlushCount = state.shutterFlushCount,
                lastFlushMs = state.lastFlushMs,
                onAutoFlushChanged = viewModel::setAutoFlush,
                onResetModeChanged = viewModel::setShutterResetMode,
                onBakeEnhanceChanged = viewModel::setBakeLightEnhance,
                onGridChanged = viewModel::setShowGrid,
                onAudioChanged = viewModel::setRecordAudio,
                onTimerChanged = viewModel::setSelfTimer,
                onDismiss = { viewModel.setShowSettingsSheet(false) }
            )
        }

        // Full-Screen Dark Gallery Overlay
        if (state.showGallerySheet) {
            GalleryOverlay(
                items = state.galleryItems,
                repository = galleryRepo,
                onDelete = viewModel::deleteCapture,
                onClose = { viewModel.setShowGallerySheet(false) }
            )
        }
    }
}

@Composable
private fun TopHudBar(
    state: CameraUiState,
    onFlushClick: () -> Unit,
    onGridToggle: () -> Unit,
    onTimerCycle: () -> Unit,
    onTorchToggle: () -> Unit,
    onSettingsClick: () -> Unit
) {
    val isRecording = state.feedStatus is FeedStatus.Recording
    val recElapsed = (state.feedStatus as? FeedStatus.Recording)?.elapsedSec ?: 0L

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Brand / Live Recording Indicator Pill
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(if (isRecording) SignalRed else ObsidianDeck.copy(alpha = 0.85f))
                .border(
                    1.dp,
                    if (isRecording) SignalRed else HairlineSlate,
                    RoundedCornerShape(12.dp)
                )
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val dotAlpha = if (isRecording) {
                val inf = rememberInfiniteTransition(label = "rec_blink")
                inf.animateFloat(
                    initialValue = 1f,
                    targetValue = 0.25f,
                    animationSpec = infiniteRepeatable(tween(550), RepeatMode.Reverse),
                    label = "rec_dot"
                ).value
            } else 1f

            Box(
                modifier = Modifier
                    .size(8.dp)
                    .alpha(dotAlpha)
                    .clip(CircleShape)
                    .background(
                        when {
                            isRecording -> IceWhite
                            state.feedStatus is FeedStatus.Resetting -> NightAmber
                            state.feedStatus is FeedStatus.Live -> NvgGreen
                            else -> SteelText
                        }
                    )
            )
            Text(
                text = if (isRecording) {
                    "REC ${ShutterFormatters.formatDuration(recElapsed)}"
                } else {
                    "NOCTIS"
                },
                style = MaterialTheme.typography.labelLarge,
                color = IceWhite
            )
        }

        // Right-side Quick Controls
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onFlushClick,
                enabled = !isRecording,
                modifier = Modifier.testTag("manual_flush_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.action_flush_feed),
                    tint = if (state.feedStatus is FeedStatus.Resetting) NightAmber else IceWhite,
                    modifier = Modifier.size(22.dp)
                )
            }
            IconButton(
                onClick = onGridToggle,
                modifier = Modifier.testTag("grid_toggle_button")
            ) {
                Icon(
                    imageVector = if (state.settings.showGrid) Icons.Rounded.GridOn else Icons.Rounded.GridOff,
                    contentDescription = stringResource(R.string.cd_grid),
                    tint = if (state.settings.showGrid) NightAmber else SteelText,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = onTimerCycle,
                modifier = Modifier.testTag("timer_toggle_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Timer,
                        contentDescription = stringResource(R.string.cd_timer),
                        tint = if (state.settings.selfTimer != SelfTimer.OFF) NightAmber else SteelText,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            if (state.capabilities.hasFlash) {
                IconButton(
                    onClick = onTorchToggle,
                    modifier = Modifier.testTag("torch_toggle_button")
                ) {
                    Icon(
                        imageVector = if (state.torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                        contentDescription = stringResource(R.string.cd_torch),
                        tint = if (state.torchEnabled) NightAmber else SteelText,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            IconButton(
                onClick = onSettingsClick,
                modifier = Modifier.testTag("settings_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = stringResource(R.string.cd_settings),
                    tint = IceWhite,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun FeedStatusBanner(status: FeedStatus) {
    when (status) {
        is FeedStatus.Resetting -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(NightAmber.copy(alpha = 0.22f))
                    .border(1.dp, NightAmber.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(NightAmber)
                )
                Text(
                    text = status.message,
                    style = TelemetryMonoStyle,
                    color = NightAmber
                )
            }
        }
        is FeedStatus.Capturing -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianDeck.copy(alpha = 0.9f))
                    .border(1.dp, NightAmber, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                val txt = status.remainingSec?.let {
                    String.format(java.util.Locale.US, "LONG EXPOSURE · %.1fs LEFT", it)
                } ?: stringResource(R.string.label_capturing)
                Text(text = txt, style = TelemetryMonoStyle, color = NightAmber)
                LinearProgressIndicator(
                    progress = { status.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape),
                    color = NightAmber,
                    trackColor = HairlineSlate
                )
            }
        }
        is FeedStatus.Enhancing -> {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianDeck.copy(alpha = 0.9f))
                    .border(1.dp, NvgGreen.copy(alpha = 0.8f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = stringResource(R.string.label_enhancing),
                    style = TelemetryMonoStyle,
                    color = NvgGreen
                )
            }
        }
        else -> Unit
    }
}

@Composable
private fun ShutterButton(
    mode: CaptureMode,
    isRecording: Boolean,
    isBusy: Boolean,
    onClick: () -> Unit
) {
    val outerRingColor by animateColorAsState(
        targetValue = when {
            isRecording -> SignalRed
            mode == CaptureMode.VIDEO -> SignalRed.copy(alpha = 0.9f)
            mode == CaptureMode.NIGHT -> NightAmber
            else -> IceWhite
        },
        label = "shutter_outer"
    )
    val innerCorner by animateDpAsState(
        targetValue = if (isRecording) 8.dp else 32.dp,
        animationSpec = spring(dampingRatio = 0.7f),
        label = "shutter_corner"
    )
    val innerSize by animateDpAsState(
        targetValue = if (isRecording) 30.dp else 60.dp,
        animationSpec = spring(dampingRatio = 0.7f),
        label = "shutter_inner"
    )

    Box(
        modifier = Modifier
            .size(78.dp)
            .clip(CircleShape)
            .border(3.dp, outerRingColor, CircleShape)
            .clickable(enabled = !isBusy, onClick = onClick)
            .testTag("shutter_button"),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(innerSize)
                .clip(RoundedCornerShape(innerCorner))
                .background(
                    when {
                        mode == CaptureMode.VIDEO || isRecording -> SignalRed
                        mode == CaptureMode.NIGHT -> NightAmber
                        else -> IceWhite
                    }
                )
        )
    }
}

@Composable
private fun RuleOfThirdsGrid(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val color = Color.White.copy(alpha = 0.16f)
        val w = size.width
        val h = size.height
        drawLine(color, Offset(w / 3f, 0f), Offset(w / 3f, h), strokeWidth = 1f)
        drawLine(color, Offset(2f * w / 3f, 0f), Offset(2f * w / 3f, h), strokeWidth = 1f)
        drawLine(color, Offset(0f, h / 3f), Offset(w, h / 3f), strokeWidth = 1f)
        drawLine(color, Offset(0f, 2f * h / 3f), Offset(w, 2f * h / 3f), strokeWidth = 1f)
    }
}
