package com.sevenstudio.klok.engine

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.sevenstudio.klok.CadenceApplication
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.EarlyMornings
import com.sevenstudio.klok.model.FaceDownMode
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What Klok does around the night besides ringing, and when. */
internal object Evening {
    private const val TAG = "Evening"

    /** Evening things may still begin until this hour. */
    private const val NIGHT_ENDS_STARTING = 4
    private const val MORNING_HOUR = 9
    private const val HOUR_MS = 3_600_000L

    /** Long enough before the earliest possible ring, short enough for a good forecast. */
    private const val FORECAST_BEFORE_MS = 75 * 60_000L

    /** Cheap to call whenever the alarms or settings changed; it only sets a few system alarms. */
    fun sync(context: Context, store: DirectBootAlarmStore, now: Long, zone: ZoneId) {
        val settings = store.getRingingSettings()
        val hasEvening = settings.goodnightCheckEnabled || settings.faceDownMode != FaceDownMode.OFF
        set(context, EveningReceiver.ACTION_EVENING, if (hasEvening) nextEvening(now, zone, settings.eveningHour) else null)
        val looksAhead = settings.weatherEarlyMinutes > 0 && settings.weatherBackdropEnabled
        set(context, EveningReceiver.ACTION_FORECAST, if (looksAhead) nextForecastLook(store.getAllSnapshots(), now, zone) else null)
        FaceDownWatchService.sync(context, settings.faceDownMode, isNight(now, zone, settings.eveningHour))
        if (FaceDownWatchService.isRunning) set(context, EveningReceiver.ACTION_MORNING, morningAfter(store.getAllSnapshots(), now, zone))
    }

    fun nextEvening(now: Long, zone: ZoneId, hour: Int): Long {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val at = today.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        return if (at > now) at else today.plusDays(1).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    }

    fun isNight(now: Long, zone: ZoneId, eveningHour: Int): Boolean =
        Instant.ofEpochMilli(now).atZone(zone).hour.let { it >= eveningHour || it < NIGHT_ENDS_STARTING }

    /** Before the first alarm of each morning, so the whole morning is decided at once. */
    fun nextForecastLook(payloads: List<AlarmTriggerPayload>, now: Long, zone: ZoneId): Long? = payloads
        .filterNot { it.isSnooze }
        .map { it.setForEpochMillis }
        .filter { Instant.ofEpochMilli(it).atZone(zone).hour in EarlyMornings.MORNING_HOURS }
        .groupBy { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        .mapNotNull { (_, day) -> (day.min() - FORECAST_BEFORE_MS).takeIf { it > now } }
        .minOrNull()

    /** The latest moment at which the night is over even if nobody dismissed an alarm. */
    fun morningAfter(payloads: List<AlarmTriggerPayload>, now: Long, zone: ZoneId): Long {
        val nine = nextEvening(now, zone, MORNING_HOUR)
        val alarm = Goodnight.nextAlarm(payloads, now, zone)?.triggerEpochMillis ?: 0L
        return maxOf(nine, alarm + HOUR_MS)
    }

    /** Someone got up: the phone may be loud and colourful again. */
    fun onAlarmDismissed(context: Context, payload: AlarmTriggerPayload, zone: ZoneId = ZoneId.systemDefault()) {
        if (payload.alarmId == DefaultAlarmRingingController.TEST_ALARM_ID) return
        if (Instant.ofEpochMilli(payload.triggerEpochMillis).atZone(zone).hour !in NIGHT_ENDS_STARTING - 1..14) return
        if (FaceDownWatchService.isRunning || NightQuiet.isOn(context)) endNight(context)
    }

    fun endNight(context: Context) {
        FaceDownWatchService.stop(context)
        set(context, EveningReceiver.ACTION_MORNING, null)
        Goodnight.post(context, null)
    }

    fun set(context: Context, action: String, atEpochMillis: Long?) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = EveningReceiver.pendingIntent(context, action)
        runCatching {
            if (atEpochMillis == null) alarms.cancel(intent) else alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atEpochMillis, intent)
        }.onFailure { Log.w(TAG, "Unable to schedule $action", it) }
    }
}

class EveningReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val app = context.applicationContext
        val store = DirectBootAlarmStore(app)
        val zone = ZoneId.systemDefault()
        when (action) {
            ACTION_MORNING -> Evening.endNight(app)
            ACTION_QUIET_OFF -> {
                NightQuiet.turnOff(app)
                later { kotlinx.coroutines.delay(600L); refresh(app, store, zone) }
            }
            ACTION_EVENING -> {
                // The face-down watch may only start right now; the network can take its time.
                Evening.sync(app, store, System.currentTimeMillis(), zone)
                if (!store.getRingingSettings().goodnightCheckEnabled) return
                Evening.set(app, ACTION_LOOK_AGAIN, System.currentTimeMillis() + LOOK_AGAIN_MS)
                later { fetchForecast(app, store); refresh(app, store, zone) }
            }
            // A phone in use loses more than an idle one, and by now it may be on the charger.
            ACTION_LOOK_AGAIN -> later { refresh(app, store, zone) }
            ACTION_FORECAST -> later {
                fetchForecast(app, store)
                Evening.sync(app, store, System.currentTimeMillis(), zone)
            }
        }
    }

    private fun refresh(context: Context, store: DirectBootAlarmStore, zone: ZoneId) {
        val now = System.currentTimeMillis()
        val check = if (store.getRingingSettings().goodnightCheckEnabled) Goodnight.look(context, store, now, zone) else null
        Goodnight.post(context, check)
    }

    /** Alarms move by themselves when the new forecast changes something. */
    private suspend fun fetchForecast(context: Context, store: DirectBootAlarmStore) {
        if (!store.getRingingSettings().weatherBackdropEnabled || !DirectBootAlarmStore.isUserUnlocked(context)) return
        val weather = (context as? CadenceApplication)?.container?.weatherRepository ?: return
        withTimeoutOrNull(FETCH_MS) { runCatching { weather.refreshWeather(force = true) } }
    }

    private fun later(work: suspend () -> Unit) {
        val result = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                work()
            } catch (t: Throwable) {
                Log.e("EveningReceiver", "Evening work failed", t)
            } finally {
                result?.finish()
            }
        }
    }

    companion object {
        const val ACTION_EVENING = "com.sevenstudio.klok.action.EVENING"
        const val ACTION_LOOK_AGAIN = "com.sevenstudio.klok.action.EVENING_LOOK_AGAIN"
        const val ACTION_FORECAST = "com.sevenstudio.klok.action.FORECAST_BEFORE_ALARM"
        const val ACTION_MORNING = "com.sevenstudio.klok.action.NIGHT_OVER"
        const val ACTION_QUIET_OFF = "com.sevenstudio.klok.action.QUIET_OFF"
        private const val LOOK_AGAIN_MS = 2 * 3_600_000L
        private const val FETCH_MS = 8_000L

        internal fun pendingIntent(context: Context, action: String, requestCode: Int = 0): PendingIntent = PendingIntent.getBroadcast(
            context, requestCode, Intent(context, EveningReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
