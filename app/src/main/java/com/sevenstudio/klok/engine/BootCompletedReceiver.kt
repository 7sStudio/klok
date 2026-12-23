package com.sevenstudio.klok.engine

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.sevenstudio.klok.CadenceApplication
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.data.DirectBootOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Reschedules active alarms after reboot (including Direct Boot before first unlock),
 * clock/timezone changes, app updates, and exact-alarm permission changes.
 */
class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in ALLOWED_ACTIONS) {
            Log.w(TAG, "Ignoring disallowed action in BootCompletedReceiver: $action")
            return
        }

        val isBoot = action == Intent.ACTION_LOCKED_BOOT_COMPLETED || action == Intent.ACTION_BOOT_COMPLETED
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        scope.launch {
            try {
                val userUnlocked = DirectBootAlarmStore.isUserUnlocked(appContext)
                if (isBoot) recoverAlarmsMissedWhileOff(appContext)
                if (action == Intent.ACTION_LOCKED_BOOT_COMPLETED || !userUnlocked) {
                    val count = AlarmSchedulerImpl.rescheduleFromDirectBootStore(appContext)
                    Log.i(TAG, "Direct Boot rescheduled $count alarm(s) for action=$action")
                } else {
                    val app = appContext as? CadenceApplication
                    if (app != null) {
                        app.container.repository.applyDirectBootOutcomes()
                        app.container.scheduler.rescheduleAll()
                        runCatching { app.container.widgetAndTileUpdater.notifyStateChanged() }
                        Log.i(TAG, "Rescheduled all alarms from Room for action=$action")
                    } else {
                        AlarmSchedulerImpl.rescheduleFromDirectBootStore(appContext)
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Error rescheduling alarms for action=$action", t)
            } finally {
                pendingResult?.finish()
            }
        }
    }

    /**
     * Alarms that came due while the phone was off or restarting. A recent one rings now, because
     * the user is probably still asleep; older ones are reported and closed, so a one-time alarm
     * does not silently move to tomorrow.
     */
    private fun recoverAlarmsMissedWhileOff(context: Context) {
        if (AlarmRingingService.isRingingActive) return
        val store = DirectBootAlarmStore(context)
        val now = System.currentTimeMillis()
        val missed = store.getAllSnapshots().filter { it.triggerEpochMillis <= now }
        if (missed.isEmpty()) return

        val ringNow = missed.last().takeIf { now - it.triggerEpochMillis <= RING_LATE_WINDOW_MS }
        val settings = store.getRingingSettings()
        for (payload in missed) {
            if (payload.earlyMinutes > 0 && !payload.isSnooze) store.markRungEarly(payload.alarmId, payload.setForEpochMillis)
            if (payload == ringNow) continue
            AlarmNotificationHelper.showMissedNotification(context, payload, settings.use24HourFormat)
            store.removeSnapshot(payload.alarmId)
            store.recordOutcome(
                DirectBootOutcome(payload.alarmId, payload.groupId, DirectBootOutcome.Action.DISMISSED),
            )
        }
        if (ringNow != null) {
            Log.i(TAG, "Ringing alarmId=${ringNow.alarmId} late: it came due during the restart")
            // Removed first so BOOT_COMPLETED after unlock cannot ring it a second time.
            store.removeSnapshot(ringNow.alarmId)
            AlarmWakeLock.acquireHandoff(context)
            runCatching {
                ContextCompat.startForegroundService(context, AlarmRingingService.createStartIntent(context, ringNow))
            }.onFailure {
                Log.e(TAG, "Unable to ring late alarmId=${ringNow.alarmId}", it)
                AlarmWakeLock.release()
                AlarmNotificationHelper.showMissedNotification(context, ringNow, settings.use24HourFormat)
            }
        }
    }

    companion object {
        private const val TAG = "BootCompletedReceiver"
        internal const val RING_LATE_WINDOW_MS = 30 * 60_000L

        val ALLOWED_ACTIONS: Set<String> = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )
    }
}
