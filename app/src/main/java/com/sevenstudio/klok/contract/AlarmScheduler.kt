package com.sevenstudio.klok.contract

import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AlarmWithGroup
import com.sevenstudio.klok.model.GroupWithAlarms
import java.time.ZoneId

/**
 * Responsible for exact, Doze-proof scheduling via [android.app.AlarmManager.setAlarmClock]
 * and pure trigger-time computation.
 */
interface AlarmScheduler {
    /** Recomputes and reschedules every active alarm across all groups (e.g. on boot/time change). */
    suspend fun rescheduleAll()

    /** Recomputes and reschedules every alarm belonging to [groupId]. */
    suspend fun rescheduleGroup(groupId: Long)

    /**
     * Schedules or cancels [alarmWithGroup] depending on its enabled/skip/snooze state.
     * @return the scheduled trigger timestamp in epoch millis, or null if cancelled/not scheduled.
     */
    suspend fun scheduleAlarm(alarmWithGroup: AlarmWithGroup): Long?

    /** Cancels any pending AlarmManager entry for [alarmId]. */
    fun cancelAlarm(alarmId: Long)

    /**
     * Pure deterministic calculation of the next trigger instant for [alarm] in [group].
     * Returns null when disabled.
     */
    fun computeNextTriggerEpochMillis(
        alarm: AlarmItem,
        group: AlarmGroup,
        nowEpochMillis: Long,
        zoneId: ZoneId,
    ): Long?

    /**
     * Returns enabled alarms in [groupWithAlarms] whose next scheduled occurrence falls on
     * today's local date after [nowEpochMillis] (used for "I'm Awake" remaining counts & banner).
     */
    fun getRemainingTodayAlarms(
        groupWithAlarms: GroupWithAlarms,
        nowEpochMillis: Long,
        zoneId: ZoneId,
    ): List<AlarmItem>
}
