package com.sevenstudio.klok.system

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/**
 * Material 3 Single Alarm Group Glance AppWidget receiver (Transparent).
 * Cleans up per-widget group bindings from [WidgetGroupPrefs] when removed.
 */
class KlokGroupTransparentWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = KlokGroupTransparentWidget()

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        WidgetGroupPrefs.removeWidgets(context, appWidgetIds)
        super.onDeleted(context, appWidgetIds)
    }
}
