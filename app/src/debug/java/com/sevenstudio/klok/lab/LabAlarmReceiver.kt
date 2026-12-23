package com.sevenstudio.klok.lab

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.sevenstudio.klok.CadenceApplication
import com.sevenstudio.klok.engine.AlarmSchedulerImpl
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.RepeatSchedule
import com.sevenstudio.klok.model.WeatherCity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalTime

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
                intent.getStringExtra("in")?.let { spec ->
                    val alarms = spec.split(",").map { minutes ->
                        val at = LocalTime.now().plusMinutes(minutes.toLong())
                        AlarmItem(groupId = 0L, hour = at.hour, minute = at.minute, isEnabled = true)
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
