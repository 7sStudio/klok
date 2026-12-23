package com.sevenstudio.klok.system

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService
import android.util.Log
import com.sevenstudio.klok.contract.WidgetAndTileUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Redraws the Quick Settings tile and every placed widget when something about the alarms changed. */
class DefaultWidgetAndTileUpdater internal constructor(
    private val isUnlocked: () -> Boolean,
    private val requestTileRefresh: () -> Unit,
    private val refreshWidgets: suspend () -> Unit,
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
        refreshWidgets = { WidgetRefresh.all(context.applicationContext ?: context) },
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
                refreshWidgets()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                Log.e("KlokWidgets", "Widgets could not be refreshed", t)
            }
        }
    }
}
