package com.sevenstudio.klok.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.model.RepeatSchedule
import com.sevenstudio.klok.ui.common.GroupMark
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.common.TimeKeypad
import com.sevenstudio.klok.ui.kit.ActionTile
import com.sevenstudio.klok.ui.kit.ButtonKind
import com.sevenstudio.klok.ui.kit.IconPlate
import com.sevenstudio.klok.ui.kit.KlokButton
import com.sevenstudio.klok.ui.kit.KlokDialog
import com.sevenstudio.klok.ui.kit.KlokIcons
import com.sevenstudio.klok.ui.kit.KlokSheet
import com.sevenstudio.klok.ui.kit.SettingRow
import com.sevenstudio.klok.ui.kit.SwitchRow
import com.sevenstudio.klok.ui.kit.ValueRow
import com.sevenstudio.klok.ui.kit.WordButton
import com.sevenstudio.klok.ui.theme.Klok
import com.sevenstudio.klok.ui.theme.fainter
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

/** Everything one might want to do with a single time. */
@Composable
internal fun AlarmSheet(
    alarm: AlarmItem,
    groupName: String?,
    moveTargets: List<AlarmGroup>,
    now: Long,
    timeLabel: String,
    use24Hour: Boolean,
    onDismiss: () -> Unit,
    onToggle: (Boolean) -> Unit,
    /** A new time, in minutes since midnight. */
    onTime: (Int) -> Unit,
    onChange: (AlarmItem) -> Unit,
    onSkipNext: (Boolean) -> Unit,
    onMove: (AlarmGroup) -> Unit,
    onDelete: (AlarmItem) -> Unit,
) {
    var moving by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    KlokSheet(
        title = timeLabel,
        note = listOfNotNull(alarm.label.ifBlank { null }, groupName ?: "Single alarm").joinToString(", "),
        onDismiss = onDismiss,
        // The quickest way to another time: touch the one that is there.
        onTitleClick = if (typing) null else ({ typing = true }),
        titleClickLabel = "Change the time",
        modifier = Modifier.testTag(TestTags.MOVE_ALARM_SHEET),
    ) { close ->
        if (typing) {
            TimeKeypad(alarm.totalMinutesOfDay, use24Hour, onSet = { chosen -> close { onTime(chosen) } })
        } else if (moving) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                for (group in moveTargets) {
                    SettingRow(
                        title = if (group.isStandalone) "Single alarms" else group.name,
                        onClick = { close { onMove(group) } },
                        modifier = Modifier.testTag(TestTags.moveTargetGroup(group.id)),
                        trailing = { GroupMark(group.icon, group.customEmoji, group.color) },
                    )
                }
            }
        } else {
            SwitchRow(
                "On", alarm.isEnabled, onToggle, icon = KlokIcons.Alarm,
                switchModifier = Modifier.testTag(TestTags.alarmSwitch(alarm.id)),
            )
            if (alarm.isEnabled) {
                SwitchRow(
                    "Skip once", alarm.isSkippedAt(now), onSkipNext, icon = KlokIcons.Skip,
                    switchModifier = Modifier.testTag(TestTags.alarmSkipButton(alarm.id)),
                )
            }
            if (moveTargets.isNotEmpty()) ValueRow(KlokIcons.Folder, "Move to group", { moving = true })
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KlokButton(
                    text = "Edit",
                    icon = KlokIcons.Edit,
                    onClick = { close { onChange(alarm) } },
                    kind = ButtonKind.SUN,
                    modifier = Modifier.weight(1f).testTag(TestTags.alarmTimeDigits(alarm.id)),
                )
                KlokButton(
                    text = "Delete",
                    icon = KlokIcons.Trash,
                    onClick = { close { onDelete(alarm) } },
                    modifier = Modifier.testTag(TestTags.alarmDeleteButton(alarm.id)),
                )
            }
        }
    }
}

