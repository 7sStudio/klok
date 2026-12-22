package com.sevenstudio.klok.system

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode

/**
 * Frameless wallpaper-adaptive Material 3 Glance Home Screen Widget for Klok.
 * Shares state, responsive layouts, and actions with [KlokGlanceWidget] without card chrome.
 */
class KlokTransparentWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(KlokWidgetSizes.ALL)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideKlokWidgetContent(context = context, transparent = true)
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        provideKlokWidgetPreview(context = context, transparent = true)
    }
}
