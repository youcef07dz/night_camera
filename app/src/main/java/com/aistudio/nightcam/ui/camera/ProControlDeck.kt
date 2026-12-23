package com.aistudio.nightcam.ui.camera

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.ShutterSpeed
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aistudio.nightcam.R
import com.aistudio.nightcam.camera.CameraUiState
import com.aistudio.nightcam.camera.NightFilter
import com.aistudio.nightcam.camera.ProControlTab
import com.aistudio.nightcam.camera.ShutterFormatters
import com.aistudio.nightcam.ui.theme.HairlineSlate
import com.aistudio.nightcam.ui.theme.IceWhite
import com.aistudio.nightcam.ui.theme.MutedText
import com.aistudio.nightcam.ui.theme.NightAmber
import com.aistudio.nightcam.ui.theme.NightAmberSoft
import com.aistudio.nightcam.ui.theme.NvgGreen
import com.aistudio.nightcam.ui.theme.ObsidianDeck
import com.aistudio.nightcam.ui.theme.ObsidianElevated
import com.aistudio.nightcam.ui.theme.ReadoutMonoStyle
import com.aistudio.nightcam.ui.theme.SteelText
import com.aistudio.nightcam.ui.theme.TelemetryMonoStyle
import kotlin.math.abs

@Composable
fun ProControlDeck(
    state: CameraUiState,
    onSelectTab: (ProControlTab) -> Unit,
    onShutterDrag: (Long) -> Unit,
    onShutterCommit: (Long?) -> Unit,
    onShutterStep: (Int) -> Unit,
    onIsoChange: (Int?) -> Unit,
    onIsoStep: (Int) -> Unit,
    onZoomChange: (Float) -> Unit,
    onZoomStep: (Float) -> Unit,
    onLightEnhanceChange: (Float) -> Unit,
    onNightFilterChange: (NightFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeAccent = when (state.nightFilter) {
        NightFilter.NVG -> NvgGreen
        else -> NightAmber
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Expandable precision ruler panel for the active tab
        AnimatedVisibility(
            visible = state.activeTab != null,
            enter = expandVertically(spring(dampingRatio = 0.85f)) + fadeIn(),
            exit = shrinkVertically(spring(dampingRatio = 0.85f)) + fadeOut()
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, HairlineSlate.copy(alpha = 0.9f), RoundedCornerShape(18.dp)),
                shape = RoundedCornerShape(18.dp),
                color = ObsidianDeck.copy(alpha = 0.92f)
            ) {
                when (state.activeTab) {
                    ProControlTab.SHUTTER -> ShutterControlPanel(
                        state = state,
                        accent = activeAccent,
                        onDrag = onShutterDrag,
                        onCommit = onShutterCommit,
                        onStep = onShutterStep
                    )
                    ProControlTab.ISO -> IsoControlPanel(
                        state = state,
                        accent = activeAccent,
                        onIsoChange = onIsoChange,
                        onStep = onIsoStep
                    )
                    ProControlTab.ZOOM -> ZoomControlPanel(
                        state = state,
                        accent = activeAccent,
                        onZoomChange = onZoomChange,
                        onStep = onZoomStep
                    )
                    ProControlTab.LIGHT -> LightEnhancePanel(
                        state = state,
                        accent = activeAccent,
                        onEnhanceChange = onLightEnhanceChange,
                        onFilterChange = onNightFilterChange
                    )
                    null -> Unit
                }
            }
        }

        // Compact 4-pill pro parameter strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ObsidianDeck.copy(alpha = 0.88f))
                .border(1.dp, HairlineSlate.copy(alpha = 0.75f), RoundedCornerShape(16.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ProTabChip(
                modifier = Modifier
                    .weight(1f)
                    .testTag("tab_shutter"),
                label = stringResource(R.string.tab_shutter),
                value = ShutterFormatters.formatShutter(state.effectiveShutterNs),
                icon = Icons.Rounded.ShutterSpeed,
                isSelected = state.activeTab == ProControlTab.SHUTTER,
                isManualActive = state.shutterNs != null,
                accent = activeAccent,
                onClick = { onSelectTab(ProControlTab.SHUTTER) }
            )
            ProTabChip(
                modifier = Modifier
                    .weight(1f)
                    .testTag("tab_iso"),
                label = stringResource(R.string.tab_iso),
                value = ShutterFormatters.formatIso(state.iso),
                icon = Icons.Rounded.WbSunny,
                isSelected = state.activeTab == ProControlTab.ISO,
                isManualActive = state.iso != null,
                accent = activeAccent,
                onClick = { onSelectTab(ProControlTab.ISO) }
            )
            ProTabChip(
                modifier = Modifier
                    .weight(1f)
                    .testTag("tab_zoom"),
                label = stringResource(R.string.tab_zoom),
                value = ShutterFormatters.formatZoom(state.zoomRatio),
                icon = Icons.Rounded.ZoomIn,
                isSelected = state.activeTab == ProControlTab.ZOOM,
                isManualActive = state.zoomRatio > 1.05f,
                accent = activeAccent,
                onClick = { onSelectTab(ProControlTab.ZOOM) }
            )
            ProTabChip(
                modifier = Modifier
                    .weight(1f)
                    .testTag("tab_light"),
                label = stringResource(R.string.tab_gain),
                value = ShutterFormatters.formatLightEnhance(state.lightEnhance),
                icon = Icons.Rounded.AutoAwesome,
                isSelected = state.activeTab == ProControlTab.LIGHT,
                isManualActive = state.lightEnhance > 0.01f,
                accent = if (state.nightFilter == NightFilter.NVG) NvgGreen else activeAccent,
                onClick = { onSelectTab(ProControlTab.LIGHT) }
            )
        }
    }
}

