package com.sevenstudio.klok.system

import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/**
 * Material 3 Transparent Glance AppWidget receiver for the frameless Klok widget.
 */
class KlokTransparentWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = KlokTransparentWidget()
}
