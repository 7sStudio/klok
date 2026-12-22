package com.sevenstudio.klok.system

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * Persists per-widget alarm group bindings (`appWidgetId -> groupId`) in Device-Protected Storage
 * so configurable single-group widgets remain crash-free during Direct Boot.
 */
object WidgetGroupPrefs {

    private const val PREFS_NAME = "klok_widget_group_prefs"
    private const val KEY_PREFIX = "widget_group_"

    private fun prefs(context: Context): SharedPreferences {
        val appContext = context.applicationContext ?: context
        val storageContext = runCatching {
            appContext.createDeviceProtectedStorageContext()
        }.getOrDefault(appContext)
        return storageContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun getGroupId(context: Context, appWidgetId: Int): Long? {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return null
        val key = "$KEY_PREFIX$appWidgetId"
        val sharedPrefs = prefs(context)
        if (!sharedPrefs.contains(key)) return null
        val value = sharedPrefs.getLong(key, -1L)
        return if (value > 0L) value else null
    }

    fun setGroupId(context: Context, appWidgetId: Int, groupId: Long) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID || groupId <= 0L) return
        prefs(context).edit { putLong("$KEY_PREFIX$appWidgetId", groupId) }
    }

    fun removeWidget(context: Context, appWidgetId: Int) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        prefs(context).edit { remove("$KEY_PREFIX$appWidgetId") }
    }

    fun removeWidgets(context: Context, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        prefs(context).edit {
            for (appWidgetId in appWidgetIds) {
                if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    remove("$KEY_PREFIX$appWidgetId")
                }
            }
        }
    }

    fun getAllMappings(context: Context): Map<Int, Long> {
        val result = LinkedHashMap<Int, Long>()
        for ((key, value) in prefs(context).all) {
            if (!key.startsWith(KEY_PREFIX)) continue
            val widgetId = key.removePrefix(KEY_PREFIX).toIntOrNull() ?: continue
            val groupId = (value as? Long) ?: continue
            if (groupId > 0L) {
                result[widgetId] = groupId
            }
        }
        return result
    }

    fun clearAll(context: Context) {
        prefs(context).edit { clear() }
    }
}
