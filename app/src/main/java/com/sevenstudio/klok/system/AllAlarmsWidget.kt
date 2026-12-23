package com.sevenstudio.klok.system

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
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
        Board {
            Column(GlanceModifier.fillMaxSize().padding(start = 16.dp, end = 10.dp, top = 6.dp)) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Glyph(KlokIcons.Alarm, Hue.ink)
                    Spacer(GlanceModifier.size(8.dp))
                    Words(
                        if (next != null) "Rings ${state.day(next.at)}, ${state.time(next.at)}" else if (boards.isEmpty() && singles.isEmpty()) "No alarms" else "All alarms off",
                        16.sp, bold = true, modifier = GlanceModifier.defaultWeight(),
                    )
                    Box(
                        GlanceModifier.size(56.dp, 48.dp).clickable(openKlok(MainActivity.SHORTCUT_QUICK_ALARM)).semantics { contentDescription = "New alarm" },
                        contentAlignment = Alignment.Center,
                    ) { Glyph(KlokIcons.NewAlarm, Hue.ink, 24.dp) }
                }
                LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    items(boards) { GroupRow(it, state) }
                    items(singles) { (owner, alarm) -> SingleRow(owner, alarm, state) }
                    item { Spacer(GlanceModifier.height(8.dp)) }
                }
            }
        }
    }

    @Composable
    private fun GroupRow(board: GroupWithAlarms, state: WidgetState) {
        val group = board.group
        val paused = group.isEnabled && group.isSkippedAt(state.now)
        val next = state.nextOf(board)
        Row(GlanceModifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            GroupGlyph(group, lit = group.isEnabled && !paused)
            Column(GlanceModifier.defaultWeight().clickable(openKlok())) {
                Words(group.name, 16.sp, if (group.isEnabled) Hue.ink else Hue.dim, bold = true)
                Words(
                    when {
                        next != null && paused -> "Resumes ${state.day(next)}"
                        next != null -> "${state.day(next).replaceFirstChar { it.uppercase() }}, ${state.time(next)}"
                        else -> TimeFormatting.formatCompactTimeRange(board.alarms, state.use24Hour)
                    },
                    13.sp, Hue.dim,
                )
            }
            WidgetSwitch(group.isEnabled, group.name, SwitchGroup.to(group.id, !group.isEnabled), paused)
        }
    }

    @Composable
    private fun SingleRow(owner: GroupWithAlarms, alarm: AlarmItem, state: WidgetState) {
        val time = TimeFormatting.formatTime(alarm.localTime, state.use24Hour)
        val at = state.trigger(owner, alarm)
        val day = at?.let(state::day) ?: (alarm.scheduleOverride ?: owner.group.defaultSchedule).shortLabel()
        Row(GlanceModifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(GlanceModifier.defaultWeight().clickable(openKlok())) {
                Words(time, 20.sp, if (alarm.isEnabled) Hue.ink else Hue.dim, bold = true)
                Words(if (alarm.label.isBlank()) day.replaceFirstChar { it.uppercase() } else "${alarm.label}, $day", 13.sp, Hue.dim)
            }
            WidgetSwitch(alarm.isEnabled, time, SwitchAlarm.to(alarm.id, !alarm.isEnabled))
        }
    }
}
