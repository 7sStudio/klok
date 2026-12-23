package com.sevenstudio.klok.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.common.TimeFormatting
import com.sevenstudio.klok.ui.kit.KlokIcons
import com.sevenstudio.klok.ui.theme.Klok
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * Alarms set out like the board at a tram stop: the hour once, then its minutes. Six alarms between
 * 7:23 and 8:50 take two lines and can be read in one look.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun Timetable(
    alarms: List<AlarmItem>,
    hourColor: Color,
    use24Hour: Boolean,
    nowEpochMillis: Long,
    zoneId: ZoneId,
    groupRings: Boolean,
    nextAlarmId: Long?,
    onOpen: (AlarmItem) -> Unit,
    onToggle: (AlarmItem) -> Unit,
    modifier: Modifier = Modifier,
    addTag: String? = null,
    onAdd: (() -> Unit)? = null,
) {
    val hours = remember(alarms) {
        alarms.sortedBy { it.totalMinutesOfDay }.groupBy { it.hour }.toList()
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        hours.forEachIndexed { index, (hour, inHour) ->
            Row(Modifier.fillMaxWidth()) {
                HourLabel(hour, use24Hour, if (groupRings) hourColor else Klok.colors.dim)
                FlowRow(Modifier.weight(1f)) {
                    for (alarm in inHour) {
                        MinuteCell(
                            alarm = alarm,
                            use24Hour = use24Hour,
                            now = nowEpochMillis,
                            zoneId = zoneId,
                            groupRings = groupRings,
                            isNext = alarm.id == nextAlarmId,
                            onOpen = { onOpen(alarm) },
                            onToggle = { onToggle(alarm) },
                        )
                    }
                    if (onAdd != null && index == hours.lastIndex) AddCell(onAdd, addTag)
                }
            }
        }
        if (hours.isEmpty() && onAdd != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("No times yet", style = Klok.type.body, color = Klok.colors.dim)
                AddCell(onAdd, addTag)
            }
        }
    }
}

/** The same board for times that are not alarms yet. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TimeBoard(
    times: List<LocalTime>,
    hourColor: Color,
    use24Hour: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    minuteTag: ((Int) -> String)? = null,
    onRemove: ((LocalTime) -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for ((hour, inHour) in times.sorted().groupBy { it.hour }) {
            Row(Modifier.fillMaxWidth()) {
                HourLabel(hour, use24Hour, hourColor, compact)
                FlowRow(Modifier.weight(1f)) {
                    for (time in inHour) {
                        Box(
                            Modifier
                                .defaultMinSize(minWidth = if (compact) 38.dp else 54.dp, minHeight = if (compact) 34.dp else 50.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .then(
                                    if (onRemove != null) {
                                        Modifier.clickable(onClickLabel = "Remove") { onRemove(time) }
                                    } else {
                                        Modifier
                                    },
                                )
                                .then(if (minuteTag != null) Modifier.testTag(minuteTag(times.indexOf(time))) else Modifier),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("%02d".format(time.minute), style = Klok.type.minute.scaled(compact), color = Klok.colors.ink)
                        }
                    }
                }
            }
        }
    }
}

private fun TextStyle.scaled(compact: Boolean) = if (compact) copy(fontSize = 21.sp, lineHeight = 26.sp) else this

@Composable
private fun HourLabel(hour: Int, use24Hour: Boolean, color: Color, compact: Boolean = false) {
    Row(
        modifier = Modifier
            .width(if (compact) 34.dp else if (use24Hour) 58.dp else 72.dp)
            .padding(top = if (compact) 4.dp else 6.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.Bottom,
    ) {
        val shown = if (use24Hour) hour else (hour + 11) % 12 + 1
        Text("$shown", style = Klok.type.hour.scaled(compact), color = color)
        if (!use24Hour) {
            Text(
                text = if (hour < 12) "am" else "pm",
                style = Klok.type.note,
                color = color,
                modifier = Modifier.padding(start = 3.dp, bottom = 5.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MinuteCell(
    alarm: AlarmItem,
    use24Hour: Boolean,
    now: Long,
    zoneId: ZoneId,
    groupRings: Boolean,
    isNext: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
) {
    val colors = Klok.colors
    val skipped = alarm.isSkippedAt(now)
    val snoozedUntil = alarm.snoozedUntilEpochMillis?.takeIf { alarm.isSnoozedAt(now) }
        ?.let { Instant.ofEpochMilli(it).atZone(zoneId).toLocalTime() }
    val rings = groupRings && alarm.isEnabled && !skipped
    val shape = RoundedCornerShape(12.dp)
    val content = when {
        isNext -> colors.onSun
        rings -> colors.ink
        else -> colors.dim.copy(alpha = if (alarm.isEnabled) 0.85f else 0.55f)
    }
    val note = when {
        snoozedUntil != null -> "until ${TimeFormatting.formatTimeParts(snoozedUntil, use24Hour).clockText}"
        alarm.label.isNotBlank() -> alarm.label
        else -> null
    }
    val state = when {
        snoozedUntil != null -> "Snoozed"
        skipped -> "Skipped once"
        !alarm.isEnabled -> "Off"
        !groupRings -> "On, but its group is not ringing"
        isNext -> "On, rings next"
        else -> "On"
    }
    Column(
        modifier = Modifier
            .padding(end = 1.dp)
            .clip(shape)
            .then(if (isNext) Modifier.background(colors.sun) else Modifier)
            .then(if (snoozedUntil != null && !isNext) Modifier.border(2.dp, colors.sun, shape) else Modifier)
            .combinedClickable(
                onClick = onOpen,
                onLongClick = onToggle,
                onLongClickLabel = if (alarm.isEnabled) "Turn off" else "Turn on",
            )
            .defaultMinSize(minWidth = 54.dp, minHeight = 50.dp)
            .testTag(TestTags.alarmRow(alarm.id))
            .semantics(mergeDescendants = true) {
                contentDescription = TimeFormatting.formatTime(alarm.localTime, use24Hour) +
                    if (alarm.label.isNotBlank()) ", ${alarm.label}" else ""
                stateDescription = state
            }
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "%02d".format(alarm.minute),
            style = Klok.type.minute,
            fontWeight = when {
                isNext -> FontWeight(700)
                rings -> FontWeight(500)
                else -> FontWeight(400)
            },
            color = content,
            textDecoration = if (skipped) TextDecoration.LineThrough else null,
        )
        if (note != null) {
            Text(
                text = note,
                style = Klok.type.note.copy(fontSize = 13.sp, lineHeight = 16.sp),
                color = if (isNext) colors.onSun else colors.dim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 92.dp),
            )
        }
    }
}

@Composable
private fun AddCell(onAdd: () -> Unit, tag: String?) {
    Box(
        modifier = Modifier
            .size(width = 54.dp, height = 50.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = "Add a time", onClick = onAdd)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .semantics { contentDescription = "Add a time" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(KlokIcons.Add, null, tint = Klok.colors.dim, modifier = Modifier.size(22.dp))
    }
}
