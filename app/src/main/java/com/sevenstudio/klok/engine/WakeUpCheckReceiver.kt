package com.sevenstudio.klok.engine

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.sevenstudio.klok.model.AlarmTriggerPayload

/**
 * Handles Post-Dismiss Wake-Up Check triggers:
 * 1) [ACTION_WAKE_UP_CHECK_PROMPT]: posts "Still awake?" notification with 1-tap "I'm awake" action.
 * 2) [ACTION_WAKE_UP_CHECK_CONFIRM]: cancels pending safety re-ring trigger and notification.
 * 3) [ACTION_WAKE_UP_CHECK_RE_RING]: if unconfirmed after timeout, re-rings alarm at full volume.
 */
class WakeUpCheckReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in ALLOWED_ACTIONS) {
            Log.w(TAG, "Ignoring unexpected WakeUpCheckReceiver action: $action")
            return
        }

        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(AlarmManager::class.java)

        when (action) {
            ACTION_WAKE_UP_CHECK_PROMPT -> {
                val payload = AlarmTriggerPayload.fromIntent(intent) ?: return
                if (AlarmRingingService.isRingingActive) {
                    AlarmSchedulerImpl.cancelWakeUpCheck(appContext, alarmManager, payload.alarmId)
                    return
                }
                AlarmNotificationHelper.showWakeUpCheckNotification(appContext, payload)
            }

            ACTION_WAKE_UP_CHECK_CONFIRM -> {
                val alarmId = intent.getLongExtra(AlarmTriggerPayload.EXTRA_ALARM_ID, -1L)
                if (alarmId <= 0L) return
                AlarmSchedulerImpl.cancelWakeUpCheck(appContext, alarmManager, alarmId)
            }

            ACTION_WAKE_UP_CHECK_RE_RING -> {
                val payload = AlarmTriggerPayload.fromIntent(intent) ?: return
                AlarmNotificationHelper.cancelWakeUpCheckNotification(appContext, payload.alarmId)
                AlarmSchedulerImpl.clearWakeUpCheckTracking(payload.alarmId)
                if (AlarmRingingService.isRingingActive) {
                    return
                }

                val fullVolumePercent = maxOf(payload.progressiveMaxPercent, MIN_RE_RING_VOLUME_PERCENT)
                val reRingPayload = payload.copy(
                    triggerEpochMillis = System.currentTimeMillis(),
                    isSnooze = false,
                    isWakeUpCheckReRing = true,
                    earlyMinutes = 0,
                    progressiveVolumeEnabled = false,
                    crescendoSeconds = 0,
                    progressiveStartPercent = 100,
                    progressiveMaxPercent = fullVolumePercent,
                    minVolumePercent = fullVolumePercent,
                )

                AlarmWakeLock.acquireHandoff(appContext)
                try {
                    val serviceIntent = AlarmRingingService.createStartIntent(appContext, reRingPayload)
                    ContextCompat.startForegroundService(appContext, serviceIntent)
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to re-ring alarmId=${payload.alarmId} after missed wake-up check", t)
                    AlarmWakeLock.release()
                }
            }
        }
    }

    companion object {
        private const val TAG = "WakeUpCheckReceiver"
        private const val MIN_RE_RING_VOLUME_PERCENT = 90

        const val ACTION_WAKE_UP_CHECK_PROMPT = "com.sevenstudio.klok.action.WAKE_UP_CHECK_PROMPT"
        const val ACTION_WAKE_UP_CHECK_CONFIRM = "com.sevenstudio.klok.action.WAKE_UP_CHECK_CONFIRM"
        const val ACTION_WAKE_UP_CHECK_RE_RING = "com.sevenstudio.klok.action.WAKE_UP_CHECK_RE_RING"

        val ALLOWED_ACTIONS: Set<String> = setOf(
            ACTION_WAKE_UP_CHECK_PROMPT,
            ACTION_WAKE_UP_CHECK_CONFIRM,
            ACTION_WAKE_UP_CHECK_RE_RING,
        )
    }
}
