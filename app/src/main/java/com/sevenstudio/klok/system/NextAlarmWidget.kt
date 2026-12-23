package com.sevenstudio.klok.system

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.unit.ColorProvider
import com.sevenstudio.klok.MainActivity
import com.sevenstudio.klok.ui.kit.KlokIcons
import com.sevenstudio.klok.ui.scene.SilhouetteInk
import com.sevenstudio.klok.ui.scene.SnowInk

/** The morning you will wake up to, on the home screen: from one cell to the whole page. */
class NextAlarmWidget(override val usualSize: DpSize = DpSize(360.dp, 190.dp)) : KlokWidget() {
    @Composable
    override fun Content(state: WidgetState, appWidgetId: Int) {
        if (state.isLocked) return LockedBoard()
        val size = LocalSize.current
        val next = state.next
        val at = next?.at ?: state.evening
        val morning = state.morning(at)
        val full = size.isPage && next != null
        val window = if (full) size.landscape else size
        val order = PictureOrder(morning, next?.let { state.parts(it.at) }?.let { if (size.isCell) it.copy(meridiem = null) else it }, window, goesOn = full)
        val pictures = pictures ?: WidgetPictures(LocalContext.current)
        val sky = Hue.always(if (morning.darkLetters) SilhouetteInk else SnowInk)
        val land = Hue.always(Color.White)
        val heading = if (next == null) (if (state.groups.any { it.alarms.isNotEmpty() }) "All alarms off" else "No alarms") else "Rings ${state.day(next.at)}"
        val spoken = if (next == null) heading else "$heading at ${state.time(next.at)}" + if (next.name.isBlank()) "" else ", ${next.name}"

        if (full) return Full(state, next!!, order, pictures, heading, spoken, sky)
        Board {
            Landscape(order, pictures)
            when {
                next == null -> Box(GlanceModifier.fillMaxSize().padding(if (size.isCell) 10.dp else 16.dp), contentAlignment = Alignment.TopStart) {
                    Words(heading, if (size.isCell) 13.sp else 18.sp, sky, bold = true, lines = 3)
                    if (!size.isRow && size.width >= 150.dp) {
                        Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
                            Pill("New alarm", "New alarm", openKlok(MainActivity.SHORTCUT_QUICK_ALARM), Hue.sun, Hue.onSun, KlokIcons.NewAlarm)
                        }
                    }
                }
                order.isTiny -> Box(
                    GlanceModifier.fillMaxSize().padding(horizontal = if (size.isCell) 9.dp else 14.dp, vertical = 9.dp).semantics { contentDescription = spoken },
                    contentAlignment = Alignment.TopStart,
                ) { Words(if (size.isCell) listOfNotNull(state.shortDay(next.at), state.parts(next.at).meridiem).joinToString(" ") else heading, if (size.isCell) 12.sp else 13.sp, sky, bold = true) }
                order.isStrip -> Row(GlanceModifier.fillMaxSize().padding(end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(GlanceModifier.width(size.width * 0.53f).fillMaxHeight().semantics { contentDescription = spoken })
                    Column(GlanceModifier.defaultWeight()) {
                        Words(heading, 15.sp, sky, bold = true)
                        if (next.name.isNotBlank()) Words(next.name, 13.sp, sky)
                    }
                }
                else -> Box(GlanceModifier.fillMaxSize().padding(start = 16.dp, end = 12.dp, top = 13.dp, bottom = 8.dp)) {
                    Words(heading, if (size.width < 200.dp) 16.sp else 18.sp, sky, bold = true, modifier = GlanceModifier.semantics { contentDescription = spoken })
                    Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.Bottom) {
                        Below(state, next, morning.weather, land, narrow = size.width < 240.dp)
                    }
                }
            }
        }
    }

    @Composable
    private fun Below(state: WidgetState, next: NextRing, weather: String?, ink: ColorProvider, narrow: Boolean) {
        val undo = state.undoable
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(GlanceModifier.defaultWeight()) {
                if (undo != null) {
                    Words(undo.name.ifBlank { "Alarm" }, 15.sp, ink, bold = true)
                    Words("Skipped ${state.day(undo.triggerEpochMillis)}", 13.sp, ink)
                } else {
                    if (next.name.isNotBlank()) Words(next.name, 15.sp, ink, bold = true)
                    if (weather != null) Words(weather, 13.sp, ink)
                }
            }
            when {
                undo != null -> Pill("Undo", "Undo: ring ${state.day(undo.triggerEpochMillis)} after all", actionRunCallback<UndoSkip>(), Glass, ink)
                narrow -> Pill("Skip", "Skip ${next.name} ${state.day(next.at)}", SkipNext.of(next), Glass, ink)
                else -> Pill("Skip ${state.day(next.at)}", "Skip ${next.name} ${state.day(next.at)}", SkipNext.of(next), Glass, ink, KlokIcons.Skip)
            }
        }
    }

    /** Like the app's first page: the landscape, what to know about that morning, and all alarms. */
    @Composable
    private fun Full(state: WidgetState, next: NextRing, order: PictureOrder, pictures: WidgetPictures, heading: String, spoken: String, sky: ColorProvider) {
        val floor = order.morning.floor
        val tones = Tones.land(floor)
        Board(ground = Hue.always(floor)) {
            Column(GlanceModifier.fillMaxSize()) {
                Box(GlanceModifier.fillMaxWidth().height(order.size.height)) {
                    Landscape(order, pictures)
                    Box(GlanceModifier.fillMaxSize().padding(start = 16.dp, end = 12.dp, top = 13.dp)) {
                        Words(heading, 20.sp, sky, bold = true, modifier = GlanceModifier.semantics { contentDescription = spoken })
                        Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.Bottom) {
                            Below(state, next, weather = null, ink = tones.ink, narrow = order.size.width < 240.dp)
                        }
                    }
                }
                Facts(state.facts(next.at), tones)
                AlarmList(state, tones, GlanceModifier.fillMaxWidth().defaultWeight().padding(start = 16.dp, end = 10.dp))
            }
        }
    }
}
