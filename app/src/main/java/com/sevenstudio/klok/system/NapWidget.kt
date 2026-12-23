package com.sevenstudio.klok.system

import android.os.SystemClock
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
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
import com.sevenstudio.klok.R
import com.sevenstudio.klok.ui.kit.KlokIcons

/** One tap to be woken in a while. No time to set, nothing to open. */
class NapWidget : KlokWidget() {
    override val usualSize = DpSize(360.dp, 90.dp)

    @Composable
    override fun Content(state: WidgetState, appWidgetId: Int) {
        if (state.isLocked) return LockedBoard()
        val low = LocalSize.current.height < 110.dp
        val nap = state.nap
        Board(onClick = openKlok()) {
            Column(GlanceModifier.fillMaxSize().padding(horizontal = 12.dp, vertical = if (low) 8.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (nap == null) Choices(low) else Running(state, nap, low)
            }
        }
    }

    @Composable
    private fun ColumnScope.Choices(low: Boolean) {
        val narrow = LocalSize.current.width < 200.dp
        if (!low) {
            Title("Wake me in")
            Spacer(GlanceModifier.height(8.dp))
        }
        Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
            if (low && !narrow) {
                Glyph(KlokIcons.Sleep, Hue.ink, 24.dp)
                Spacer(GlanceModifier.width(10.dp))
            }
            val choices = if (narrow) Naps.MINUTES.take(2) else Naps.MINUTES
            choices.forEachIndexed { i, minutes ->
                if (i > 0) Spacer(GlanceModifier.width(8.dp))
                Column(
                    GlanceModifier.defaultWeight().fillMaxHeight().background(Hue.raised).cornerRadius(18.dp).clickable(StartNap.of(minutes))
                        .semantics { contentDescription = "Wake me in $minutes minutes" },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Words("$minutes", 22.sp, bold = true)
                    Words("min", 12.sp, Hue.dim)
                }
            }
        }
    }

    @Composable
    private fun Running(state: WidgetState, nap: NextRing, low: Boolean) {
        val context = LocalContext.current
        // Counted down by the phone itself, to the second.
        val countdown = RemoteViews(context.packageName, R.layout.widget_countdown).apply {
            setChronometer(R.id.widget_countdown, SystemClock.elapsedRealtime() + nap.at - System.currentTimeMillis(), null, true)
            setChronometerCountDown(R.id.widget_countdown, true)
        }
        if (!low) Title("Rings at ${state.time(nap.at)}")
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (low) {
                Glyph(KlokIcons.Sleep, Hue.ink, 24.dp)
                Spacer(GlanceModifier.width(10.dp))
            }
            Box(GlanceModifier.defaultWeight()) { AndroidRemoteViews(countdown) }
            Pill("Cancel", "Cancel the nap", actionRunCallback<CancelNap>())
        }
    }

    @Composable
    private fun Title(text: String) = Row(verticalAlignment = Alignment.CenterVertically) {
        Glyph(KlokIcons.Sleep, Hue.ink, 20.dp)
        Spacer(GlanceModifier.width(8.dp))
        Words(text, 16.sp, bold = true)
    }
}
