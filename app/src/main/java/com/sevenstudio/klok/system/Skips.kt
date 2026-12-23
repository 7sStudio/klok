package com.sevenstudio.klok.system

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.sevenstudio.klok.AppContainer
import com.sevenstudio.klok.contract.AlarmRepository
import com.sevenstudio.klok.engine.AlarmTimeCalculator
import com.sevenstudio.klok.model.GroupWithAlarms
import java.time.ZoneId

/** Something that was skipped outside the app, and how to take it back. */
data class Skip(
    val name: String,
    /** When the first skipped alarm would have rung. */
    val triggerEpochMillis: Long,
    /** Once this has passed there is nothing left to undo. */
    val untilEpochMillis: Long,
    val groupId: Long? = null,
    val skippedAlarmIds: List<Long> = emptyList(),
    val disabledAlarmIds: List<Long> = emptyList(),
) {
    /** False once the alarms ring again by themselves, or were brought back in the app. */
    fun isStanding(groups: List<GroupWithAlarms>, nowEpochMillis: Long): Boolean {
        if (untilEpochMillis <= nowEpochMillis) return false
        val alarms = groups.flatMap { it.alarms }.associateBy { it.id }
        return groups.any { it.group.id == groupId && it.group.isEnabled && it.group.isSkippedAt(nowEpochMillis) } ||
            skippedAlarmIds.any { alarms[it]?.isSkippedAt(nowEpochMillis) == true } ||
            disabledAlarmIds.any { alarms[it]?.isEnabled == false }
    }
}

/**
 * Skipping from a widget or a notification. A home screen is easily touched by accident and an alarm
 * that stays silent is a serious matter, so the last skip is remembered and can be undone.
 */
object Skips {

    /** Skips one single alarm, or everything its group has planned for that day. */
    suspend fun skip(context: Context, app: AppContainer, alarmId: Long, triggerEpochMillis: Long): Skip? {
        val target = app.repository.getAlarmWithGroup(alarmId) ?: return null
        if (target.group.isStandalone) return skipAlarm(context, app.repository, alarmId, triggerEpochMillis)
        val group = app.repository.getGroupWithAlarms(target.group.id) ?: return null
        return skipDay(context, app.repository, group, triggerEpochMillis, app.timeProvider.nowEpochMillis(), app.timeProvider.zoneId())
    }

    /** Silences [group] for the whole day of [triggerEpochMillis], which may well be tomorrow. */
    suspend fun skipDay(
        context: Context,
        repository: AlarmRepository,
        group: GroupWithAlarms,
        triggerEpochMillis: Long,
        nowEpochMillis: Long,
        zoneId: ZoneId,
    ): Skip {
        val endOfDay = AlarmTimeCalculator.endOfTodayEpochMillis(triggerEpochMillis, zoneId)
        val (once, repeating) = group.alarms.partition { (it.scheduleOverride ?: group.group.defaultSchedule).isOneShot }
        // A pause would only move an alarm that rings once to the next day.
        val onceThatDay = once.filter { alarm ->
            val trigger = AlarmTimeCalculator.computeNextTriggerEpochMillis(alarm, group.group, nowEpochMillis, zoneId)
            trigger != null && trigger < endOfDay
        }.map { it.id }
        val skip = Skip(
            name = group.group.name,
            triggerEpochMillis = triggerEpochMillis,
            untilEpochMillis = endOfDay,
            groupId = group.group.id.takeIf { repeating.isNotEmpty() },
            disabledAlarmIds = onceThatDay,
        )
        for (id in onceThatDay) repository.setAlarmEnabled(id, false)
        if (repeating.isNotEmpty()) repository.pauseGroupUntil(group.group.id, endOfDay)
        remember(context, skip)
        return skip
    }

    /** Skips one alarm once. */
    suspend fun skipAlarm(
        context: Context,
        repository: AlarmRepository,
        alarmId: Long,
        triggerEpochMillis: Long,
    ): Skip? {
        val target = repository.getAlarmWithGroup(alarmId) ?: return null
        val once = target.effectiveSchedule.isOneShot
        val skip = Skip(
            name = target.alarm.label.ifBlank { if (target.group.isStandalone) "" else target.group.name },
            triggerEpochMillis = triggerEpochMillis,
            untilEpochMillis = triggerEpochMillis + 1L,
            skippedAlarmIds = if (once) emptyList() else listOf(alarmId),
            disabledAlarmIds = if (once) listOf(alarmId) else emptyList(),
        )
        if (once) {
            repository.setAlarmEnabled(alarmId, false)
        } else {
            repository.dismissUpcomingAlarmEarly(alarmId)
        }
        remember(context, skip)
        return skip
    }

    suspend fun undo(context: Context, repository: AlarmRepository) {
        val skip = last(context) ?: return
        prefs(context).edit { clear() }
        skip.groupId?.let { repository.clearGroupSkip(it) }
        for (id in skip.skippedAlarmIds) repository.clearAlarmSkip(id)
        for (id in skip.disabledAlarmIds) repository.setAlarmEnabled(id, true)
    }

    fun last(context: Context): Skip? {
        val saved = prefs(context)
        val until = saved.getLong("until", 0L)
        if (until == 0L) return null
        fun ids(key: String) = saved.getString(key, "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }
        return Skip(
            name = saved.getString("name", "").orEmpty(),
            triggerEpochMillis = saved.getLong("trigger", 0L),
            untilEpochMillis = until,
            groupId = saved.getLong("group", 0L).takeIf { it > 0L },
            skippedAlarmIds = ids("skipped"),
            disabledAlarmIds = ids("disabled"),
        )
    }

    private fun remember(context: Context, skip: Skip) = prefs(context).edit {
        putString("name", skip.name)
        putLong("trigger", skip.triggerEpochMillis)
        putLong("until", skip.untilEpochMillis)
        putLong("group", skip.groupId ?: 0L)
        putString("skipped", skip.skippedAlarmIds.joinToString(","))
        putString("disabled", skip.disabledAlarmIds.joinToString(","))
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences("klok_last_skip", Context.MODE_PRIVATE)
}
