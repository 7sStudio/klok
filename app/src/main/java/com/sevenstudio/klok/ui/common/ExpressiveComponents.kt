package com.sevenstudio.klok.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Weekend
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sevenstudio.klok.R
import com.sevenstudio.klok.model.GroupColor
import com.sevenstudio.klok.model.GroupIcon
import com.sevenstudio.klok.model.RepeatSchedule
import com.sevenstudio.klok.model.VibrationPattern
import com.sevenstudio.klok.ui.theme.LocalCadenceDarkTheme
import com.sevenstudio.klok.ui.theme.toAccentPalette
import java.time.DayOfWeek
import kotlin.math.roundToInt

fun GroupIcon.toVectorIcon(): ImageVector? = when (this) {
    GroupIcon.NONE -> null
    GroupIcon.ALARM -> Icons.Rounded.Alarm
    GroupIcon.WORK -> Icons.Rounded.Work
    GroupIcon.FITNESS -> Icons.Rounded.FitnessCenter
    GroupIcon.SLEEP -> Icons.Rounded.Bedtime
    GroupIcon.TRAVEL -> Icons.Rounded.Flight
    GroupIcon.WEEKEND -> Icons.Rounded.Weekend
    GroupIcon.STUDY -> Icons.Rounded.School
    GroupIcon.SUN -> Icons.Rounded.WbSunny
}

fun hasGroupVisualIcon(icon: GroupIcon, customEmoji: String?): Boolean =
    !customEmoji.isNullOrBlank() || icon != GroupIcon.NONE

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GroupIconBadge(
    icon: GroupIcon,
    customEmoji: String?,
    accentColor: GroupColor,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 36.dp,
) {
    val cleanEmoji = customEmoji?.trim().orEmpty()
    val vector = icon.toVectorIcon()
    if (cleanEmoji.isEmpty() && vector == null) return

    val darkTheme = LocalCadenceDarkTheme.current
    val palette = accentColor.toAccentPalette(darkTheme)
    val badgeShape = MaterialShapes.SoftBurst.toShape()

    Surface(
        modifier = modifier.size(size),
        shape = badgeShape,
        color = if (enabled) palette.container else MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (cleanEmoji.isNotEmpty()) {
                Text(
                    text = cleanEmoji,
                    fontSize = (size.value * 0.48f).sp,
                    modifier = Modifier.alpha(if (enabled) 1f else 0.55f),
                )
            } else if (vector != null) {
                Icon(
                    imageVector = vector,
                    contentDescription = null,
                    tint = if (enabled) palette.onContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size((size.value * 0.56f).dp),
                )
            }
        }
    }
}

@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RepeatSchedulePicker(
    schedule: RepeatSchedule,
    onScheduleChange: (RepeatSchedule) -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onAccentColor: Color = MaterialTheme.colorScheme.onPrimary,
) {
    val haptics = LocalHapticFeedback.current
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val presets = listOf(
                "Weekdays" to RepeatSchedule.WEEKDAYS,
                "Daily" to RepeatSchedule.DAILY,
                "Once" to RepeatSchedule.ONCE,
            )
            presets.forEach { (label, preset) ->
                val isSelected = schedule == preset
                TextButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onScheduleChange(preset)
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DayOfWeek.entries.forEach { day ->
                val isSelected = day in schedule.days
                val cornerRadius by animateDpAsState(
                    targetValue = if (isSelected) 22.dp else 14.dp,
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    label = "dayCorner",
                )
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) {
                        accentColor
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLowest
                    },
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                    label = "dayBg",
                )
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) {
                        onAccentColor
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                    label = "dayText",
                )

                val dayShape = RoundedCornerShape(cornerRadius)
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(dayShape)
                        .semantics {
                            contentDescription = RepeatSchedule.dayShortName(day)
                            selected = isSelected
                        }
                        .clickable(role = Role.Checkbox) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onScheduleChange(schedule.toggleDay(day))
                        },
                    shape = dayShape,
                    color = bgColor,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = RepeatSchedule.daySingleLetter(day),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = textColor,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Material 3 Expressive segmented row shape matching Android 17 Pixel Clock:
 * outer corners 20.dp, inner stacked corners 4.dp separated by 2.dp gaps.
 */
