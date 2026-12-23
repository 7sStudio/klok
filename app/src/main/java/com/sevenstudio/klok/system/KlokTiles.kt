package com.sevenstudio.klok.system

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import androidx.core.content.edit
import com.sevenstudio.klok.AppContainer
import com.sevenstudio.klok.CadenceApplication
import com.sevenstudio.klok.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A tile in Quick Settings: says how things stand, and one press changes that. */
abstract class KlokTile : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    internal abstract fun describe(state: WidgetState): TileSnapshot

    /** False if there is nothing to change, and Klok should open instead. */
    internal abstract suspend fun press(app: AppContainer, state: WidgetState): Boolean

    final override fun onStartListening() = refresh()

    final override fun onClick() {
        // Not in this service's own scope: the system may let go of it the moment the finger lifts.
        Presses.launch {
            pressing.withLock {
                val state = loadWidgetState(applicationContext)
                if (state.isLocked) return@withLock
                val changed = runCatching { press((application as CadenceApplication).container, state) }
                    .onFailure { Log.e(TAG, "Press failed", it) }
                    .getOrDefault(true)
                Log.i(TAG, "${this@KlokTile.javaClass.simpleName} pressed")
                if (!changed) withContext(Dispatchers.Main) { open() }
            }
            runCatching { show(loadWidgetState(applicationContext)) }
        }
    }

    final override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun refresh() {
        scope.launch { runCatching { show(loadWidgetState(this@KlokTile)) } }
    }

    private suspend fun show(state: WidgetState): Unit = withContext(Dispatchers.Main) {
        val snapshot = describe(state)
        val tile = qsTile ?: return@withContext
        tile.label = snapshot.label
        tile.subtitle = snapshot.subtitle
        tile.state = snapshot.state
        tile.updateTile()
    }

    private fun open() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
    }

    companion object {
        private const val TAG = "KlokTiles"
        private val Presses = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val pressing = Mutex()

        fun refreshAll(context: Context) {
            for (tile in listOf(KlokTileService::class, SkipTileService::class, NapTileService::class)) {
                requestListeningState(context, ComponentName(context, tile.java))
            }
        }
    }
}

/** Switches one group. A long press chooses which. */
class KlokTileService : KlokTile() {
    override fun describe(state: WidgetState) =
        SystemSurfaceStateBuilder.buildTileSnapshot(state.groups, state.now, state.zone, state.use24Hour, !state.isLocked, chosenGroup(this))

    override suspend fun press(app: AppContainer, state: WidgetState): Boolean {
        val group = SystemSurfaceStateBuilder.selectPrimaryGroup(state.groups, chosenGroup(applicationContext))?.group ?: return false
        app.repository.setGroupEnabled(group.id, !group.isEnabled)
        return true
    }

    companion object {
        private fun prefs(context: Context) = context.getSharedPreferences("klok_group_tile", Context.MODE_PRIVATE)
        fun chosenGroup(context: Context): Long? =
            if (isUserUnlocked(context)) prefs(context).getLong("group", 0L).takeIf { it > 0L } else null
        fun choose(context: Context, groupId: Long) = prefs(context).edit { putLong("group", groupId) }
    }
}

/** Skips whatever rings next; pressed again, takes it back. */
class SkipTileService : KlokTile() {
    override fun describe(state: WidgetState): TileSnapshot {
        val next = state.next
        val undo = state.undoable
        return when {
            state.isLocked -> TileSnapshot(Tile.STATE_UNAVAILABLE, "Skip next", "Locked")
            undo != null -> TileSnapshot(Tile.STATE_ACTIVE, "Skipped", undo.name.ifBlank { "Alarm" } + ", " + state.day(undo.triggerEpochMillis))
            next == null -> TileSnapshot(Tile.STATE_UNAVAILABLE, "Skip next", "No alarm")
            else -> TileSnapshot(Tile.STATE_INACTIVE, "Skip next", state.dayAndTime(next.at, narrow = true))
        }
    }

    override suspend fun press(app: AppContainer, state: WidgetState): Boolean {
        if (state.undoable != null) {
            Skips.undo(applicationContext, app.repository)
            return true
        }
        val next = state.next ?: return false
        Skips.skip(applicationContext, app, next.alarm.id, next.at)
        return true
    }
}

class NapTileService : KlokTile() {
    override fun describe(state: WidgetState): TileSnapshot {
        val nap = state.nap
        return when {
            state.isLocked -> TileSnapshot(Tile.STATE_UNAVAILABLE, "Nap", "Locked")
            nap != null -> TileSnapshot(Tile.STATE_ACTIVE, "Nap", "Rings ${state.time(nap.at)}")
            else -> TileSnapshot(Tile.STATE_INACTIVE, "Nap", "${Naps.MINUTES.first()} min")
        }
    }

    override suspend fun press(app: AppContainer, state: WidgetState): Boolean {
        if (state.nap != null) {
            Naps.cancel(applicationContext, app.repository)
        } else {
            Naps.start(applicationContext, app.repository, Naps.MINUTES.first(), app.timeProvider.nowZonedDateTime())
        }
        return true
    }
}

class NewAlarmTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        val intent = Intent(this, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_SHORTCUT_ACTION, MainActivity.SHORTCUT_QUICK_ALARM)
        startActivityAndCollapse(PendingIntent.getActivity(this, 1, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
    }
}