@Composable
private fun ProTabChip(
    label: String,
    value: String,
    icon: ImageVector,
    isSelected: Boolean,
    isManualActive: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (isSelected) accent.copy(alpha = 0.16f) else Color.Transparent
    val borderColor = if (isSelected) accent.copy(alpha = 0.7f) else Color.Transparent

    Box(
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isSelected || isManualActive) accent else MutedText,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) accent else SteelText
                )
            }
            Text(
                text = value,
                style = TelemetryMonoStyle.copy(
                    fontWeight = if (isManualActive || isSelected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (isSelected || isManualActive) IceWhite else SteelText,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ShutterControlPanel(
    state: CameraUiState,
    accent: Color,
    onDrag: (Long) -> Unit,
    onCommit: (Long?) -> Unit,
    onStep: (Int) -> Unit
) {
    val caps = state.capabilities
    val displayNs = state.effectiveShutterNs
    val sliderFraction = remember(displayNs, caps.minShutterNs, caps.maxShutterNs) {
        val target = displayNs ?: (1_000_000_000L / 30L)
        ShutterFormatters.shutterToFraction(target, caps.minShutterNs, caps.maxShutterNs)
    }
    val presets = remember(caps.minShutterNs, caps.maxShutterNs) {
        ShutterFormatters.presetsForShutter(caps.minShutterNs, caps.maxShutterNs)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ControlHeaderRow(
            title = "SHUTTER SPEED",
            value = ShutterFormatters.formatShutter(displayNs),
            badgeText = if (state.settings.autoFlushOnShutterChange) "FLUSH ON SET" else null,
            badgeAccent = accent,
            isAuto = state.shutterNs == null,
            resetLabel = stringResource(R.string.label_auto),
            onReset = { onCommit(null) }
        )

        RulerSliderRow(
            value = sliderFraction,
            accent = accent,
            testTag = "shutter_slider",
            onDecrease = { onStep(-1) },
            onIncrease = { onStep(1) },
            onValueChange = { frac ->
                onDrag(ShutterFormatters.fractionToShutter(frac, caps.minShutterNs, caps.maxShutterNs))
            },
            onValueChangeFinished = {
                onCommit(state.previewDragShutterNs ?: state.shutterNs)
            }
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PresetPill(
                text = "AUTO",
                selected = state.shutterNs == null,
                accent = accent,
                onClick = { onCommit(null) }
            )
            presets.forEach { presetNs ->
                val isSelected = state.shutterNs != null && abs(presetNs - state.shutterNs) <= maxOf(50_000L, presetNs / 20L)
                PresetPill(
                    text = ShutterFormatters.formatShutter(presetNs),
                    selected = isSelected,
                    accent = accent,
                    onClick = { onCommit(presetNs) }
                )
            }
        }
    }
}

@Composable
private fun IsoControlPanel(
    state: CameraUiState,
    accent: Color,
    onIsoChange: (Int?) -> Unit,
    onStep: (Int) -> Unit
) {
    val caps = state.capabilities
    val sliderFraction = remember(state.iso, caps.minIso, caps.maxIso) {
        val target = state.iso ?: 400
        ShutterFormatters.isoToFraction(target, caps.minIso, caps.maxIso)
    }
    val presets = remember(caps.minIso, caps.maxIso) {
        ShutterFormatters.presetsForIso(caps.minIso, caps.maxIso)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ControlHeaderRow(
            title = "ISO SENSITIVITY",
            value = ShutterFormatters.formatIso(state.iso),
            badgeText = "${caps.minIso}–${caps.maxIso}",
            badgeAccent = SteelText,
            isAuto = state.iso == null,
            resetLabel = stringResource(R.string.label_auto),
            onReset = { onIsoChange(null) }
        )

        RulerSliderRow(
            value = sliderFraction,
            accent = accent,
            testTag = "iso_slider",
            onDecrease = { onStep(-1) },
            onIncrease = { onStep(1) },
            onValueChange = { frac ->
                onIsoChange(ShutterFormatters.fractionToIso(frac, caps.minIso, caps.maxIso))
            },
            onValueChangeFinished = {}
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PresetPill(
                text = "AUTO",
                selected = state.iso == null,
                accent = accent,
                onClick = { onIsoChange(null) }
            )
            presets.forEach { presetIso ->
                PresetPill(
                    text = presetIso.toString(),
                    selected = state.iso == presetIso,
                    accent = accent,
                    onClick = { onIsoChange(presetIso) }
                )
            }
        }
    }
}

@Composable
private fun ZoomControlPanel(
    state: CameraUiState,
    accent: Color,
    onZoomChange: (Float) -> Unit,
    onStep: (Float) -> Unit
) {
    val maxZ = state.capabilities.maxDigitalZoom.coerceAtLeast(1.1f)
    val frac = ((state.zoomRatio - 1.0f) / (maxZ - 1.0f)).coerceIn(0f, 1f)
    val presets = remember(maxZ) {
        buildList {
            add(1.0f)
            if (maxZ >= 2.0f) add(2.0f)
            if (maxZ >= 3.0f) add(3.0f)
            if (maxZ >= 4.0f) add(4.0f)
            if (maxZ >= 6.0f) add(6.0f)
            if (maxZ > last() + 0.3f) add(maxZ)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ControlHeaderRow(
            title = "OPTICAL / DIGITAL ZOOM",
            value = ShutterFormatters.formatZoom(state.zoomRatio),
            badgeText = "MAX ${ShutterFormatters.formatZoom(maxZ)}",
            badgeAccent = SteelText,
            isAuto = state.zoomRatio <= 1.05f,
            resetLabel = "1.0×",
            onReset = { onZoomChange(1.0f) }
        )

        RulerSliderRow(
            value = frac,
            accent = accent,
            testTag = "zoom_slider",
            onDecrease = { onStep(-0.2f) },
            onIncrease = { onStep(0.2f) },
            onValueChange = { f ->
                onZoomChange(1.0f + f * (maxZ - 1.0f))
            },
            onValueChangeFinished = {}
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            presets.forEach { preset ->
                val isMax = preset == maxZ && preset > 1.5f
                PresetPill(
                    text = if (isMax) "MAX" else ShutterFormatters.formatZoom(preset),
                    selected = abs(state.zoomRatio - preset) < 0.12f,
                    accent = accent,
                    onClick = { onZoomChange(preset) }
                )
            }
        }
    }
}

@Composable
private fun LightEnhancePanel(
    state: CameraUiState,
    accent: Color,
    onEnhanceChange: (Float) -> Unit,
    onFilterChange: (NightFilter) -> Unit
) {
    val boostAccent = if (state.nightFilter == NightFilter.NVG) NvgGreen else accent
    val presets = listOf(0f to "OFF", 0.25f to "+1×", 0.48f to "+2×", 0.72f to "+3×", 1.0f to "MAX")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ControlHeaderRow(
            title = "LIVE LIGHT ENHANCE",
            value = ShutterFormatters.formatLightEnhance(state.lightEnhance),
            badgeText = ShutterFormatters.formatLightEv(state.lightEnhance),
            badgeAccent = boostAccent,
            isAuto = state.lightEnhance <= 0.01f,
            resetLabel = stringResource(R.string.label_off),
            onReset = { onEnhanceChange(0f) }
        )

        RulerSliderRow(
            value = state.lightEnhance,
            accent = boostAccent,
            testTag = "light_enhance_slider",
            onDecrease = { onEnhanceChange(state.lightEnhance - 0.1f) },
            onIncrease = { onEnhanceChange(state.lightEnhance + 0.1f) },
            onValueChange = onEnhanceChange,
            onValueChangeFinished = {}
        )

        // Gain presets + Night Vision filter chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            presets.forEach { (lvl, lbl) ->
                PresetPill(
                    text = lbl,
                    selected = abs(state.lightEnhance - lvl) < 0.06f,
                    accent = boostAccent,
                    onClick = { onEnhanceChange(lvl) }
                )
            }
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(22.dp)
                    .background(HairlineSlate)
            )
            NightFilter.entries.forEach { filter ->
                val filterAccent = if (filter == NightFilter.NVG) NvgGreen else NightAmber
                PresetPill(
                    text = filter.shortLabel,
                    selected = state.nightFilter == filter,
                    accent = filterAccent,
                    onClick = { onFilterChange(filter) }
                )
            }
        }
    }
}

