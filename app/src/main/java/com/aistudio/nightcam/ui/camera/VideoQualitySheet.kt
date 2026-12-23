package com.aistudio.nightcam.ui.camera

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aistudio.nightcam.R
import com.aistudio.nightcam.camera.CameraCapabilities
import com.aistudio.nightcam.camera.VideoFps
import com.aistudio.nightcam.camera.VideoQuality
import com.aistudio.nightcam.ui.theme.HairlineSlate
import com.aistudio.nightcam.ui.theme.IceWhite
import com.aistudio.nightcam.ui.theme.MutedText
import com.aistudio.nightcam.ui.theme.NightAmber
import com.aistudio.nightcam.ui.theme.NightAmberSoft
import com.aistudio.nightcam.ui.theme.NvgGreen
import com.aistudio.nightcam.ui.theme.ObsidianDeck
import com.aistudio.nightcam.ui.theme.ObsidianElevated
import com.aistudio.nightcam.ui.theme.SteelText
import com.aistudio.nightcam.ui.theme.TelemetryMonoStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoQualitySheet(
    capabilities: CameraCapabilities,
    selectedQuality: VideoQuality,
    selectedFps: VideoFps,
    onSelectQuality: (VideoQuality) -> Unit,
    onSelectFps: (VideoFps) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianDeck,
        contentColor = IceWhite,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Videocam,
                        contentDescription = null,
                        tint = NightAmber
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.video_quality_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = IceWhite
                        )
                        Text(
                            text = "${selectedQuality.shortLabel} (${selectedQuality.dimensionLabel}) · ${selectedFps.label} FPS",
                            style = TelemetryMonoStyle,
                            color = NightAmber
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_close),
                        tint = SteelText
                    )
                }
            }

            // Resolution grid: 360p -> 4K
            Text(
                text = stringResource(R.string.video_resolution_label),
                style = MaterialTheme.typography.labelLarge,
                color = SteelText
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                VideoQuality.entries.chunked(3).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { quality ->
                            val isSupported = capabilities.isQualitySupported(quality)
                            val isSelected = selectedQuality == quality
                            QualityCard(
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("video_quality_${quality.shortLabel}"),
                                quality = quality,
                                isSelected = isSelected,
                                isSupported = isSupported,
                                onClick = {
                                    if (isSupported) onSelectQuality(quality)
                                }
                            )
                        }
                    }
                }
            }

            // Frame Rate (FPS) control
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Speed,
                    contentDescription = null,
                    tint = SteelText,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stringResource(R.string.video_fps_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = SteelText
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VideoFps.entries.forEach { fps ->
                    val supported = capabilities.isFpsSupported(selectedQuality, fps)
                    val isSelected = selectedFps == fps
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                when {
                                    isSelected -> NightAmber
                                    supported -> ObsidianElevated
                                    else -> ObsidianElevated.copy(alpha = 0.45f)
                                }
                            )
                            .border(
                                1.dp,
                                when {
                                    isSelected -> NightAmber
                                    supported -> HairlineSlate
                                    else -> HairlineSlate.copy(alpha = 0.4f)
                                },
                                RoundedCornerShape(12.dp)
                            )
                            .clickable(enabled = supported) { onSelectFps(fps) }
                            .testTag("video_fps_${fps.label}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = fps.label,
                                style = TelemetryMonoStyle.copy(fontWeight = FontWeight.Bold),
                                color = when {
                                    isSelected -> Color(0xFF0A0D12)
                                    supported -> IceWhite
                                    else -> MutedText
                                }
                            )
                            if (fps != VideoFps.AUTO) {
                                Text(
                                    text = "FPS",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = when {
                                        isSelected -> Color(0xFF3A2700)
                                        supported -> SteelText
                                        else -> MutedText.copy(alpha = 0.6f)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Hardware range info footer
            val fpsSummary = capabilities.availableFpsRanges
                .joinToString(" · ") { if (it.lower == it.upper) "${it.upper}" else "${it.lower}-${it.upper}" }
                .ifBlank { "15–30" }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianElevated)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Sensor FPS Ranges",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SteelText
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = fpsSummary,
                    style = TelemetryMonoStyle,
                    color = NvgGreen,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun QualityCard(
    quality: VideoQuality,
    isSelected: Boolean,
    isSupported: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = when {
        isSelected -> NightAmberSoft
        isSupported -> ObsidianElevated
        else -> ObsidianElevated.copy(alpha = 0.42f)
    }
    val border = when {
        isSelected -> NightAmber
        isSupported -> HairlineSlate
        else -> HairlineSlate.copy(alpha = 0.35f)
    }

    Box(
        modifier = modifier
            .height(74.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.5.dp, border, RoundedCornerShape(14.dp))
            .clickable(enabled = isSupported, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Column(
            modifier = Modifier.align(Alignment.CenterStart),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (isSupported) NvgGreen else MutedText.copy(alpha = 0.5f))
                )
                Text(
                    text = quality.shortLabel,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = when {
                        isSelected -> NightAmber
                        isSupported -> IceWhite
                        else -> MutedText
                    }
                )
            }
            Text(
                text = quality.dimensionLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (isSupported) SteelText else MutedText.copy(alpha = 0.6f)
            )
            Text(
                text = if (isSupported) "${quality.bitrateBps / 1_000_000} Mbps" else "N/A",
                style = MaterialTheme.typography.labelSmall,
                color = if (isSelected) NightAmber else MutedText
            )
        }
        if (isSelected) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = NightAmber,
                modifier = Modifier
                    .size(16.dp)
                    .align(Alignment.TopEnd)
            )
        }
    }
}
