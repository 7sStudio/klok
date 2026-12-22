package com.sevenstudio.klok.system

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService
import androidx.glance.appwidget.updateAll
import com.sevenstudio.klok.contract.WidgetAndTileUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Production [WidgetAndTileUpdater] refreshing the Quick Settings Tile ([KlokTileService])
 * and only the Glance widget receivers currently placed on the home screen
 * ([KlokWidgetReceiver] and [KlokTransparentWidgetReceiver]).
 */
class DefaultWidgetAndTileUpdater internal constructor(
    private val isUnlocked: () -> Boolean,
    private val requestTileRefresh: () -> Unit,
    private val hasPlacedStandardWidgets: () -> Boolean,
    private val updateStandardWidgets: suspend () -> Unit,
    private val hasPlacedTransparentWidgets: () -> Boolean,
    private val updateTransparentWidgets: suspend () -> Unit,
    dispatcher: CoroutineDispatcher,
) : WidgetAndTileUpdater {

    constructor(context: Context) : this(
        isUnlocked = { isUserUnlocked(context.applicationContext ?: context) },
        requestTileRefresh = {
            val appContext = context.applicationContext ?: context
            TileService.requestListeningState(
                appContext,
                ComponentName(appContext, KlokTileService::class.java),
            )
        },
        hasPlacedStandardWidgets = {
            val appContext = context.applicationContext ?: context
            hasPlacedWidgets(appContext, KlokWidgetReceiver::class.java)
        },
        updateStandardWidgets = {
            val appContext = context.applicationContext ?: context
            KlokGlanceWidget().updateAll(appContext)
        },
        hasPlacedTransparentWidgets = {
            val appContext = context.applicationContext ?: context
            hasPlacedWidgets(appContext, KlokTransparentWidgetReceiver::class.java)
        },
        updateTransparentWidgets = {
            val appContext = context.applicationContext ?: context
            KlokTransparentWidget().updateAll(appContext)
        },
        dispatcher = Dispatchers.Default,
    )

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val refreshMutex = Mutex()

    override fun notifyStateChanged() {
        if (!runCatching { isUnlocked() }.getOrDefault(false)) {
            return
        }
        runCatching { requestTileRefresh() }
        scope.launch {
            refreshMutex.withLock {
                if (runCatching { hasPlacedStandardWidgets() }.getOrDefault(false)) {
                    try {
                        updateStandardWidgets()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Throwable) {
                        // Direct Boot lock or launcher binder error; widgets refresh on next update.
                    }
                }
                if (runCatching { hasPlacedTransparentWidgets() }.getOrDefault(false)) {
                    try {
                        updateTransparentWidgets()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Throwable) {
                        // Direct Boot lock or launcher binder error; widgets refresh on next update.
                    }
                }
            }
        }
    }

    private companion object {
        fun hasPlacedWidgets(context: Context, receiver: Class<*>): Boolean = try {
            val manager = AppWidgetManager.getInstance(context)
            manager?.getAppWidgetIds(ComponentName(context, receiver))?.isNotEmpty() == true
        } catch (_: Throwable) {
            false
        }
    }
}
