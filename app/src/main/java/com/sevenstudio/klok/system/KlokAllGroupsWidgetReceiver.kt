package com.sevenstudio.klok.system

import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/**
 * Material 3 All Alarm Groups Dashboard Glance AppWidget receiver.
 */
class KlokAllGroupsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = KlokAllGroupsWidget()
}