/** Everything one might want to do with a whole group. */
@Composable
internal fun GroupSheet(
    opened: GroupWithAlarms,
    now: Long,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onAddSeveral: () -> Unit,
    onShift: (Int) -> Unit,
    onSkipToday: () -> Unit,
    onResume: () -> Unit,
    onPause: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onAddWidget: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    val id = opened.group.id
    var shifting by remember { mutableStateOf(false) }
    KlokSheet(title = opened.group.name, onDismiss = onDismiss) { close ->
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionTile(KlokIcons.Edit, "Edit", { close(onEdit) }, Modifier.weight(1f))
                when {
                    opened.group.isSkippedAt(now) -> ActionTile(KlokIcons.Play, "Resume", { close(onResume) }, Modifier.weight(1f))
                    opened.hasUpcomingToday -> ActionTile(
                        KlokIcons.Skip, "Skip today", { close(onSkipToday) },
                        Modifier.weight(1f).testTag(TestTags.groupAwakeSkipButton(id)),
                    )
                }
                ActionTile(KlokIcons.Pause, "Pause\u2026", { close(onPause) }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            ValueRow(
                KlokIcons.Add, "Add times", { close(onAddSeveral) },
                Modifier.testTag(TestTags.groupSequenceButton(id)),
            )
            if (opened.alarms.isNotEmpty()) {
                ValueRow(KlokIcons.Shift, "Shift all", { shifting = !shifting }, unfolded = shifting)
                AnimatedVisibility(shifting) {
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 10.dp).testTag(TestTags.SHIFT_GROUP_DIALOG),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (delta in listOf(-60, -15, -5, 5, 15, 60)) {
                            val amount = if (delta % 60 == 0) "${abs(delta) / 60} h" else "${abs(delta)}"
                            KlokButton(
                                text = (if (delta < 0) "\u2212" else "+") + amount,
                                onClick = { close { onShift(delta) } },
                                height = 48.dp,
                                compact = true,
                                modifier = Modifier.weight(1f).semantics {
                                    contentDescription = "Shift ${abs(delta)} minutes ${if (delta < 0) "earlier" else "later"}"
                                },
                            )
                        }
                    }
                }
            }
            ValueRow(KlokIcons.Widget, "Add widget", { close(onAddWidget) }, leads = false)
            ValueRow(KlokIcons.Copy, "Duplicate", { close(onDuplicate) }, leads = false)
            if (canMoveUp) ValueRow(KlokIcons.Up, "Move up", { close(onMoveUp) }, Modifier.testTag(TestTags.groupMoveUp(id)), leads = false)
            if (canMoveDown) ValueRow(KlokIcons.Down, "Move down", { close(onMoveDown) }, Modifier.testTag(TestTags.groupMoveDown(id)), leads = false)
            ValueRow(KlokIcons.Trash, "Delete", { close(onDelete) }, leads = false, tint = Klok.colors.alert)
        }
    }
}

@Composable
internal fun DeleteGroupDialog(name: String, alarmCount: Int?, onDismiss: () -> Unit, onDelete: () -> Unit) {
    KlokDialog(
        title = "Delete ${name.ifBlank { "this group" }}?",
        onDismiss = onDismiss,
        modifier = Modifier.testTag(TestTags.DELETE_GROUP_CONFIRM_DIALOG),
        actions = {
            WordButton("Cancel", onDismiss)
            KlokButton("Delete", onDelete, kind = ButtonKind.ALERT, height = 48.dp)
        },
    ) {
        Text(
            text = when (alarmCount) {
                null -> "Its alarms will be deleted too."
                1 -> "1 alarm will be deleted too."
                else -> "$alarmCount alarms will be deleted too."
            },
            style = Klok.type.body,
            color = Klok.colors.dim,
        )
    }
}

/** Picks the first day the group rings again. */
@Composable
internal fun PauseDialog(zoneId: ZoneId, onDismiss: () -> Unit, onConfirm: (Long) -> Unit) {
    val today = remember(zoneId) { LocalDate.now(zoneId) }
    val locale = LocalConfiguration.current.locales[0]
    var chosen by remember { mutableStateOf(today.plusDays(1)) }
    var month by remember { mutableStateOf(YearMonth.from(chosen)) }
    KlokDialog(
        title = "Pause until",
        onDismiss = onDismiss,
        actions = {
            WordButton("Cancel", onDismiss)
            KlokButton(
                text = "Pause",
                onClick = { onConfirm(chosen.atStartOfDay(zoneId).toInstant().toEpochMilli()) },
                kind = ButtonKind.SUN,
                height = 48.dp,
            )
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)),
                style = Klok.type.label,
                modifier = Modifier.weight(1f),
            )
            val canGoBack = month > YearMonth.from(today)
            IconPlate(KlokIcons.Back, "Previous month", { if (canGoBack) month = month.minusMonths(1) }, Modifier.alpha(if (canGoBack) 1f else 0.3f))
            IconPlate(KlokIcons.Next, "Next month", { month = month.plusMonths(1) })
        }
        Row {
            for (day in DayOfWeek.entries) {
                Text(
                    RepeatSchedule.dayShortName(day).take(2),
                    style = Klok.type.note,
                    color = Klok.colors.dim,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        val lead = month.atDay(1).dayOfWeek.value - 1
        for (week in 0 until (lead + month.lengthOfMonth() + 6) / 7) {
            Row {
                for (column in 0..6) {
                    val number = week * 7 + column - lead + 1
                    val date = if (number in 1..month.lengthOfMonth()) month.atDay(number) else null
                    val selectable = date != null && date > today
                    val isChosen = date == chosen
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .then(if (isChosen) Modifier.background(Klok.colors.sun) else Modifier)
                            .then(if (selectable) Modifier.selectable(isChosen) { chosen = date } else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (date != null) {
                            Text(
                                "$number",
                                style = Klok.type.body,
                                color = when {
                                    isChosen -> Klok.colors.onSun
                                    selectable -> Klok.colors.ink
                                    else -> Klok.colors.dim.fainter(0.45f)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
