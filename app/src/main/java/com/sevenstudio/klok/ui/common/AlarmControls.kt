package com.sevenstudio.klok.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sevenstudio.klok.model.GroupColor
import com.sevenstudio.klok.model.GroupIcon
import com.sevenstudio.klok.model.RepeatSchedule
import com.sevenstudio.klok.model.VibrationPattern
import com.sevenstudio.klok.ui.kit.Choice
import com.sevenstudio.klok.ui.kit.IconPlate
import com.sevenstudio.klok.ui.kit.KlokIcons
import com.sevenstudio.klok.ui.kit.KlokSlider
import com.sevenstudio.klok.ui.kit.SwitchRow
import com.sevenstudio.klok.ui.kit.VolumeSlope
import com.sevenstudio.klok.ui.theme.Klok
import com.sevenstudio.klok.ui.theme.toAccentPalette
import java.time.DayOfWeek

/** The emoji or drawing a group was given, or nothing. */
@Composable
fun GroupMark(
    icon: GroupIcon,
    customEmoji: String?,
    color: GroupColor,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 24.dp,
) {
    val emoji = customEmoji?.trim().orEmpty()
    val vector = KlokIcons.forGroup(icon)
    when {
        emoji.isNotEmpty() -> Text(
            text = emoji,
            fontSize = (size.value * 0.8f).sp,
            lineHeight = size.value.sp,
            modifier = modifier.alpha(if (enabled) 1f else 0.5f),
        )
        vector != null -> Icon(
            imageVector = vector,
            contentDescription = null,
            tint = if (enabled) color.toAccentPalette(Klok.colors.isDark).accent else Klok.colors.dim,
            modifier = modifier.size(size),
        )
    }
}

/** The week along one horizon: on the days the alarm rings, the sun is up. */
@Composable
fun RepeatSchedulePicker(
    schedule: RepeatSchedule,
    onScheduleChange: (RepeatSchedule) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val colors = Klok.colors
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.fillMaxWidth().height(76.dp)) {
            Row(Modifier.matchParentSize()) {
                for (day in DayOfWeek.entries) {
                    val rings = day in schedule.days
                    val rise by animateFloatAsState(if (rings) 1f else 0f, label = "day")
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .toggleable(
                                value = rings,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Checkbox,
                            ) {
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                onScheduleChange(schedule.toggleDay(day))
                            }
                            .semantics { contentDescription = RepeatSchedule.dayShortName(day) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Canvas(Modifier.fillMaxWidth().height(42.dp).clipToBounds()) {
                            val r = 11.dp.toPx()
                            val y = size.height + r * 0.35f - (r * 2.05f) * rise
                            drawCircle(lerp(colors.line, colors.sun, rise), r, Offset(size.width / 2, y))
                        }
                        Box(Modifier.fillMaxWidth().height(3.dp).background(colors.ink))
                        Spacer(Modifier.height(7.dp))
                        Text(
                            text = RepeatSchedule.dayShortName(day).take(2),
                            style = Klok.type.note,
                            fontWeight = if (rings) FontWeight(700) else FontWeight(400),
                            color = if (rings) colors.ink else colors.dim,
                        )
                    }
                }
            }
        }
        Choice(
            options = listOf(
                RepeatSchedule.WEEKDAYS to "Weekdays",
                RepeatSchedule.DAILY to "Every day",
                RepeatSchedule.ONCE to "Once",
            ),
            selected = schedule,
            onSelect = onScheduleChange,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GroupColorPicker(
    selectedColor: GroupColor,
    onColorSelected: (GroupColor) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        for (option in GroupColor.entries) {
            val isSelected = option == selectedColor
            val accent = option.toAccentPalette(Klok.colors.isDark).accent
            // Shown as they are used: the colour of the hour.
            Box(
                modifier = Modifier
                    .size(width = 38.dp, height = 48.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .then(if (isSelected) Modifier.border(2.dp, Klok.colors.ink, RoundedCornerShape(11.dp)) else Modifier)
                    .selectable(isSelected, role = Role.RadioButton) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onColorSelected(option)
                    }
                    .semantics { contentDescription = option.displayName },
                contentAlignment = Alignment.Center,
            ) {
                Text("7", style = Klok.type.hour, color = accent)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GroupIconPicker(
    selectedIcon: GroupIcon,
    accentColor: GroupColor,
    onIconSelected: (GroupIcon) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val colors = Klok.colors
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (option in GroupIcon.entries) {
            val isSelected = option == selectedIcon
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (isSelected) colors.ink else colors.raised)
                    .selectable(isSelected, role = Role.RadioButton) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onIconSelected(option)
                    }
                    .semantics { contentDescription = option.displayName },
                contentAlignment = Alignment.Center,
            ) {
                val vector = KlokIcons.forGroup(option)
                val tint = if (isSelected) colors.ground else accentColor.toAccentPalette(colors.isDark).accent
                if (vector != null) {
                    Icon(vector, null, tint = tint, modifier = Modifier.size(24.dp))
                } else {
                    Text("None", style = Klok.type.note, color = if (isSelected) colors.ground else colors.ink)
                }
            }
        }
    }
}

