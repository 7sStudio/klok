package com.sevenstudio.klok.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AlarmGroupDao {

    @Transaction
    @Query("SELECT * FROM alarm_groups ORDER BY sortOrder ASC, createdAtEpochMillis ASC, id ASC")
    fun observeGroupsWithAlarms(): Flow<List<GroupWithAlarmsRelation>>

    @Transaction
    @Query("SELECT * FROM alarm_groups WHERE id = :groupId")
    fun observeGroupWithAlarms(groupId: Long): Flow<GroupWithAlarmsRelation?>

    @Transaction
    @Query("SELECT * FROM alarm_groups ORDER BY sortOrder ASC, createdAtEpochMillis ASC, id ASC")
    suspend fun getAllGroupsWithAlarms(): List<GroupWithAlarmsRelation>

    @Transaction
    @Query("SELECT * FROM alarm_groups WHERE id = :groupId")
    suspend fun getGroupWithAlarms(groupId: Long): GroupWithAlarmsRelation?

    @Query("SELECT * FROM alarm_groups WHERE id = :groupId")
    suspend fun getGroupById(groupId: Long): AlarmGroupEntity?

    @Query("SELECT * FROM alarm_groups WHERE isStandalone = 1 LIMIT 1")
    suspend fun getStandaloneGroup(): AlarmGroupEntity?

    @Query("SELECT COUNT(*) FROM alarm_groups")
    suspend fun countGroups(): Int

    @Query("SELECT COALESCE(MAX(sortOrder), -1) + 1 FROM alarm_groups")
    suspend fun nextSortOrder(): Int

    @Insert
    suspend fun insertGroup(group: AlarmGroupEntity): Long

    @Update
    suspend fun updateGroup(group: AlarmGroupEntity)

    @Query("DELETE FROM alarm_groups WHERE id = :groupId")
    suspend fun deleteGroup(groupId: Long)

    @Query("UPDATE alarm_groups SET isEnabled = :enabled WHERE id = :groupId")
    suspend fun setGroupEnabled(groupId: Long, enabled: Boolean)

    @Query("UPDATE alarm_groups SET skippedUntilEpochMillis = :skippedUntilEpochMillis WHERE id = :groupId")
    suspend fun setGroupSkippedUntil(groupId: Long, skippedUntilEpochMillis: Long?)

    @Query("UPDATE alarm_groups SET sortOrder = :sortOrder WHERE id = :groupId")
    suspend fun updateSortOrder(groupId: Long, sortOrder: Int)
}

@Dao
interface AlarmDao {

    @Query("SELECT * FROM alarms WHERE id = :alarmId")
    suspend fun getAlarmById(alarmId: Long): AlarmEntity?

    @Query("SELECT * FROM alarms WHERE group_id = :groupId ORDER BY hour ASC, minute ASC, id ASC")
    suspend fun getAlarmsForGroup(groupId: Long): List<AlarmEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAlarm(alarm: AlarmEntity): Long

    @Insert
    suspend fun insertAlarms(alarms: List<AlarmEntity>): List<Long>

    @Update
    suspend fun updateAlarms(alarms: List<AlarmEntity>)

    @Query("DELETE FROM alarms WHERE id = :alarmId")
    suspend fun deleteAlarm(alarmId: Long)

    @Query("UPDATE alarms SET isEnabled = :enabled WHERE id = :alarmId")
    suspend fun setAlarmEnabled(alarmId: Long, enabled: Boolean)

    @Query("UPDATE alarms SET skippedUntilEpochMillis = :skippedUntilEpochMillis WHERE id = :alarmId")
    suspend fun setAlarmSkippedUntil(alarmId: Long, skippedUntilEpochMillis: Long?)

    @Query(
        "UPDATE alarms SET snoozedUntilEpochMillis = :snoozedUntilEpochMillis, " +
            "currentSnoozeCount = :snoozeCount WHERE id = :alarmId",
    )
    suspend fun updateSnoozeState(
        alarmId: Long,
        snoozedUntilEpochMillis: Long?,
        snoozeCount: Int,
    )

    @Query("UPDATE alarms SET snoozedUntilEpochMillis = NULL, currentSnoozeCount = 0 WHERE group_id = :groupId")
    suspend fun clearGroupSnoozes(groupId: Long)

    @Query(
        "UPDATE alarms SET snoozedUntilEpochMillis = NULL, currentSnoozeCount = 0, " +
            "isEnabled = :enabled WHERE id = :alarmId",
    )
    suspend fun clearSnoozeAndSetEnabled(alarmId: Long, enabled: Boolean)

    @Query("UPDATE alarms SET group_id = :targetGroupId WHERE id = :alarmId")
    suspend fun moveAlarmToGroup(alarmId: Long, targetGroupId: Long)
}

@Dao
interface AppSettingsDao {

    @Query("SELECT * FROM app_settings WHERE id = 1")
    fun observeSettings(): Flow<AppSettingsEntity?>

    @Query("SELECT * FROM app_settings WHERE id = 1")
    suspend fun getSettings(): AppSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettings(settings: AppSettingsEntity)
}
