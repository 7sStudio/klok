package com.sevenstudio.klok.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.sevenstudio.klok.model.AlarmTriggerPayload

/**
 * Receives exact alarm triggers from [android.app.AlarmManager.setAlarmClock], acquires a
 * handoff partial WakeLock, validates the trigger payload, and hands off immediately to
 * [AlarmRingingService] via [ContextCompat.startForegroundService].
 */
class AlarmTriggerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_ALARM_TRIGGER) {
            Log.w(TAG, "Ignoring unexpected broadcast action: ${intent?.action}")
            return
        }

        val payload = AlarmTriggerPayload.fromIntent(intent)
        if (payload == null) {
            Log.w(TAG, "Ignoring alarm trigger without valid AlarmTriggerPayload")
            return
        }

        AlarmWakeLock.acquireHandoff(context)
        try {
            val serviceIntent = AlarmRingingService.createStartIntent(context, payload)
            ContextCompat.startForegroundService(context, serviceIntent)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to start AlarmRingingService for alarmId=${payload.alarmId}", t)
            AlarmWakeLock.release()
        }
    }

    companion object {
        private const val TAG = "AlarmTriggerReceiver"
        const val ACTION_ALARM_TRIGGER = "com.sevenstudio.klok.action.ALARM_TRIGGER"
    }
}
