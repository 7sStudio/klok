package com.sevenstudio.klok.engine

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.sevenstudio.klok.CadenceApplication
import com.sevenstudio.klok.data.DirectBootAlarmStore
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

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        scope.launch {
            try {
                val userUnlocked = DirectBootAlarmStore.isUserUnlocked(appContext)
                if (action == Intent.ACTION_LOCKED_BOOT_COMPLETED || !userUnlocked) {
                    val count = AlarmSchedulerImpl.rescheduleFromDirectBootStore(appContext)
                    Log.i(TAG, "Direct Boot rescheduled $count alarm(s) for action=$action")
                } else {
                    val app = appContext as? CadenceApplication
                    if (app != null) {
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

    companion object {
        private const val TAG = "BootCompletedReceiver"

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