@Composable
private fun ControlHeaderRow(
    title: String,
    value: String,
    badgeText: String?,
    badgeAccent: Color,
    isAuto: Boolean,
    resetLabel: String,
    onReset: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = SteelText
            )
            if (badgeText != null) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(badgeAccent.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    if (badgeAccent == NightAmber) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = badgeAccent,
                            modifier = Modifier.size(10.dp)
                        )
                    }
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeAccent
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = value,
                style = ReadoutMonoStyle,
                color = IceWhite
            )
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isAuto) NightAmberSoft else ObsidianElevated)
                    .border(
                        1.dp,
                        if (isAuto) NightAmber.copy(alpha = 0.7f) else HairlineSlate,
                        RoundedCornerShape(8.dp)
                    )
                    .clickable(onClick = onReset)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = resetLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isAuto) NightAmber else SteelText
                )
            }
        }
    }
}

@Composable
private fun RulerSliderRow(
    value: Float,
    accent: Color,
    testTag: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onDecrease,
            modifier = Modifier.testTag("${testTag}_minus")
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(ObsidianElevated)
                    .border(1.dp, HairlineSlate, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = stringResource(R.string.cd_decrease),
                    tint = IceWhite,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .height(48.dp),
            contentAlignment = Alignment.Center
        ) {
            // Precision tick-mark scale behind slider
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 10.dp)
            ) {
                val tickCount = 24
                for (i in 0..tickCount) {
                    val x = (i.toFloat() / tickCount) * size.width
                    val isMajor = i % 4 == 0
                    val tickH = if (isMajor) size.height * 0.85f else size.height * 0.45f
                    drawLine(
                        color = if (isMajor) Color(0xFF4B5B72) else Color(0xFF283244),
                        start = Offset(x, size.height),
                        end = Offset(x, size.height - tickH),
                        strokeWidth = if (isMajor) 2f else 1.2f
                    )
                }
            }

            Slider(
                value = value.coerceIn(0f, 1f),
                onValueChange = onValueChange,
                onValueChangeFinished = onValueChangeFinished,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(testTag),
                colors = SliderDefaults.colors(
                    thumbColor = accent,
                    activeTrackColor = accent,
                    inactiveTrackColor = HairlineSlate
                )
            )
        }

        IconButton(
            onClick = onIncrease,
            modifier = Modifier.testTag("${testTag}_plus")
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(ObsidianElevated)
                    .border(1.dp, HairlineSlate, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.cd_increase),
                    tint = IceWhite,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun PresetPill(
    text: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .height(36.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) accent else ObsidianElevated)
            .border(1.dp, if (selected) accent else HairlineSlate, RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = TelemetryMonoStyle.copy(fontWeight = FontWeight.SemiBold),
            color = if (selected) Color(0xFF0A0D12) else IceWhite
        )
    }
}
