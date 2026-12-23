package com.sevenstudio.klok.system

import android.content.Context
import androidx.core.content.edit
import com.sevenstudio.klok.contract.AlarmRepository
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.RepeatSchedule
import java.time.ZonedDateTime

/** A nap is an ordinary single alarm that is gone once it has rung, so it is just as dependable. */
object Naps {
    val MINUTES = listOf(20, 45, 90)
    const val LABEL = "Nap"

    suspend fun start(context: Context, repository: AlarmRepository, minutes: Int, now: ZonedDateTime): Long {
        cancel(context, repository)
        val at = ringTime(now, minutes)
        val id = repository.addStandaloneAlarm(
            AlarmItem(
                groupId = 0L,
                hour = at.hour,
                minute = at.minute,
                label = LABEL,
                scheduleOverride = RepeatSchedule.ONCE,
                deleteAfterRing = true,
            ),
        )
        prefs(context).edit { putLong(KEY, id) }
        return id
    }

    suspend fun cancel(context: Context, repository: AlarmRepository) {
        val id = runningId(context) ?: return
        prefs(context).edit { remove(KEY) }
        // It may have been changed into something else in the app since.
        if (repository.getAlarmWithGroup(id)?.alarm?.label == LABEL) repository.deleteAlarm(id)
    }

    fun runningId(context: Context): Long? = prefs(context).getLong(KEY, 0L).takeIf { it > 0L }

    /** Alarms ring on the full minute; never sooner than was asked for. */
    internal fun ringTime(now: ZonedDateTime, minutes: Int): ZonedDateTime {
        val at = now.plusMinutes(minutes.toLong())
        return (if (at.second > 0 || at.nano > 0) at.plusMinutes(1) else at).withSecond(0).withNano(0)
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("klok_nap", Context.MODE_PRIVATE)
    private const val KEY = "alarm"
}