@Composable
fun VibrationPatternPicker(
    selected: VibrationPattern,
    onSelect: (VibrationPattern) -> Unit,
    modifier: Modifier = Modifier,
) {
    Choice(
        options = VibrationPattern.entries.map { it to it.displayName },
        selected = selected,
        onSelect = onSelect,
        modifier = modifier,
        itemTestTag = { TestTags.vibrationPatternChip(it.name) },
    )
}

@Composable
fun SunriseMinutesPicker(
    selectedMinutes: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Choice(
        options = listOf(0 to "Off", 1 to "1 min", 3 to "3 min", 5 to "5 min"),
        selected = if (selectedMinutes in setOf(0, 1, 3, 5)) selectedMinutes else 0,
        onSelect = onSelect,
        modifier = modifier,
        itemTestTag = { TestTags.sunriseChip(it) },
    )
}

/** How loud, and how gradually. */
@Composable
fun ProgressiveVolumeSection(
    enabled: Boolean,
    startPercent: Int,
    maxPercent: Int,
    rampSeconds: Int,
    onEnabledChange: (Boolean) -> Unit,
    onStartPercentChange: (Int) -> Unit,
    onMaxPercentChange: (Int) -> Unit,
    onRampSecondsChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    isPreviewing: Boolean = false,
    previewEnabled: Boolean = true,
    onTogglePreview: (() -> Unit)? = null,
) {
    val start = startPercent.coerceIn(5, 95)
    val peak = maxPercent.coerceIn(maxOf(10, start), 100)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SwitchRow(
            title = "Gradual volume",
            detail = if (enabled) "$start% \u2192 $peak%" else "$peak%",
            checked = enabled,
            onCheckedChange = onEnabledChange,
            switchModifier = Modifier.testTag(TestTags.PROGRESSIVE_VOLUME_SWITCH),
        )
        if (enabled) {
            VolumeSlope(start, peak, onStartPercentChange, onMaxPercentChange)
        } else {
            KlokSlider(
                value = peak.coerceIn(30, 100),
                onValueChange = onMaxPercentChange,
                range = 30..100,
                name = "Volume",
                modifier = Modifier.testTag(TestTags.PROGRESSIVE_MAX_SLIDER),
            )
        }
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                if (enabled) {
                    Choice(
                        options = listOf(15 to "15 s", 30 to "30 s", 60 to "1 min", 120 to "2 min", 300 to "5 min"),
                        selected = if (rampSeconds in setOf(15, 30, 60, 120, 300)) rampSeconds else 30,
                        onSelect = onRampSecondsChange,
                    )
                }
            }
            if (onTogglePreview != null) {
                IconPlate(
                    icon = if (isPreviewing) KlokIcons.Stop else KlokIcons.Play,
                    description = if (isPreviewing) "Stop preview" else "Hear it",
                    onClick = { if (previewEnabled) onTogglePreview() },
                    tint = Klok.colors.onSun,
                    modifier = Modifier
                        .testTag(TestTags.SOUND_PREVIEW_BUTTON)
                        .alpha(if (previewEnabled) 1f else 0.4f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Klok.colors.sun),
                )
            }
        }
    }
}
