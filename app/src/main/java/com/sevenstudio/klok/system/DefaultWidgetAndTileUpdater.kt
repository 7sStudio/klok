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

internal data class WidgetRefreshTarget(
    val hasPlaced: () -> Boolean,
    val updateAll: suspend () -> Unit,
)

/**
 * Production [WidgetAndTileUpdater] refreshing the Quick Settings Tile ([KlokTileService])
 * and only the Glance widget receivers currently placed on the home screen:
 * [KlokWidgetReceiver], [KlokTransparentWidgetReceiver], [KlokGroupWidgetReceiver],
 * [KlokGroupTransparentWidgetReceiver], and [KlokAllGroupsWidgetReceiver].
 */
class DefaultWidgetAndTileUpdater internal constructor(
    private val isUnlocked: () -> Boolean,
    private val requestTileRefresh: () -> Unit,
    private val widgetTargets: List<WidgetRefreshTarget>,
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
        widgetTargets = buildProductionTargets(context.applicationContext ?: context),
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
                for (target in widgetTargets) {
                    if (runCatching { target.hasPlaced() }.getOrDefault(false)) {
                        try {
                            target.updateAll()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Throwable) {
                            // Direct Boot lock or launcher binder error; widgets refresh on next update.
                        }
                    }
                }
            }
        }
    }

    private companion object {
        fun buildProductionTargets(appContext: Context): List<WidgetRefreshTarget> = listOf(
            WidgetRefreshTarget(
                hasPlaced = { hasPlacedWidgets(appContext, KlokWidgetReceiver::class.java) },
                updateAll = { KlokGlanceWidget().updateAll(appContext) },
            ),
            WidgetRefreshTarget(
                hasPlaced = { hasPlacedWidgets(appContext, KlokTransparentWidgetReceiver::class.java) },
                updateAll = { KlokTransparentWidget().updateAll(appContext) },
            ),
            WidgetRefreshTarget(
                hasPlaced = { hasPlacedWidgets(appContext, KlokGroupWidgetReceiver::class.java) },
                updateAll = { KlokGroupWidget().updateAll(appContext) },
            ),
            WidgetRefreshTarget(
                hasPlaced = { hasPlacedWidgets(appContext, KlokGroupTransparentWidgetReceiver::class.java) },
                updateAll = { KlokGroupTransparentWidget().updateAll(appContext) },
            ),
            WidgetRefreshTarget(
                hasPlaced = { hasPlacedWidgets(appContext, KlokAllGroupsWidgetReceiver::class.java) },
                updateAll = { KlokAllGroupsWidget().updateAll(appContext) },
            ),
        )

        fun hasPlacedWidgets(context: Context, receiver: Class<*>): Boolean = try {
            val manager = AppWidgetManager.getInstance(context)
            manager?.getAppWidgetIds(ComponentName(context, receiver))?.isNotEmpty() == true
        } catch (_: Throwable) {
            false
        }
    }
}
