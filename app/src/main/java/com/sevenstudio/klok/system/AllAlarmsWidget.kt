package com.sevenstudio.klok.system

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import com.sevenstudio.klok.MainActivity
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.ui.common.TimeFormatting
import com.sevenstudio.klok.ui.kit.KlokIcons

/** Every group and every single alarm, each with its switch. */
class AllAlarmsWidget : KlokWidget() {
    override val usualSize = DpSize(360.dp, 290.dp)

    @Composable
    override fun Content(state: WidgetState, appWidgetId: Int) {
        if (state.isLocked) return LockedBoard()
        val boards = state.boards
        val singles = state.singles
        val next = state.next
        val row = LocalSize.current.isRow
        val wide = LocalSize.current.width >= 300.dp
        Board {
            Column(
                GlanceModifier.fillMaxSize().padding(start = 16.dp, end = 10.dp, top = if (row) 0.dp else 6.dp),
                verticalAlignment = if (row) Alignment.CenterVertically else Alignment.Top,
            ) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Glyph(KlokIcons.Alarm, Hue.ink)
                    Spacer(GlanceModifier.size(8.dp))
                    Words(
                        if (next != null) (if (wide) "Rings ${state.day(next.at)}, " else "") + state.time(next.at) else if (boards.isEmpty() && singles.isEmpty()) "No alarms" else "All alarms off",
                        16.sp, bold = true, modifier = GlanceModifier.defaultWeight(),
                    )
                    Box(
                        GlanceModifier.size(56.dp, 48.dp).clickable(openKlok(MainActivity.SHORTCUT_QUICK_ALARM)).semantics { contentDescription = "New alarm" },
                        contentAlignment = Alignment.Center,
                    ) { Glyph(KlokIcons.NewAlarm, Hue.ink, 24.dp) }
                }
                if (!row) AlarmList(state, Tones.board, GlanceModifier.fillMaxWidth().defaultWeight())
            }
        }
    }
}

/** Groups first, then single alarms, as in the app. */
@Composable
internal fun AlarmList(state: WidgetState, tones: Tones, modifier: GlanceModifier) = LazyColumn(modifier) {
    items(state.boards) { GroupRow(it, state, tones) }
    items(state.singles) { (owner, alarm) -> SingleRow(owner, alarm, state, tones) }
    item { Spacer(GlanceModifier.height(8.dp)) }
}

@Composable
private fun GroupRow(board: GroupWithAlarms, state: WidgetState, tones: Tones) {
    val group = board.group
    val paused = group.isEnabled && group.isSkippedAt(state.now)
    val next = state.nextOf(board)
    Row(GlanceModifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        GroupGlyph(group, lit = group.isEnabled && !paused, tones = tones)
        Column(GlanceModifier.defaultWeight().clickable(openKlok())) {
            Words(group.name, 16.sp, if (group.isEnabled) tones.ink else tones.dim, bold = true)
            Words(
                when {
                    next != null && paused -> "Resumes ${state.day(next)}"
                    next != null -> state.dayAndTime(next, narrow = LocalSize.current.width < 240.dp)
                    else -> TimeFormatting.formatCompactTimeRange(board.alarms, state.use24Hour)
                },
                13.sp, tones.dim,
            )
        }
        WidgetSwitch(group.isEnabled, group.name, SwitchGroup.to(group.id, !group.isEnabled), paused, tones)
    }
}

@Composable
private fun SingleRow(owner: GroupWithAlarms, alarm: AlarmItem, state: WidgetState, tones: Tones) {
    val time = TimeFormatting.formatTime(alarm.localTime, state.use24Hour)
    val at = state.trigger(owner, alarm)
    val day = at?.let(state::day) ?: (alarm.scheduleOverride ?: owner.group.defaultSchedule).shortLabel()
    Row(GlanceModifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(GlanceModifier.defaultWeight().clickable(openKlok())) {
            Words(time, 20.sp, if (alarm.isEnabled) tones.ink else tones.dim, bold = true)
            Words(if (alarm.label.isBlank()) day.replaceFirstChar { it.uppercase() } else "${alarm.label}, $day", 13.sp, tones.dim)
        }
        WidgetSwitch(alarm.isEnabled, time, SwitchAlarm.to(alarm.id, !alarm.isEnabled), tones = tones)
    }
}
