package com.sevenstudio.klok.system

import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/**
 * Material 3 Glance AppWidget receiver for the Klok home screen widget.
 */
class KlokWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = KlokGlanceWidget()
}
