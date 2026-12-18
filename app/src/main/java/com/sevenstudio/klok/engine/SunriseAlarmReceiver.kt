package com.sevenstudio.klok.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.sevenstudio.klok.AlarmRingingActivity
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.model.AlarmTriggerPayload

/**
 * Receives exact gentle sunrise pre-brightening triggers scheduled [AlarmTriggerPayload.sunriseMinutes]
 * before an alarm fires. Acquires a short handoff WakeLock, posts a full-screen sunrise wake intent
 * for lockscreen devices, and launches [AlarmRingingActivity] in sunrise ramp mode.
 */
class SunriseAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_SUNRISE_TRIGGER) {
            Log.w(TAG, "Ignoring unexpected sunrise broadcast action: ${intent?.action}")
            return
        }

        val payload = AlarmTriggerPayload.fromIntent(intent)
        if (payload == null) {
            Log.w(TAG, "Ignoring sunrise trigger without valid AlarmTriggerPayload")
            return
        }

        if (AlarmRingingService.isRingingActive) {
            Log.i(TAG, "Skipping sunrise trigger for alarmId=${payload.alarmId} while an alarm is actively ringing")
            return
        }

        val durationSeconds = payload.sunriseMinutes.coerceAtLeast(1) * 60
        val appContext = context.applicationContext
        val settings = DirectBootAlarmStore(appContext).getRingingSettings()

        AlarmWakeLock.acquireHandoff(appContext)
        AlarmNotificationHelper.showSunriseNotification(
            context = appContext,
            payload = payload,
            durationSeconds = durationSeconds,
            use24HourFormat = settings.use24HourFormat,
        )

        val activityIntent = createSunriseActivityIntent(
            context = appContext,
            payload = payload,
            durationSeconds = durationSeconds,
        )
        runCatching { appContext.startActivity(activityIntent) }
            .onFailure { Log.d(TAG, "Direct sunrise launch deferred to full-screen intent", it) }
    }

    companion object {
        private const val TAG = "SunriseAlarmReceiver"
        const val ACTION_SUNRISE_TRIGGER = "com.sevenstudio.klok.action.SUNRISE_TRIGGER"

        fun createSunriseActivityIntent(
            context: Context,
            payload: AlarmTriggerPayload,
            durationSeconds: Int = payload.sunriseMinutes.coerceAtLeast(1) * 60,
        ): Intent = Intent(context, AlarmRingingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_NO_USER_ACTION
            payload.writeToIntent(this)
            putExtra(AlarmRingingActivity.EXTRA_SUNRISE_MODE, true)
            putExtra(AlarmRingingActivity.EXTRA_SUNRISE_DURATION_SECONDS, durationSeconds.coerceAtLeast(60))
        }
    }
}
