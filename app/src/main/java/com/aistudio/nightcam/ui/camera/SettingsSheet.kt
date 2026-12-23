package com.aistudio.nightcam.ui.camera

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import com.aistudio.nightcam.camera.CameraSettings
import com.aistudio.nightcam.camera.SelfTimer
import com.aistudio.nightcam.camera.ShutterFormatters
import com.aistudio.nightcam.camera.ShutterResetMode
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
fun SettingsSheet(
    settings: CameraSettings,
    capabilities: CameraCapabilities,
    shutterFlushCount: Int,
    lastFlushMs: Long,
    onAutoFlushChanged: (Boolean) -> Unit,
    onResetModeChanged: (ShutterResetMode) -> Unit,
    onBakeEnhanceChanged: (Boolean) -> Unit,
    onGridChanged: (Boolean) -> Unit,
    onAudioChanged: (Boolean) -> Unit,
    onTimerChanged: (SelfTimer) -> Unit,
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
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
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = null,
                        tint = NightAmber
                    )
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = IceWhite
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_close),
                        tint = SteelText
                    )
                }
            }

            // ARMv7 Shutter Feed Force-Reset Block
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(ObsidianElevated)
                    .border(1.dp, NightAmber.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = NightAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.settings_shutter_reset_title),
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = IceWhite
                            )
                            Text(
                                text = stringResource(R.string.settings_shutter_reset_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = SteelText
                            )
                        }
                    }
                    Switch(
                        checked = settings.autoFlushOnShutterChange,
                        onCheckedChange = onAutoFlushChanged,
                        modifier = Modifier.testTag("switch_auto_flush"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF0A0D12),
                            checkedTrackColor = NightAmber
                        )
                    )
                }

                ResetModeOptionCard(
                    title = stringResource(R.string.settings_reset_session),
                    description = stringResource(R.string.settings_reset_session_desc),
                    selected = settings.shutterResetMode == ShutterResetMode.SESSION_FLUSH,
                    enabled = settings.autoFlushOnShutterChange,
                    onClick = { onResetModeChanged(ShutterResetMode.SESSION_FLUSH) }
                )
                ResetModeOptionCard(
                    title = stringResource(R.string.settings_reset_device),
                    description = stringResource(R.string.settings_reset_device_desc),
                    selected = settings.shutterResetMode == ShutterResetMode.FULL_DEVICE_REOPEN,
                    enabled = settings.autoFlushOnShutterChange,
                    onClick = { onResetModeChanged(ShutterResetMode.FULL_DEVICE_REOPEN) }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Flushes performed: $shutterFlushCount",
                        style = MaterialTheme.typography.labelSmall,
                        color = SteelText
                    )
                    Text(
                        text = if (lastFlushMs > 0L) "Last flush: ${lastFlushMs}ms" else "Ready",
                        style = MaterialTheme.typography.labelSmall,
                        color = NvgGreen
                    )
                }
            }

            // General Camera Toggles
            ToggleRow(
                title = stringResource(R.string.settings_bake_enhance),
                subtitle = stringResource(R.string.settings_bake_enhance_desc),
                checked = settings.bakeLightEnhance,
                onCheckedChange = onBakeEnhanceChanged
            )
            HorizontalDivider(color = HairlineSlate.copy(alpha = 0.6f))
            ToggleRow(
                title = stringResource(R.string.settings_grid),
                subtitle = "Overlay 3×3 framing guides on live viewfinder",
                checked = settings.showGrid,
                onCheckedChange = onGridChanged
            )
            HorizontalDivider(color = HairlineSlate.copy(alpha = 0.6f))
            ToggleRow(
                title = stringResource(R.string.settings_audio),
                subtitle = "Capture AAC audio track during video recording",
                checked = settings.recordAudio,
                onCheckedChange = onAudioChanged
            )
            HorizontalDivider(color = HairlineSlate.copy(alpha = 0.6f))

            // Self timer chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.settings_timer),
                    style = MaterialTheme.typography.bodyLarge,
                    color = IceWhite
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SelfTimer.entries.forEach { timer ->
                        val active = settings.selfTimer == timer
                        Box(
                            modifier = Modifier
                                .height(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) NightAmber else ObsidianElevated)
                                .border(1.dp, if (active) NightAmber else HairlineSlate, RoundedCornerShape(10.dp))
                                .clickable { onTimerChanged(timer) }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = timer.label,
                                style = TelemetryMonoStyle,
                                color = if (active) Color(0xFF0A0D12) else IceWhite
                            )
                        }
                    }
                }
            }

            // Hardware & ARMv7 Diagnostics
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(ObsidianElevated)
                    .border(1.dp, HairlineSlate, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Memory,
                        contentDescription = null,
                        tint = SteelText,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.settings_hardware_info),
                        style = MaterialTheme.typography.labelLarge,
                        color = SteelText
                    )
                }
                DiagnosticRow("Device ABI", Build.SUPPORTED_ABIS.joinToString(", ").ifBlank { "armeabi-v7a" })
                DiagnosticRow("Camera2 HAL Level", capabilities.hardwareLevelName)
                DiagnosticRow("Manual Sensor", if (capabilities.supportsManualSensor) "SUPPORTED" else "AE COMP FALLBACK")
                DiagnosticRow(
                    "Shutter Range",
                    "${ShutterFormatters.formatShutter(capabilities.minShutterNs)} – ${ShutterFormatters.formatShutter(capabilities.maxShutterNs)}"
                )
                DiagnosticRow("ISO Range", "${capabilities.minIso} – ${capabilities.maxIso}")
                DiagnosticRow("Max Zoom", ShutterFormatters.formatZoom(capabilities.maxDigitalZoom))
                DiagnosticRow("Still Output", "${capabilities.photoSize.width}×${capabilities.photoSize.height}")
                DiagnosticRow("Live Stream", "${capabilities.previewSize.width}×${capabilities.previewSize.height}")
            }
        }
    }
}

@Composable
private fun ResetModeOptionCard(
    title: String,
    description: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected && enabled) NightAmberSoft else ObsidianDeck.copy(alpha = 0.7f))
            .border(
                1.dp,
                if (selected && enabled) NightAmber.copy(alpha = 0.8f) else HairlineSlate,
                RoundedCornerShape(12.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = if (selected) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (selected && enabled) NightAmber else MutedText,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (enabled) IceWhite else MutedText
            )
            Text(
                text = description,
                style = MaterialTheme.typography.labelSmall,
                color = SteelText
            )
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = IceWhite
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = SteelText
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF0A0D12),
                checkedTrackColor = NightAmber
            )
        )
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = SteelText)
        Text(text = value, style = TelemetryMonoStyle, color = IceWhite)
    }
}
