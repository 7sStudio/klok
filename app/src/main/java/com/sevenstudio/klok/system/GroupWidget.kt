package com.sevenstudio.klok.system

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.background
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
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.ui.common.TimeFormatting
import com.sevenstudio.klok.ui.kit.KlokIcons
import com.sevenstudio.klok.ui.scene.SilhouetteInk
import com.sevenstudio.klok.ui.scene.SnowInk

/** One group: its switch, its next alarm and, where there is room, its timetable as in the app. */
class GroupWidget(
    override val usualSize: DpSize = DpSize(360.dp, 190.dp),
    /** For showing a widget that is not on the home screen yet. */
    private val groupId: Long? = null,
) : KlokWidget() {
    @Composable
    override fun Content(state: WidgetState, appWidgetId: Int) {
        if (state.isLocked) return LockedBoard()
        val chosen = groupId ?: WidgetGroupPrefs.getGroupId(LocalContext.current, appWidgetId)
        val board = state.boards.firstOrNull { it.group.id == chosen }
            ?: state.boards.firstOrNull { it.group.isEnabled }
            ?: state.boards.firstOrNull()
        if (board == null) {
            return Board {
                Column(GlanceModifier.fillMaxSize().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Words("No groups yet", 17.sp, bold = true)
                    Words("Make one in Klok", 14.sp, Hue.dim)
                }
            }
        }
        val size = LocalSize.current
        val next = state.nextOf(board)
        val group = board.group
        val paused = group.isEnabled && group.isSkippedAt(state.now)
        val rings = group.isEnabled && !paused
        val status = when {
            !group.isEnabled -> "Off"
            next == null -> group.defaultSchedule.shortLabel()
            paused -> "Resumes ${state.day(next)}"
            else -> "Rings ${state.day(next)}"
        }
        if (size.isCell) return Cell(state, board, next, rings, paused)
        if (size.isPage) return Page(state, board, rings, paused, status)
        Board {
            if (size.isRow) {
                Row(GlanceModifier.fillMaxSize().padding(start = 14.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (size.width >= 220.dp) GroupGlyph(group, rings)
                    Column(GlanceModifier.defaultWeight()) {
                        Words(group.name, if (size.width < 220.dp) 14.sp else 17.sp, bold = true)
                        Words(if (rings && next != null) state.dayAndTime(next, narrow = size.width < 220.dp) else status, 13.sp, Hue.dim)
                    }
                    WidgetSwitch(group.isEnabled, group.name, SwitchGroup.to(group.id, !group.isEnabled), paused)
                }
            } else if (size.width < 200.dp) {
                Small(state, board, next, rings, paused, status)
            } else {
                Column(GlanceModifier.fillMaxSize().padding(start = 16.dp, end = 10.dp, top = 8.dp)) {
                    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        GroupGlyph(group, rings)
                        Column(GlanceModifier.defaultWeight()) {
                            Words(group.name, 17.sp, bold = true)
                            Words(status, 13.sp, Hue.dim)
                        }
                        if (paused) {
                            Pill("Resume", "Resume ${group.name}", ResumeGroup.of(group.id))
                            Spacer(GlanceModifier.width(4.dp))
                        }
                        WidgetSwitch(group.isEnabled, group.name, SwitchGroup.to(group.id, !group.isEnabled), paused)
                    }
                    Spacer(GlanceModifier.height(4.dp))
                    Timetable(state, board, rings, next, Tones.board, size.width - 26.dp, GlanceModifier.fillMaxWidth().defaultWeight())
                    val ring = state.nextRingOf(board)
                    if (rings && ring != null && size.height >= 240.dp) {
                        Row(GlanceModifier.fillMaxWidth().padding(bottom = 8.dp)) {
                            Pill("Skip ${state.day(ring.at)}", "Skip ${group.name} ${state.day(ring.at)}", SkipNext.of(ring), icon = KlokIcons.Skip)
                        }
                    }
                }
            }
        }
    }

    /** The landscape this group rings in, its times, and what one may want to change the evening before. */
    @Composable
    private fun Page(state: WidgetState, board: GroupWithAlarms, rings: Boolean, paused: Boolean, status: String) {
        val size = LocalSize.current
        val group = board.group
        val ring = state.nextRingOf(board)
        val at = ring?.at ?: state.evening
        val order = PictureOrder(state.morning(at), ring?.let { state.parts(it.at) }, DpSize(size.width, size.landscape.height * 0.88f), goesOn = true, hasWordsBelow = false)
        val sky = Hue.always(if (order.morning.darkLetters) SilhouetteInk else SnowInk)
        val tones = Tones.land(order.morning.floor)
        Board(ground = Hue.always(order.morning.floor)) {
            Column(GlanceModifier.fillMaxSize()) {
                Box(GlanceModifier.fillMaxWidth().height(order.size.height)) {
                    Landscape(order, pictures ?: WidgetPictures(LocalContext.current))
                    Row(GlanceModifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(GlanceModifier.defaultWeight()) {
                            Words(group.name, 20.sp, sky, bold = true)
                            Words(status, 14.sp, sky)
                        }
                        WidgetSwitch(group.isEnabled, group.name, SwitchGroup.to(group.id, !group.isEnabled), paused, tones)
                    }
                }
                if (ring != null) Facts(state.facts(ring.at), tones)
                Timetable(
                    state, board, rings, ring?.at, tones, size.width - 26.dp,
                    GlanceModifier.fillMaxWidth().defaultWeight().padding(start = 16.dp, end = 10.dp),
                )
                Row(GlanceModifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (paused) {
                        Pill("Resume", "Resume ${group.name}", ResumeGroup.of(group.id), Glass, tones.ink, KlokIcons.Play)
                    } else if (ring != null) {
                        Pill("Skip ${state.day(ring.at)}", "Skip ${group.name} ${state.day(ring.at)}", SkipNext.of(ring), Glass, tones.ink, KlokIcons.Skip)
                    }
                    Spacer(GlanceModifier.defaultWeight())
                    if (group.isEnabled && size.width >= 300.dp) {
                        Pill("\u221215", "Ring 15 minutes earlier from now on", ShiftGroup.by(group.id, -15), Glass, tones.ink)
                        Spacer(GlanceModifier.width(6.dp))
                        Pill("+15 min", "Ring 15 minutes later from now on", ShiftGroup.by(group.id, 15), Glass, tones.ink)
                    }
                }
            }
        }
    }

    @Composable
    private fun Timetable(state: WidgetState, board: GroupWithAlarms, rings: Boolean, next: Long?, tones: Tones, width: Dp, modifier: GlanceModifier) {
        val room = ((width - HOUR - 6.dp) / MINUTE).toInt().coerceAtLeast(1)
        LazyColumn(modifier) {
            items(lines(board.alarms, room)) { TimetableLine(it, state, board, rings, next, tones) }
            item { Spacer(GlanceModifier.height(10.dp)) }
        }
    }

    /** A single button: yellow while the group rings. */
    @Composable
    private fun Cell(state: WidgetState, board: GroupWithAlarms, next: Long?, rings: Boolean, paused: Boolean) {
        val group = board.group
        val ink = if (rings) Hue.onSun else Hue.dim
        Board(onClick = if (paused) ResumeGroup.of(group.id) else SwitchGroup.to(group.id, !group.isEnabled), ground = if (rings) Hue.sun else Hue.ground) {
            Column(
                GlanceModifier.fillMaxSize().padding(horizontal = 6.dp).semantics {
                    contentDescription = "${group.name}, ${if (paused) "paused. Resume" else if (rings) "on. Turn off" else "off. Turn on"}"
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Words(group.name, 12.sp, ink)
                Words(if (paused) "Paused" else if (!rings) "Off" else next?.let { state.parts(it).clockText } ?: "On", if (paused) 15.sp else 21.sp, ink, bold = true)
            }
        }
    }

    @Composable
    private fun Small(state: WidgetState, board: GroupWithAlarms, next: Long?, rings: Boolean, paused: Boolean, status: String) {
        val group = board.group
        Column(GlanceModifier.fillMaxSize().padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 6.dp)) {
            Words(group.name, 16.sp, bold = true)
            Words(status, 13.sp, Hue.dim)
            Spacer(GlanceModifier.defaultWeight())
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val time = next?.let(state::parts) ?: board.alarms.minByOrNull { it.totalMinutesOfDay }
                    ?.let { TimeFormatting.formatTimeParts(it.localTime, state.use24Hour) }
                Words(time?.clockText.orEmpty(), 26.sp, if (rings) Hue.ink else Hue.dim, bold = true, modifier = GlanceModifier.defaultWeight())
                WidgetSwitch(group.isEnabled, group.name, SwitchGroup.to(group.id, !group.isEnabled), paused)
            }
        }
    }

    @Composable
    private fun TimetableLine(line: Line, state: WidgetState, board: GroupWithAlarms, rings: Boolean, next: Long?, tones: Tones) {
        Row(GlanceModifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(GlanceModifier.width(HOUR), verticalAlignment = Alignment.CenterVertically) {
                if (line.first) {
                    val hour = line.alarms.first().hour
                    val color = if (rings) tones.group(board.group.color) else tones.dim
                    Words("${if (state.use24Hour) hour else (hour + 11) % 12 + 1}", 23.sp, color, bold = true)
                    if (!state.use24Hour) Words(if (hour < 12) " am" else " pm", 12.sp, color)
                }
            }
            for (alarm in line.alarms) Minute(alarm, state, rings, isNext = next != null && state.trigger(board, alarm) == next, tones)
        }
    }

    @Composable
    private fun Minute(alarm: AlarmItem, state: WidgetState, rings: Boolean, isNext: Boolean, tones: Tones) {
        val skipped = alarm.isSkippedAt(state.now)
        val lit = rings && alarm.isEnabled && !skipped
        val time = TimeFormatting.formatTime(alarm.localTime, state.use24Hour)
        Box(
            GlanceModifier.size(MINUTE, 44.dp).clickable(SwitchAlarm.to(alarm.id, skipped || !alarm.isEnabled)).semantics {
                contentDescription = "$time, ${if (isNext) "rings next" else if (lit) "on" else if (skipped) "skipped" else "off"}. " +
                    if (skipped || !alarm.isEnabled) "Turn on" else "Turn off"
            },
            contentAlignment = Alignment.Center,
        ) {
            val spot = GlanceModifier.size(MINUTE - 4.dp, 34.dp)
            Box(if (isNext && lit) spot.background(Hue.sun).cornerRadius(10.dp) else spot, contentAlignment = Alignment.Center) {
                Words("%02d".format(alarm.minute), 23.sp, if (isNext && lit) Hue.onSun else if (lit) tones.ink else tones.dim, bold = isNext, struck = skipped)
            }
        }
    }

    internal data class Line(val alarms: List<AlarmItem>, val first: Boolean)

    internal companion object {
        private val HOUR = 56.dp
        private val MINUTE = 44.dp

        /** One line per hour; a crowded hour continues on the next. */
        fun lines(alarms: List<AlarmItem>, room: Int): List<Line> =
            alarms.sortedBy { it.totalMinutesOfDay }.groupBy { it.hour }.values.flatMap { inHour ->
                inHour.chunked(room).mapIndexed { i, part -> Line(part, first = i == 0) }
            }
    }
}
