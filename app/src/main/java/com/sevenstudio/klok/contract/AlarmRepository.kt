package com.sevenstudio.klok.contract

import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AlarmWithGroup
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.GroupPreset
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.model.SequenceSpec
import kotlinx.coroutines.flow.Flow

/**
 * Single source of truth for alarm groups, individual alarms, skip/snooze state, and app settings.
 * All mutations automatically keep [AlarmScheduler] in sync (or trigger rescheduling).
 */
interface AlarmRepository {
    fun observeGroupsWithAlarms(): Flow<List<GroupWithAlarms>>
    fun observeGroupWithAlarms(groupId: Long): Flow<GroupWithAlarms?>
    fun observeNextUpcomingAlarm(): Flow<AlarmWithGroup?>
    fun observeAppSettings(): Flow<AppSettings>

    suspend fun getAllGroupsWithAlarms(): List<GroupWithAlarms>
    suspend fun getGroupWithAlarms(groupId: Long): GroupWithAlarms?
    suspend fun getAlarmWithGroup(alarmId: Long): AlarmWithGroup?

    suspend fun createGroup(group: AlarmGroup, initialAlarms: List<AlarmItem> = emptyList()): Long
    suspend fun createGroupFromPreset(preset: GroupPreset): Long
    suspend fun updateGroup(group: AlarmGroup)
    suspend fun deleteGroup(groupId: Long)
    suspend fun duplicateGroup(groupId: Long, newName: String): Long
    suspend fun setGroupEnabled(groupId: Long, enabled: Boolean)

    suspend fun upsertAlarm(alarm: AlarmItem): Long
    suspend fun addAlarmSequence(groupId: Long, spec: SequenceSpec): List<Long>
    suspend fun deleteAlarm(alarmId: Long)
    suspend fun setAlarmEnabled(alarmId: Long, enabled: Boolean)

    /**
     * "Skip rest":
     * Silences all remaining alarms in [groupId] for today only (sets skippedUntil to tomorrow
     * 00:00 local time for repeating alarms, disables one-shot alarms, clears active snoozes)
     * and auto-resumes tomorrow.
     *
     * @return the number of remaining alarms skipped for today.
     */
    suspend fun skipRemainingInGroupToday(groupId: Long): Int

    /**
     * Undoes "Skip rest" / "Skip next" / "Vacation pause" for [groupId] so alarms resume immediately.
     */
    suspend fun clearGroupSkip(groupId: Long)

    /**
     * One-time skip of the next single occurrence for [alarmId].
     */
    suspend fun skipNextAlarm(alarmId: Long)

    /**
     * Clears any one-time skip on [alarmId].
     */
    suspend fun clearAlarmSkip(alarmId: Long)

    /**
     * Records active snooze metadata for [alarmId] and reschedules it.
     */
    suspend fun recordAlarmSnoozed(
        alarmId: Long,
        snoozedUntilEpochMillis: Long,
        newSnoozeCount: Int,
    )

    /**
     * Clears snooze state after dismissal; disables or auto-deletes (if [AlarmItem.deleteAfterRing])
     * non-repeating one-shot alarms.
     */
    suspend fun recordAlarmDismissed(alarmId: Long)

    /**
     * Appends a quick backup alarm [offsetMinutes] from now into [groupId].
     */
    suspend fun addQuickBackupAlarm(groupId: Long, offsetMinutes: Int = 5): Long

    /**
     * Shifts every alarm in [groupId] by [deltaMinutes] (e.g. -30, +15, +30, +60),
     * wrapping cleanly within 00:00..23:59, and reschedules the group.
     */
    suspend fun shiftGroupAlarms(groupId: Long, deltaMinutes: Int)

    /**
     * Multi-day / Vacation Pause: skips all alarms in [groupId] until [untilEpochMillis]
     * (e.g., start of chosen return date) and auto-resumes afterward.
     */
    suspend fun pauseGroupUntil(groupId: Long, untilEpochMillis: Long)

    /**
     * Pre-alarm "Dismiss early" action: skips the upcoming occurrence of [alarmId]
     * (or disables/deletes if one-shot) and cancels its upcoming notification.
     */
    suspend fun dismissUpcomingAlarmEarly(alarmId: Long)

    /**
     * Writes alarm actions taken before first unlock into the database. Call before
     * [AlarmScheduler.rescheduleAll], which would otherwise replace a running snooze.
     */
    suspend fun applyDirectBootOutcomes() = Unit

    /**
     * Stamps GitHub auto-updater check time and optionally records dismissed release tag.
     */
    suspend fun updateLastUpdateCheck(epochMillis: Long, dismissedVersion: String? = null)

    /**
     * Phase 5: Persists explicit display ordering (`sortOrder`) for alarm groups.
     */
    suspend fun reorderGroups(orderedGroupIds: List<Long>)

    /**
     * Phase 5: Moves [alarmId] cleanly into [targetGroupId] and reschedules both groups.
     */
    suspend fun moveAlarmToGroup(alarmId: Long, targetGroupId: Long)

    /**
     * Phase 5: Inserts a standalone single alarm (creating/reusing the standalone container group).
     */
    suspend fun addStandaloneAlarm(alarm: AlarmItem): Long

    suspend fun updateAppSettings(transform: (AppSettings) -> AppSettings)

    /**
     * Seeds realistic starter groups on first launch if database is empty.
     */
    suspend fun seedDefaultDataIfEmpty()
}
