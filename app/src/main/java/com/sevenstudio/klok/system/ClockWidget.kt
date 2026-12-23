package com.sevenstudio.klok.system

import android.appwidget.AppWidgetManager
import android.view.View
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import com.sevenstudio.klok.R
import com.sevenstudio.klok.ui.scene.SilhouetteInk
import com.sevenstudio.klok.ui.theme.NightColors

/** The time, written straight on the wallpaper, and when the next alarm rings. */
class ClockWidget : KlokWidget() {
    @Composable
    override fun Content(state: WidgetState, appWidgetId: Int) {
        val context = LocalContext.current
        // The widget picker has no wallpaper to write on.
        val isPreview = appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID
        val dark = !isPreview && readWallpaperDarkTextHint(context) == true
        val ink = (if (dark) SilhouetteInk else Color.White).toArgb()
        val next = state.next
        val alarm = when {
            state.isLocked -> null
            next == null -> "No alarm"
            else -> "${state.day(next.at).replaceFirstChar { it.uppercase() }} ${state.time(next.at)}"
        }
        val size = LocalSize.current
        val low = size.height < 100.dp
        val narrow = size.width < 260.dp
        val layout = if (low) R.layout.widget_clock_low else if (narrow) R.layout.widget_clock_narrow else R.layout.widget_clock
        val views = RemoteViews(context.packageName, layout).apply {
            if (low && !narrow) setViewVisibility(R.id.widget_clock_date, View.VISIBLE)
            // The app may be set to another clock than the phone.
            val pattern = if (state.use24Hour) "HH:mm" else "h:mm"
            if (!state.isLocked) {
                setCharSequence(R.id.widget_clock_time, "setFormat12Hour", pattern)
                setCharSequence(R.id.widget_clock_time, "setFormat24Hour", pattern)
            }
            for (id in listOf(R.id.widget_clock_time, R.id.widget_clock_date, R.id.widget_clock_alarm)) setTextColor(id, ink)
            setInt(R.id.widget_clock_icon, "setColorFilter", ink)
            setTextViewText(R.id.widget_clock_alarm, alarm.orEmpty())
        }
        val ground = if (isPreview) {
            GlanceModifier.background(Hue.always(NightColors.ground)).cornerRadius(android.R.dimen.system_app_widget_background_radius)
        } else {
            GlanceModifier
        }
        Box(
            ground.fillMaxSize().clickable(openKlok()).semantics {
                contentDescription = if (next == null || alarm == null) "Klok" else "Next alarm $alarm"
            },
        ) { AndroidRemoteViews(views, GlanceModifier.fillMaxSize()) }
    }
}
