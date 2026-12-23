package com.sevenstudio.klok.system

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import com.sevenstudio.klok.MainActivity
import com.sevenstudio.klok.ui.kit.KlokIcons
import com.sevenstudio.klok.ui.scene.SilhouetteInk
import com.sevenstudio.klok.ui.scene.SnowInk
import java.time.Instant

/** The morning you will wake up to, on the home screen. */
class NextAlarmWidget : KlokWidget() {
    @Composable
    override fun Content(state: WidgetState, appWidgetId: Int) {
        if (state.isLocked) return LockedBoard()
        val size = LocalSize.current
        val next = state.next
        // Without an alarm: a quiet evening, the same one all day long.
        val at = next?.at ?: Instant.ofEpochMilli(state.now).atZone(state.zone).toLocalDate().atTime(21, 0).atZone(state.zone).toInstant().toEpochMilli()
        val morning = state.morning(at)
        val order = PictureOrder(morning, next?.let { state.parts(it.at) }, size)
        val pictures = pictures ?: WidgetPictures(LocalContext.current)
        val sky = Hue.always(if (morning.darkLetters) SilhouetteInk else SnowInk)
        val land = Hue.always(Color.White)
        val heading = if (next == null) (if (state.groups.any { it.alarms.isNotEmpty() }) "All alarms off" else "No alarms") else "Rings ${state.day(next.at)}"
        val spoken = if (next == null) heading else "$heading at ${state.time(next.at)}" + if (next.name.isBlank()) "" else ", ${next.name}"

        Board {
            Image(
                provider = ImageProvider(pictures.now(order)),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = GlanceModifier.fillMaxSize(),
            )
            when {
                next == null -> Box(GlanceModifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.TopStart) {
                    Words(heading, 18.sp, sky, bold = true)
                    if (size.height >= 100.dp) {
                        Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
                            Pill("New alarm", "New alarm", openKlok(MainActivity.SHORTCUT_QUICK_ALARM), Hue.sun, Hue.onSun, KlokIcons.NewAlarm)
                        }
                    }
                }
                order.isTiny -> Box(
                    GlanceModifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 9.dp).semantics { contentDescription = spoken },
                    contentAlignment = Alignment.TopStart,
                ) { Words(heading, 13.sp, sky, bold = true) }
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
    private fun Below(state: WidgetState, next: NextRing, weather: String?, ink: androidx.glance.unit.ColorProvider, narrow: Boolean) {
        val undo = state.undoable
        val glass = Hue.always(Color.White.copy(alpha = 0.20f))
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
                undo != null -> Pill("Undo", "Undo: ring ${state.day(undo.triggerEpochMillis)} after all", actionRunCallback<UndoSkip>(), glass, ink)
                narrow -> Pill("Skip", "Skip ${next.name} ${state.day(next.at)}", SkipNext.of(next), glass, ink)
                else -> Pill("Skip ${state.day(next.at)}", "Skip ${next.name} ${state.day(next.at)}", SkipNext.of(next), glass, ink, KlokIcons.Skip)
            }
        }
    }
}
