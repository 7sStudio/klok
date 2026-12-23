package com.sevenstudio.klok.lab

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.sevenstudio.klok.CadenceApplication
import com.sevenstudio.klok.engine.AlarmNotificationHelper
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.engine.AlarmSchedulerImpl
import com.sevenstudio.klok.engine.Evening
import com.sevenstudio.klok.engine.EveningReceiver
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.FaceDownMode
import com.sevenstudio.klok.model.GroupPreset
import com.sevenstudio.klok.model.RepeatSchedule
import com.sevenstudio.klok.model.WeatherCity
import com.sevenstudio.klok.model.WeatherCondition
import com.sevenstudio.klok.model.WeatherHour
import com.sevenstudio.klok.model.WeatherSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Debug-only: arms real alarms for end-to-end tests.
 * `adb shell am broadcast -n com.sevenstudio.klok/.lab.LabAlarmReceiver --es in 1,2 --ez daily true --es city Oslo,59.91,10.75`
 */
class LabAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as CadenceApplication).container
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                intent.getStringExtra("city")?.split(",")?.let { (name, lat, lon) ->
                    container.repository.updateAppSettings { it.copy(weatherBackdropEnabled = true) }
                    container.weatherRepository.setCity(WeatherCity(name, "", lat.toDouble(), lon.toDouble()))
                    Log.i("KlokLab", "weather=${container.weatherRepository.currentWeather.value?.copy(hourly = emptyList())}")
                }
                if (intent.getBooleanExtra("presets", false)) {
                    listOf(GroupPreset.entries[0], GroupPreset.entries[1], GroupPreset.entries.last()).forEach { container.repository.createGroupFromPreset(it) }
                }
                intent.getStringExtra("in")?.let { spec ->
                    val alarms = spec.split(",").map { minutes ->
                        val at = LocalTime.now().plusMinutes(minutes.toLong())
                        // --ez old true: set yesterday, so not a nap.
                        val since = if (intent.getBooleanExtra("old", false)) System.currentTimeMillis() - 86_400_000L else 0L
                        AlarmItem(groupId = 0L, hour = at.hour, minute = at.minute, isEnabled = true, createdAtEpochMillis = since)
                    }
                    val schedule = if (intent.getBooleanExtra("daily", false)) RepeatSchedule.DAILY else RepeatSchedule.ONCE
                    container.repository.createGroup(
                        AlarmGroup(name = "Lab", isEnabled = true, defaultSchedule = schedule), alarms,
                    )
                }
                intent.getStringExtra("ring")?.let { seconds ->
                    // Same AlarmManager path as a real alarm, without waiting for the next full minute.
                    val at = LocalTime.now()
                    val payload = AlarmTriggerPayload(
                        alarmId = 9_999L,
                        groupId = -1L,
                        groupName = "",
                        scheduledHour = at.hour,
                        scheduledMinute = at.minute,
                        triggerEpochMillis = System.currentTimeMillis() + seconds.toLong() * 1_000L,
                        crescendoSeconds = 0,
                    )
                    AlarmSchedulerImpl.registerAlarmClock(
                        context, context.getSystemService(AlarmManager::class.java), payload,
                    )
                }
                // --es night BEDTIME: from now on it is evening; the evening alarm goes off in two seconds.
                intent.getStringExtra("night")?.let { mode ->
                    container.repository.updateAppSettings {
                        it.copy(goodnightCheckEnabled = true, eveningHour = LocalTime.now().hour, faceDownMode = FaceDownMode.valueOf(mode))
                    }
                    Evening.set(context, EveningReceiver.ACTION_EVENING, System.currentTimeMillis() + 2_000L)
                }
                // --es do com.sevenstudio.klok.action.EVENING_LOOK_AGAIN
                intent.getStringExtra("do")?.let { Evening.set(context, it, System.currentTimeMillis() + 1_000L) }
                // --es forecast SNOW --ei early 15: that weather tomorrow at six.
                intent.getStringExtra("forecast")?.let { name ->
                    container.repository.updateAppSettings { it.copy(weatherBackdropEnabled = true, weatherEarlyMinutes = intent.getIntExtra("early", 15)) }
                    val store = DirectBootAlarmStore(context)
                    val six = LocalDate.now().plusDays(intent.getIntExtra("day", 1).toLong()).atTime(6, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    val base = store.getWeatherSnapshot() ?: WeatherSnapshot("Lab", 1.0, WeatherCondition.CLOUDY, false, System.currentTimeMillis())
                    store.saveWeatherSnapshot(
                        base.copy(hourly = base.hourly.filterNot { it.epochMillis in six..six + 3 * 3_600_000L } + (0..3).map {
                            WeatherHour(six + it * 3_600_000L, -1.0, WeatherCondition.valueOf(name), 1f)
                        }),
                    )
                    container.scheduler.rescheduleAll()
                    container.widgetAndTileUpdater.notifyStateChanged()
                }
                if (intent.getBooleanExtra("notices", false)) {
                    // Every quiet notification at once, for the next real group alarm.
                    val next = container.repository.getAllGroupsWithAlarms().first { !it.group.isStandalone && it.nextTriggerEpochMillis != null }
                    val at = LocalTime.now().plusMinutes(12)
                    val payload = AlarmTriggerPayload(
                        alarmId = next.alarms.first().id, groupId = next.group.id, groupName = next.group.name,
                        scheduledHour = at.hour, scheduledMinute = at.minute,
                        triggerEpochMillis = System.currentTimeMillis() + 12 * 60_000L, remainingInGroupTodayCount = next.alarms.size - 1,
                    )
                    AlarmNotificationHelper.showUpcomingNotification(context, payload)
                    AlarmNotificationHelper.showMissedNotification(context, payload.copy(triggerEpochMillis = System.currentTimeMillis() - 3_600_000L))
                    AlarmNotificationHelper.showWakeUpCheckNotification(context, payload)
                }
                container.repository.getAllGroupsWithAlarms().forEach { group ->
                    group.alarms.forEach {
                        Log.i("KlokLab", "alarm=${it.id} ${it.hour}:${it.minute} on=${it.isEnabled} snoozed=${it.snoozedUntilEpochMillis} skip=${group.group.skippedUntilEpochMillis}")
                    }
                }
            } finally {
                result.finish()
            }
        }
    }
}
