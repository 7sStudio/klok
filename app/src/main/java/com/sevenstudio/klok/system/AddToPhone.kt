package com.sevenstudio.klok.system

import android.app.PendingIntent
import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Bundle
import android.service.quicksettings.TileService
import androidx.core.os.bundleOf
import androidx.glance.appwidget.compose
import com.sevenstudio.klok.R
import kotlin.reflect.KClass

/** Asks the phone to put something of Klok's where the user wants it. The phone confirms with them. */
object AddToPhone {

    fun widget(context: Context, receiver: KClass<out KlokWidgetReceiverBase>) = pin(context, receiver, extras = null, groupId = 0L)

    /** A group widget that already knows its group, and shows it while the phone asks. */
    suspend fun groupWidget(context: Context, groupId: Long) {
        val widget = GroupWidget(groupId = groupId)
        val preview = runCatching { widget.compose(context, size = widget.usualSize) }.getOrNull()
        pin(context, KlokGroupWidgetReceiver::class, preview?.let { bundleOf(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW to it) }, groupId)
    }

    private fun pin(context: Context, receiver: KClass<out KlokWidgetReceiverBase>, extras: Bundle?, groupId: Long) {
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return
        val pinned = PendingIntent.getBroadcast(
            context,
            groupId.toInt(),
            Intent(context, WidgetRefreshReceiver::class.java)
                .setAction(WidgetRefreshReceiver.ACTION_PINNED)
                .putExtra(WidgetRefreshReceiver.EXTRA_GROUP, groupId),
            // The launcher adds the number of the new widget.
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        manager.requestPinAppWidget(ComponentName(context, receiver.java), extras, pinned)
    }

    fun tile(context: Context, tile: KClass<out TileService>, label: String, icon: Int = R.drawable.ic_klok_alarm) {
        context.getSystemService(StatusBarManager::class.java)?.requestAddTileService(
            ComponentName(context, tile.java), label, Icon.createWithResource(context, icon), context.mainExecutor,
        ) {}
    }
}
