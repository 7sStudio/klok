package com.sevenstudio.klok.system

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService
import android.text.format.DateFormat
import com.sevenstudio.klok.CadenceApplication
import com.sevenstudio.klok.MainActivity
import com.sevenstudio.klok.model.AppSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Quick Settings Tile showing the next Klok alarm (or remaining count today)
 * and toggling the primary alarm group on tap.
 */
class KlokTileService : TileService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        if (!isUserUnlocked(this)) {
            applySnapshot(
                SystemSurfaceStateBuilder.buildTileSnapshot(
                    groups = emptyList(),
                    nowEpochMillis = 0L,
                    zoneId = java.time.ZoneId.systemDefault(),
                    use24Hour = false,
                    isUnlocked = false,
                ),
            )
            return
        }

        serviceScope.launch {
            try {
                val container = (application as? CadenceApplication)?.container ?: return@launch
                val groups = container.repository.getAllGroupsWithAlarms()
                val primary = SystemSurfaceStateBuilder.selectPrimaryGroup(groups)
                if (primary == null) {
                    withContext(Dispatchers.Main) {
                        launchMainActivityAndCollapse()
                    }
                    return@launch
                }

                container.repository.setGroupEnabled(
                    groupId = primary.group.id,
                    enabled = !primary.group.isEnabled,
                )
                refreshTileNow()
                container.widgetAndTileUpdater.notifyStateChanged()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                refreshTile()
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun refreshTile() {
        if (!isUserUnlocked(this)) {
            applySnapshot(
                SystemSurfaceStateBuilder.buildTileSnapshot(
                    groups = emptyList(),
                    nowEpochMillis = 0L,
                    zoneId = java.time.ZoneId.systemDefault(),
                    use24Hour = false,
                    isUnlocked = false,
                ),
            )
            return
        }

        serviceScope.launch {
            try {
                refreshTileNow()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                // Keep previous tile state if storage is temporarily unavailable.
            }
        }
    }

    private suspend fun refreshTileNow() {
        val container = (application as? CadenceApplication)?.container ?: return
        val groups = container.repository.getAllGroupsWithAlarms()
        val settings = runCatching { container.repository.observeAppSettings().first() }
            .getOrDefault(AppSettings())
        val use24Hour = settings.use24HourFormat ?: DateFormat.is24HourFormat(this)
        val snapshot = SystemSurfaceStateBuilder.buildTileSnapshot(
            groups = groups,
            nowEpochMillis = container.timeProvider.nowEpochMillis(),
            zoneId = container.timeProvider.zoneId(),
            use24Hour = use24Hour,
            isUnlocked = true,
        )
        withContext(Dispatchers.Main) {
            applySnapshot(snapshot)
        }
    }

    private fun applySnapshot(snapshot: TileSnapshot) {
        val tile = qsTile ?: return
        tile.label = snapshot.label
        tile.subtitle = snapshot.subtitle
        tile.state = snapshot.state
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun launchMainActivityAndCollapse() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                REQUEST_CODE_OPEN_APP,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private companion object {
        const val REQUEST_CODE_OPEN_APP = 7001
    }
}