fun segmentedRowShape(index: Int, count: Int): RoundedCornerShape = when {
    count <= 1 -> RoundedCornerShape(20.dp)
    index == 0 -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 4.dp, bottomEnd = 4.dp)
    index == count - 1 -> RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
    else -> RoundedCornerShape(4.dp)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GroupColorPicker(
    selectedColor: GroupColor,
    onColorSelected: (GroupColor) -> Unit,
    modifier: Modifier = Modifier,
) {
    val darkTheme = LocalCadenceDarkTheme.current
    val haptics = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GroupColor.entries.forEach { colorOption ->
            val palette = colorOption.toAccentPalette(darkTheme)
            val isSelected = colorOption == selectedColor
            val scale by animateFloatAsState(
                targetValue = if (isSelected) 1.12f else 1f,
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                label = "colorScale",
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(role = Role.RadioButton) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onColorSelected(colorOption)
                    }
                    .padding(4.dp)
                    .semantics {
                        contentDescription = colorOption.displayName
                        selected = isSelected
                    },
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .scale(scale)
                        .clip(CircleShape)
                        .background(palette.accent)
                        .then(
                            if (isSelected) {
                                Modifier.border(
                                    width = 3.dp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    shape = CircleShape,
                                )
                            } else {
                                Modifier
                            }
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = palette.onAccent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GroupIconPicker(
    selectedIcon: GroupIcon,
    accentColor: GroupColor,
    onIconSelected: (GroupIcon) -> Unit,
    modifier: Modifier = Modifier,
) {
    val darkTheme = LocalCadenceDarkTheme.current
    val haptics = LocalHapticFeedback.current
    val palette = accentColor.toAccentPalette(darkTheme)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GroupIcon.entries.forEach { iconOption ->
            val isSelected = iconOption == selectedIcon
            val scale by animateFloatAsState(
                targetValue = if (isSelected) 1.06f else 1f,
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                label = "iconScale",
            )
            Surface(
                modifier = Modifier
                    .scale(scale)
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(role = Role.RadioButton) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onIconSelected(iconOption)
                    }
                    .semantics {
                        contentDescription = iconOption.displayName
                        selected = isSelected
                    },
                shape = RoundedCornerShape(18.dp),
                color = if (isSelected) palette.container else MaterialTheme.colorScheme.surfaceContainerHigh,
                border = if (isSelected) BorderStroke(1.5.dp, palette.accent) else null,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val vector = iconOption.toVectorIcon()
                    if (vector != null) {
                        Icon(
                            imageVector = vector,
                            contentDescription = null,
                            tint = if (isSelected) palette.onContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Text(
                        text = iconOption.displayName,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isSelected) palette.onContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> ExpressiveChoiceChipRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    chipTestTag: ((T) -> String)? = null,
) {
    val haptics = LocalHapticFeedback.current
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            FilterChip(
                selected = isSelected,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(value)
                },
                label = { Text(label) },
                shape = RoundedCornerShape(14.dp),
                modifier = if (chipTestTag != null) {
                    Modifier.testTag(chipTestTag(value))
                } else {
                    Modifier
                },
            )
        }
    }
}

@Composable
fun <T> SingleRowChoiceChipRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    chipTestTag: ((T) -> String)? = null,
) {
    val haptics = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            FilterChip(
                selected = isSelected,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(value)
                },
                label = { Text(label) },
                shape = RoundedCornerShape(14.dp),
                modifier = if (chipTestTag != null) {
                    Modifier.testTag(chipTestTag(value))
                } else {
                    Modifier
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> ConnectedButtonGroupRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    itemTestTag: ((T) -> String)? = null,
) {
    val haptics = LocalHapticFeedback.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, (value, label) ->
            val checked = value == selected
            val shapes = when {
                options.size == 1 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                index == options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            FilledTonalToggleButton(
                checked = checked,
                onCheckedChange = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(value)
                },
                shapes = shapes,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (itemTestTag != null) Modifier.testTag(itemTestTag(value)) else Modifier
                    ),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun VibrationPatternPicker(
    selected: VibrationPattern,
    onSelect: (VibrationPattern) -> Unit,
    modifier: Modifier = Modifier,
    onPreviewPattern: ((VibrationPattern) -> Unit)? = null,
) {
    ConnectedButtonGroupRow(
        options = VibrationPattern.entries.map { it to it.displayName },
        selected = selected,
        onSelect = { pattern ->
            onSelect(pattern)
            onPreviewPattern?.invoke(pattern)
        },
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
    ConnectedButtonGroupRow(
        options = listOf(
            0 to "Off",
            1 to "1m",
            3 to "3m",
            5 to "5m",
        ),
        selected = if (selectedMinutes in setOf(0, 1, 3, 5)) selectedMinutes else 0,
        onSelect = onSelect,
        modifier = modifier,
        itemTestTag = { TestTags.sunriseChip(it) },
    )
}

/**
 * Unified Progressive Alarm Sound control:
 * - Toggle progressive ramp ON/OFF
 * - Inline 3-second progressive sound preview Play/Stop tonal icon button
 * - Single Material 3 [RangeSlider] (5%..100% with 5% snapping & haptics) for Start % -> Peak %
 * - Ramp duration chips (15s, 30s, 60s, 2m, 5m)
 */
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
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    isPreviewing: Boolean = false,
    previewEnabled: Boolean = true,
    onTogglePreview: (() -> Unit)? = null,
) {
    val safeStart = startPercent.coerceIn(5, 95)
    val safeMax = maxPercent.coerceIn(maxOf(10, safeStart), 100)
    val haptics = LocalHapticFeedback.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = containerColor,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_alarm_progressive),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Gradual volume",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                    )
                    if (!enabled) {
                        Text(
                            text = "Fixed at $safeMax%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onEnabledChange(it)
                    },
                    modifier = Modifier.testTag(TestTags.PROGRESSIVE_VOLUME_SWITCH),
                )
            }

            if (enabled) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Start $safeStart%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Peak $safeMax%",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (onTogglePreview != null) {
                            SoundPreviewIconButton(
                                isPreviewing = isPreviewing,
                                enabled = previewEnabled,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onTogglePreview()
                                },
                            )
                        }
                    }
                    RangeSlider(
                        value = safeStart.toFloat()..safeMax.toFloat(),
                        onValueChange = { range ->
                            val snappedStart = ((range.start / 5f).roundToInt() * 5).coerceIn(5, 95)
                            val snappedMax = ((range.endInclusive / 5f).roundToInt() * 5)
                                .coerceIn(maxOf(snappedStart, 10), 100)
                            if (snappedStart != safeStart || snappedMax != safeMax) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            if (snappedStart != safeStart) onStartPercentChange(snappedStart)
                            if (snappedMax != safeMax) onMaxPercentChange(snappedMax)
                        },
                        valueRange = 5f..100f,
                        steps = 18,
                        colors = SliderDefaults.colors(
                            activeTickColor = Color.Transparent,
                            inactiveTickColor = Color.Transparent,
                        ),
                        modifier = Modifier.testTag(TestTags.PROGRESSIVE_START_SLIDER),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Volume", style = MaterialTheme.typography.labelMedium)
                            Text(
                                text = "$safeMax%",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (onTogglePreview != null) {
                            SoundPreviewIconButton(
                                isPreviewing = isPreviewing,
                                enabled = previewEnabled,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onTogglePreview()
                                },
                            )
                        }
                    }
                    Slider(
                        value = safeMax.coerceIn(30, 100).toFloat(),
                        onValueChange = { raw ->
                            val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(30, 100)
                            if (snapped != safeMax) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onMaxPercentChange(snapped)
                            }
                        },
                        valueRange = 30f..100f,
                        modifier = Modifier.testTag(TestTags.PROGRESSIVE_MAX_SLIDER),
                    )
                }
            }

            if (enabled) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Ramp",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ExpressiveChoiceChipRow(
                        options = listOf(
                            15 to "15s",
                            30 to "30s",
                            60 to "60s",
                            120 to "2m",
                            300 to "5m",
                        ),
                        selected = if (rampSeconds in setOf(15, 30, 60, 120, 300)) rampSeconds else 30,
                        onSelect = onRampSecondsChange,
                    )
                }
            }
        }
    }
}

@Composable
private fun SoundPreviewIconButton(
    isPreviewing: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val pulseScale = if (isPreviewing) {
        val infiniteTransition = rememberInfiniteTransition(label = "previewPulse")
        val animated by infiniteTransition.animateFloat(
            initialValue = 0.96f,
            targetValue = 1.08f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 650, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "previewScale",
        )
        animated
    } else {
        1f
    }

    FilledTonalIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(36.dp)
            .scale(pulseScale)
            .testTag(TestTags.SOUND_PREVIEW_BUTTON),
        shape = CircleShape,
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = if (isPreviewing) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            },
            contentColor = if (isPreviewing) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSecondaryContainer
            },
        ),
    ) {
        Icon(
            imageVector = if (isPreviewing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
            contentDescription = if (isPreviewing) "Stop sound preview" else "Preview alarm sound",
            modifier = Modifier.size(20.dp),
        )
    }
}
