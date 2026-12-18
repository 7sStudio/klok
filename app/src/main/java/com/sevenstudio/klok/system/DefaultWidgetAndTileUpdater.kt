package com.sevenstudio.klok.system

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

/**
 * Production [WidgetAndTileUpdater] refreshing both the Quick Settings Tile
 * ([KlokTileService]) and all active Material 3 Glance widgets ([KlokGlanceWidget]).
 */
class DefaultWidgetAndTileUpdater internal constructor(
    private val isUnlocked: () -> Boolean,
    private val requestTileRefresh: () -> Unit,
    private val updateWidgets: suspend () -> Unit,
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
        updateWidgets = {
            val appContext = context.applicationContext ?: context
            KlokGlanceWidget().updateAll(appContext)
        },
        dispatcher = Dispatchers.Default,
    )

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    override fun notifyStateChanged() {
        if (!runCatching { isUnlocked() }.getOrDefault(false)) {
            return
        }
        runCatching { requestTileRefresh() }
        scope.launch {
            try {
                updateWidgets()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                // Direct Boot lock or launcher binder error; widgets refresh on next update.
            }
        }
    }
}
