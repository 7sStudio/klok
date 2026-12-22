package com.sevenstudio.klok.system

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode

/**
 * Frameless wallpaper-adaptive Material 3 Single-Group Configurable Glance Widget.
 * Shares group binding, responsive sizes, and actions with [KlokGroupWidget] without card chrome.
 */
class KlokGroupTransparentWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(KlokGroupWidgetSizes.ALL)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideKlokGroupWidgetContent(context = context, id = id, transparent = true)
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        provideKlokGroupWidgetPreview(context = context, transparent = true)
    }
}
