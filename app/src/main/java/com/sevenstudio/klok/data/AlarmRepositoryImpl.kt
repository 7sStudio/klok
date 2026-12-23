package com.sevenstudio.klok.data

import androidx.room.withTransaction
import com.sevenstudio.klok.contract.AlarmRepository
import com.sevenstudio.klok.contract.AlarmScheduler
import com.sevenstudio.klok.contract.TimeProvider
import com.sevenstudio.klok.contract.WidgetAndTileUpdater
import com.sevenstudio.klok.engine.AlarmTimeCalculator
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AlarmWithGroup
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.EarlyMornings
import com.sevenstudio.klok.model.GroupPreset
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.model.RepeatSchedule
import com.sevenstudio.klok.model.SequenceSpec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class AlarmRepositoryImpl(
    private val database: CadenceDatabase,
    private val scheduler: AlarmScheduler,
    private val timeProvider: TimeProvider,
    private val directBootStore: DirectBootAlarmStore? = null,
    private val widgetAndTileUpdater: WidgetAndTileUpdater? = null,
    private val onCancelUpcomingNotification: (Long) -> Unit = {},
    private val onAutoUpdateCheckChanged: (Boolean) -> Unit = {},
    private val onWeatherProviderChanged: () -> Unit = {},
) : AlarmRepository {

    private val groupDao: AlarmGroupDao = database.alarmGroupDao()
    private val alarmDao: AlarmDao = database.alarmDao()
    private val settingsDao: AppSettingsDao = database.appSettingsDao()

    private val holidayCountryCodeFlow: Flow<String> =
        settingsDao.observeSettings().map { entity -> entity?.holidayCountryCode.orEmpty() }

    private val groupsWithAlarmsFlow: Flow<List<GroupWithAlarms>> =
        combine(
            groupDao.observeGroupsWithAlarms(),
            holidayCountryCodeFlow,
        ) { relations, holidayCountryCode ->
            val now = timeProvider.nowEpochMillis()
            val zone = timeProvider.zoneId()
            relations.map { it.toDomainWithScheduleMetadata(now, zone, holidayCountryCode) }
        }

    override fun observeGroupsWithAlarms(): Flow<List<GroupWithAlarms>> = groupsWithAlarmsFlow

    override fun observeGroupWithAlarms(groupId: Long): Flow<GroupWithAlarms?> =
        combine(
            groupDao.observeGroupWithAlarms(groupId),
            holidayCountryCodeFlow,
        ) { relation, holidayCountryCode ->
            relation?.toDomainWithScheduleMetadata(
                nowEpochMillis = timeProvider.nowEpochMillis(),
                zoneId = timeProvider.zoneId(),
                holidayCountryCode = holidayCountryCode,
            )
        }

    override fun observeNextUpcomingAlarm(): Flow<AlarmWithGroup?> =
        combine(
            groupsWithAlarmsFlow,
            holidayCountryCodeFlow,
        ) { groups, holidayCountryCode ->
            val now = timeProvider.nowEpochMillis()
            val zone = timeProvider.zoneId()
            groups
                .asSequence()
                .filter { it.group.isEnabled }
                .flatMap { gwa ->
                    gwa.alarms.asSequence().mapNotNull { alarm ->
                        val trigger = AlarmTimeCalculator.computeNextTriggerEpochMillis(
                            alarm = alarm,
                            group = gwa.group,
                            nowEpochMillis = now,
                            zoneId = zone,
                            holidayCountryCode = holidayCountryCode,
                            early = earlyMornings(zone),
                        )
                        trigger?.let { AlarmWithGroup(alarm = alarm, group = gwa.group, nextTriggerEpochMillis = it) }
                    }
                }
                .minByOrNull { it.nextTriggerEpochMillis ?: Long.MAX_VALUE }
        }

    override fun observeAppSettings(): Flow<AppSettings> =
        settingsDao.observeSettings().map { entity -> entity?.toDomain() ?: AppSettings() }

    override suspend fun getAllGroupsWithAlarms(): List<GroupWithAlarms> {
        val now = timeProvider.nowEpochMillis()
        val zone = timeProvider.zoneId()
        val holidayCountryCode = currentHolidayCountryCode()
        return groupDao.getAllGroupsWithAlarms()
            .map { it.toDomainWithScheduleMetadata(now, zone, holidayCountryCode) }
    }

    override suspend fun getGroupWithAlarms(groupId: Long): GroupWithAlarms? {
        val relation = groupDao.getGroupWithAlarms(groupId) ?: return null
        return relation.toDomainWithScheduleMetadata(
            nowEpochMillis = timeProvider.nowEpochMillis(),
            zoneId = timeProvider.zoneId(),
            holidayCountryCode = currentHolidayCountryCode(),
        )
    }

    override suspend fun getAlarmWithGroup(alarmId: Long): AlarmWithGroup? {
        val alarmEntity = alarmDao.getAlarmById(alarmId) ?: return null
        val groupEntity = groupDao.getGroupById(alarmEntity.groupId) ?: return null
        val alarm = alarmEntity.toDomain()
        val group = groupEntity.toDomain()
        val nextTrigger = AlarmTimeCalculator.computeNextTriggerEpochMillis(
            alarm = alarm,
            group = group,
            nowEpochMillis = timeProvider.nowEpochMillis(),
            zoneId = timeProvider.zoneId(),
            holidayCountryCode = currentHolidayCountryCode(),
            early = earlyMornings(timeProvider.zoneId()),
        )
        return AlarmWithGroup(alarm = alarm, group = group, nextTriggerEpochMillis = nextTrigger)
    }

    override suspend fun createGroup(
        group: AlarmGroup,
        initialAlarms: List<AlarmItem>,
    ): Long {
        val now = timeProvider.nowEpochMillis()
        val groupId = database.withTransaction {
            val sortOrder = if (group.sortOrder == 0) groupDao.nextSortOrder() else group.sortOrder
            val createdAt = if (group.createdAtEpochMillis == 0L) now else group.createdAtEpochMillis
            val newGroupId = groupDao.insertGroup(
                group.copy(
                    id = 0L,
                    sortOrder = sortOrder,
                    createdAtEpochMillis = createdAt,
                ).toEntity(),
            )
            if (initialAlarms.isNotEmpty()) {
                val alarmEntities = initialAlarms.map { alarm ->
                    alarm.copy(
                        id = 0L,
                        groupId = newGroupId,
                        createdAtEpochMillis = if (alarm.createdAtEpochMillis == 0L) now else alarm.createdAtEpochMillis,
                    ).toEntity()
                }
                alarmDao.insertAlarms(alarmEntities)
            }
            newGroupId
        }
        scheduler.rescheduleGroup(groupId)
        notifyWidgets()
        return groupId
    }

    override suspend fun createGroupFromPreset(preset: GroupPreset): Long {
        val now = timeProvider.nowEpochMillis()
        val settings = settingsDao.getSettings()?.toDomain() ?: AppSettings()
        val group = AlarmGroup(
            name = preset.displayName,
            color = preset.color,
            icon = preset.icon,
            isEnabled = true,
            defaultSchedule = preset.schedule,
            vibrationPattern = settings.defaultVibrationPattern,
            sunriseMinutes = settings.defaultSunriseMinutes,
            createdAtEpochMillis = now,
        )
        val alarms = preset.times.map { time ->
            AlarmItem(
                groupId = 0L,
                hour = time.hour,
                minute = time.minute,
                isEnabled = true,
                createdAtEpochMillis = now,
            )
        }
        return createGroup(group = group, initialAlarms = alarms)
    }

    override suspend fun updateGroup(group: AlarmGroup) {
        groupDao.updateGroup(group.toEntity())
        scheduler.rescheduleGroup(group.id)
        notifyWidgets()
    }

    override suspend fun deleteGroup(groupId: Long) {
        val existingAlarms = alarmDao.getAlarmsForGroup(groupId)
        groupDao.deleteGroup(groupId)
        for (alarm in existingAlarms) {
            scheduler.cancelAlarm(alarm.id)
            onCancelUpcomingNotification(alarm.id)
        }
        notifyWidgets()
    }

    override suspend fun duplicateGroup(groupId: Long, newName: String): Long {
        val source = groupDao.getGroupWithAlarms(groupId) ?: return 0L
        val now = timeProvider.nowEpochMillis()
        val newGroupId = database.withTransaction {
            val sortOrder = groupDao.nextSortOrder()
            val copiedGroup = source.group.toDomain().copy(
                id = 0L,
                name = newName,
                isStandalone = false,
                skippedUntilEpochMillis = null,
                sortOrder = sortOrder,
                createdAtEpochMillis = now,
            )
            val insertedGroupId = groupDao.insertGroup(copiedGroup.toEntity())
            val copiedAlarms = source.alarms.map { alarmEntity ->
                alarmEntity.toDomain().copy(
                    id = 0L,
                    groupId = insertedGroupId,
                    skippedUntilEpochMillis = null,
                    snoozedUntilEpochMillis = null,
                    currentSnoozeCount = 0,
                    createdAtEpochMillis = now,
                ).toEntity()
            }
            if (copiedAlarms.isNotEmpty()) {
                alarmDao.insertAlarms(copiedAlarms)
            }
            insertedGroupId
        }
        scheduler.rescheduleGroup(newGroupId)
        notifyWidgets()
        return newGroupId
    }

    /**
     * Master group toggle:
     * Turning a group OFF disables scheduling for all alarms in the group while strictly
     * preserving every individual alarm's [AlarmItem.isEnabled] state. Turning the group
     * back ON clears any active group skip/pause and restores scheduling for the exact
     * previously enabled alarms.
     */
    override suspend fun setGroupEnabled(groupId: Long, enabled: Boolean) {
        database.withTransaction {
            groupDao.setGroupEnabled(groupId, enabled)
            if (!enabled) {
                alarmDao.clearGroupSnoozes(groupId)
            } else {
                // Explicitly enabling a group clears any active skip/pause so arming it works immediately.
                groupDao.setGroupSkippedUntil(groupId, null)
            }
        }
        if (!enabled) {
            alarmDao.getAlarmsForGroup(groupId).forEach { onCancelUpcomingNotification(it.id) }
        }
        scheduler.rescheduleGroup(groupId)
        notifyWidgets()
    }

    override suspend fun upsertAlarm(alarm: AlarmItem): Long {
        val now = timeProvider.nowEpochMillis()
        var previousGroupId: Long? = null
        val savedId = database.withTransaction {
            val existing = if (alarm.id > 0L) alarmDao.getAlarmById(alarm.id) else null
            previousGroupId = existing?.groupId
            val entity = alarm.copy(
                createdAtEpochMillis = when {
                    alarm.createdAtEpochMillis > 0L -> alarm.createdAtEpochMillis
                    existing != null && existing.createdAtEpochMillis > 0L -> existing.createdAtEpochMillis
                    else -> now
                },
            ).toEntity()
            alarmDao.upsertAlarm(entity)
        }
        if (previousGroupId != null && previousGroupId != alarm.groupId) {
            scheduler.rescheduleGroup(previousGroupId!!)
        }
        scheduler.rescheduleGroup(alarm.groupId)
        notifyWidgets()
        return savedId
    }

    override suspend fun addAlarmSequence(groupId: Long, spec: SequenceSpec): List<Long> {
        val times = spec.expandTimes()
        if (times.isEmpty()) return emptyList()
        val now = timeProvider.nowEpochMillis()

        val insertedIds = database.withTransaction {
            val entities = times.mapIndexed { index, localTime ->
                val label = when {
                    spec.labelPrefix.isBlank() -> ""
                    times.size == 1 -> spec.labelPrefix.trim()
                    else -> "${spec.labelPrefix.trim()} ${index + 1}"
                }
                AlarmItem(
                    id = 0L,
                    groupId = groupId,
                    hour = localTime.hour,
                    minute = localTime.minute,
                    label = label,
                    isEnabled = true,
                    createdAtEpochMillis = now,
                ).toEntity()
            }
            alarmDao.insertAlarms(entities)
        }

        scheduler.rescheduleGroup(groupId)
        notifyWidgets()
        return insertedIds
    }

    override suspend fun deleteAlarm(alarmId: Long) {
        val existing = alarmDao.getAlarmById(alarmId) ?: return
        alarmDao.deleteAlarm(alarmId)
        scheduler.cancelAlarm(alarmId)
        onCancelUpcomingNotification(alarmId)
        scheduler.rescheduleGroup(existing.groupId)
        notifyWidgets()
    }

    override suspend fun setAlarmEnabled(alarmId: Long, enabled: Boolean) {
        val existing = alarmDao.getAlarmById(alarmId) ?: return
        database.withTransaction {
            if (!enabled) {
                alarmDao.clearSnoozeAndSetEnabled(alarmId, false)
            } else {
                alarmDao.setAlarmEnabled(alarmId, true)
                if (existing.skippedUntilEpochMillis != null) {
                    alarmDao.setAlarmSkippedUntil(alarmId, null)
                }
            }
        }
        if (!enabled) {
            scheduler.cancelAlarm(alarmId)
            onCancelUpcomingNotification(alarmId)
        }
        scheduler.rescheduleGroup(existing.groupId)
        notifyWidgets()
    }

    override suspend fun skipRemainingInGroupToday(groupId: Long): Int {
        val now = timeProvider.nowEpochMillis()
        val zone = timeProvider.zoneId()
        val holidayCountryCode = currentHolidayCountryCode()
        val groupWithAlarms = getGroupWithAlarms(groupId) ?: return 0
        val remainingToday = AlarmTimeCalculator.getRemainingTodayAlarms(
            groupWithAlarms = groupWithAlarms,
            nowEpochMillis = now,
            zoneId = zone,
            holidayCountryCode = holidayCountryCode,
            early = earlyMornings(zone),
        )
        val endOfToday = AlarmTimeCalculator.endOfTodayEpochMillis(now, zone)

        val oneShotRemaining = remainingToday.filter { alarm ->
            (alarm.scheduleOverride ?: groupWithAlarms.group.defaultSchedule).isOneShot
        }
        val hasRepeatingAlarms = groupWithAlarms.alarms.any { alarm ->
            !(alarm.scheduleOverride ?: groupWithAlarms.group.defaultSchedule).isOneShot
        }

        database.withTransaction {
            // One-shot alarms (e.g. "+5m backup" or one-off clusters) must be disabled/deleted
            // instead of pushed to tomorrow.
            for (oneShot in oneShotRemaining) {
                if (oneShot.deleteAfterRing) {
                    alarmDao.deleteAlarm(oneShot.id)
                } else {
                    alarmDao.clearSnoozeAndSetEnabled(oneShot.id, enabled = false)
                }
            }
            if (hasRepeatingAlarms) {
                groupDao.setGroupSkippedUntil(groupId, endOfToday)
            }
            alarmDao.clearGroupSnoozes(groupId)
        }

        for (alarm in remainingToday) {
            onCancelUpcomingNotification(alarm.id)
        }
        for (oneShot in oneShotRemaining) {
            scheduler.cancelAlarm(oneShot.id)
        }
        scheduler.rescheduleGroup(groupId)
        notifyWidgets()
        return remainingToday.size
    }

    override suspend fun clearGroupSkip(groupId: Long) {
        groupDao.setGroupSkippedUntil(groupId, null)
        scheduler.rescheduleGroup(groupId)
        notifyWidgets()
    }

    override suspend fun skipNextAlarm(alarmId: Long) {
        val alarmWithGroup = getAlarmWithGroup(alarmId) ?: return
        val now = timeProvider.nowEpochMillis()
        val zone = timeProvider.zoneId()
        val holidayCountryCode = currentHolidayCountryCode()
        onCancelUpcomingNotification(alarmId)

        // Skipping the only occurrence of a one-shot alarm disables/deletes & cancels it cleanly
        // rather than pushing it to tomorrow.
        if (alarmWithGroup.effectiveSchedule.isOneShot) {
            if (alarmWithGroup.alarm.deleteAfterRing) {
                alarmDao.deleteAlarm(alarmId)
            } else {
                alarmDao.clearSnoozeAndSetEnabled(alarmId = alarmId, enabled = false)
            }
            scheduler.cancelAlarm(alarmId)
            scheduler.rescheduleGroup(alarmWithGroup.group.id)
            notifyWidgets()
            return
        }

        // The set time, not the earlier ring: otherwise the alarm would be back if the weather clears up.
        val nextTrigger = AlarmTimeCalculator.computeNextRing(
            alarm = alarmWithGroup.alarm,
            group = alarmWithGroup.group,
            nowEpochMillis = now,
            zoneId = zone,
            holidayCountryCode = holidayCountryCode,
            early = earlyMornings(zone),
        )?.setForEpochMillis ?: return

        database.withTransaction {
            // Skipping until nextTrigger + 1ms skips strictly the next single occurrence
            // while leaving the subsequent scheduled occurrence armed.
            alarmDao.setAlarmSkippedUntil(alarmId, nextTrigger + 1L)
            if (alarmWithGroup.alarm.snoozedUntilEpochMillis != null) {
                alarmDao.updateSnoozeState(alarmId, null, 0)
            }
        }
        scheduler.rescheduleGroup(alarmWithGroup.group.id)
        notifyWidgets()
    }

    override suspend fun clearAlarmSkip(alarmId: Long) {
        val existing = alarmDao.getAlarmById(alarmId) ?: return
        alarmDao.setAlarmSkippedUntil(alarmId, null)
        scheduler.rescheduleGroup(existing.groupId)
        notifyWidgets()
    }

    override suspend fun recordAlarmSnoozed(
        alarmId: Long,
        snoozedUntilEpochMillis: Long,
        newSnoozeCount: Int,
    ) {
        val existing = alarmDao.getAlarmById(alarmId) ?: return
        alarmDao.updateSnoozeState(
            alarmId = alarmId,
            snoozedUntilEpochMillis = snoozedUntilEpochMillis,
            snoozeCount = newSnoozeCount,
        )
        scheduler.rescheduleGroup(existing.groupId)
        notifyWidgets()
    }

    override suspend fun recordAlarmDismissed(alarmId: Long) {
        val alarmWithGroup = getAlarmWithGroup(alarmId) ?: return
        val isOneShot = alarmWithGroup.effectiveSchedule.isOneShot
        val shouldDelete = isOneShot && alarmWithGroup.alarm.deleteAfterRing
        val keepEnabled = !isOneShot
        val now = timeProvider.nowEpochMillis()
        val zone = timeProvider.zoneId()
        val holidayCountryCode = currentHolidayCountryCode()
        onCancelUpcomingNotification(alarmId)

        database.withTransaction {
            if (shouldDelete) {
                alarmDao.deleteAlarm(alarmId)
            } else {
                alarmDao.clearSnoozeAndSetEnabled(alarmId = alarmId, enabled = keepEnabled)
                if (keepEnabled) {
                    // Guard against sub-second early RTC delivery (e.g. 07:22:59.980 for a 07:23:00
                    // alarm): if the next regular trigger is within the early-fire window, skip past
                    // that exact minute so immediate dismissal cannot re-fire milliseconds later.
                    val clearedAlarm = alarmWithGroup.alarm.copy(
                        snoozedUntilEpochMillis = null,
                        currentSnoozeCount = 0,
                        isEnabled = true,
                    )
                    val next = AlarmTimeCalculator.computeNextRing(
                        alarm = clearedAlarm,
                        group = alarmWithGroup.group,
                        nowEpochMillis = now,
                        zoneId = zone,
                        holidayCountryCode = holidayCountryCode,
                        early = earlyMornings(zone),
                    )
                    if (next != null && next.atEpochMillis - now in 1L..EARLY_DISMISS_GUARD_MS) {
                        alarmDao.setAlarmSkippedUntil(alarmId, next.setForEpochMillis + 1L)
                    }
                }
            }
        }

        if (!keepEnabled) {
            scheduler.cancelAlarm(alarmId)
        }
        scheduler.rescheduleGroup(alarmWithGroup.group.id)
        notifyWidgets()
    }

    override suspend fun addQuickBackupAlarm(groupId: Long, offsetMinutes: Int): Long {
        val safeOffset = offsetMinutes.coerceAtLeast(1)
        val now = timeProvider.nowEpochMillis()
        val targetTime = timeProvider.nowZonedDateTime().plusMinutes(safeOffset.toLong()).toLocalTime()
        val backupAlarm = AlarmItem(
            id = 0L,
            groupId = groupId,
            hour = targetTime.hour,
            minute = targetTime.minute,
            label = "+${safeOffset}m backup",
            isEnabled = true,
            scheduleOverride = RepeatSchedule.ONCE,
            deleteAfterRing = true,
            createdAtEpochMillis = now,
        )
        return upsertAlarm(backupAlarm)
    }

    override suspend fun shiftGroupAlarms(groupId: Long, deltaMinutes: Int) {
        if (deltaMinutes == 0) return
        database.withTransaction {
            val existing = alarmDao.getAlarmsForGroup(groupId)
            if (existing.isEmpty()) return@withTransaction
            val groupSchedule = groupDao.getGroupById(groupId)?.toDomain()?.defaultSchedule
            val shifted = existing.map { entity ->
                val alarm = entity.toDomain()
                val total = alarm.hour * 60 + alarm.minute + deltaMinutes
                val wrapped = Math.floorMod(total, MINUTES_PER_DAY)
                // Friday 23:50 + 30 min is Saturday 00:20, so the weekdays move with it.
                val dayShift = Math.floorDiv(total, MINUTES_PER_DAY).toLong()
                val schedule = (alarm.scheduleOverride ?: groupSchedule)?.let { current ->
                    RepeatSchedule(current.days.map { it.plus(dayShift) }.toSet())
                }
                alarm.copy(
                    hour = wrapped / 60,
                    minute = wrapped % 60,
                    scheduleOverride = when {
                        dayShift == 0L -> alarm.scheduleOverride
                        schedule == groupSchedule -> null
                        else -> schedule
                    },
                    snoozedUntilEpochMillis = null,
                    currentSnoozeCount = 0,
                ).toEntity()
            }
            alarmDao.updateAlarms(shifted)
        }
        scheduler.rescheduleGroup(groupId)
        notifyWidgets()
    }

    override suspend fun pauseGroupUntil(groupId: Long, untilEpochMillis: Long) {
        val alarms = alarmDao.getAlarmsForGroup(groupId)
        database.withTransaction {
            groupDao.setGroupSkippedUntil(groupId, untilEpochMillis)
            alarmDao.clearGroupSnoozes(groupId)
        }
        alarms.forEach { onCancelUpcomingNotification(it.id) }
        scheduler.rescheduleGroup(groupId)
        notifyWidgets()
    }

    override suspend fun dismissUpcomingAlarmEarly(alarmId: Long) {
        onCancelUpcomingNotification(alarmId)
        skipNextAlarm(alarmId)
    }

    override suspend fun applyDirectBootOutcomes() {
        val now = timeProvider.nowEpochMillis()
        for (outcome in directBootStore?.takeOutcomes().orEmpty()) {
            val pending = outcome.untilEpochMillis > now
            when (outcome.action) {
                DirectBootOutcome.Action.DISMISSED -> recordAlarmDismissed(outcome.alarmId)
                DirectBootOutcome.Action.SNOOZED -> if (pending) {
                    recordAlarmSnoozed(outcome.alarmId, outcome.untilEpochMillis, outcome.snoozeCount)
                }
                DirectBootOutcome.Action.SKIPPED_NEXT ->
                    if (pending) dismissUpcomingAlarmEarly(outcome.alarmId) else recordAlarmDismissed(outcome.alarmId)
                DirectBootOutcome.Action.SKIPPED_GROUP -> {
                    recordAlarmDismissed(outcome.alarmId)
                    if (pending) skipRemainingInGroupToday(outcome.groupId)
                }
            }
        }
    }

    override suspend fun updateLastUpdateCheck(epochMillis: Long, dismissedVersion: String?) {
        updateAppSettings { current ->
            current.copy(
                lastUpdateCheckEpochMillis = epochMillis,
                dismissedUpdateVersion = dismissedVersion ?: current.dismissedUpdateVersion,
            )
        }
    }

    override suspend fun updateAppSettings(transform: (AppSettings) -> AppSettings) {
        var shouldRescheduleAll = false
        var autoUpdateCheckChanged = false
        var weatherProviderChanged = false
        val updated = database.withTransaction {
            val current = settingsDao.getSettings()?.toDomain() ?: AppSettings()
            val next = transform(current)
            shouldRescheduleAll =
                current.preAlarmNotificationMinutes != next.preAlarmNotificationMinutes ||
                current.spokenTimeEnabled != next.spokenTimeEnabled ||
                current.holidayCountryCode != next.holidayCountryCode ||
                current.wakeUpCheckMinutes != next.wakeUpCheckMinutes ||
                current.showNextAlarmNotification != next.showNextAlarmNotification ||
                current.use24HourFormat != next.use24HourFormat ||
                current.goodnightCheckEnabled != next.goodnightCheckEnabled ||
                current.eveningHour != next.eveningHour ||
                current.faceDownMode != next.faceDownMode ||
                current.weatherEarlyMinutes != next.weatherEarlyMinutes ||
                (next.weatherEarlyMinutes > 0 && current.weatherBackdropEnabled != next.weatherBackdropEnabled)
            autoUpdateCheckChanged = current.autoUpdateCheckEnabled != next.autoUpdateCheckEnabled
            weatherProviderChanged = current.weatherProvider != next.weatherProvider
            // Before the database tells its observers, who work out ringing times from the mirror.
            directBootStore?.saveRingingSettings(next)
            settingsDao.upsertSettings(next.toEntity())
            next
        }
        if (autoUpdateCheckChanged) {
            onAutoUpdateCheckChanged(updated.autoUpdateCheckEnabled)
        }
        if (weatherProviderChanged) {
            onWeatherProviderChanged()
        }
        if (shouldRescheduleAll) {
            scheduler.rescheduleAll()
            notifyWidgets()
        }
    }

    override suspend fun reorderGroups(orderedGroupIds: List<Long>) {
        if (orderedGroupIds.isEmpty()) return
        database.withTransaction {
            orderedGroupIds.forEachIndexed { index, groupId ->
                groupDao.updateSortOrder(groupId = groupId, sortOrder = index)
            }
        }
        notifyWidgets()
    }

    override suspend fun moveAlarmToGroup(alarmId: Long, targetGroupId: Long) {
        val oldGroupId = database.withTransaction {
            val existing = alarmDao.getAlarmById(alarmId) ?: return@withTransaction null
            if (existing.groupId == targetGroupId) return@withTransaction null
            groupDao.getGroupById(targetGroupId) ?: return@withTransaction null
            alarmDao.moveAlarmToGroup(alarmId = alarmId, targetGroupId = targetGroupId)
            existing.groupId
        } ?: return

        scheduler.rescheduleGroup(oldGroupId)
        scheduler.rescheduleGroup(targetGroupId)
        notifyWidgets()
    }

    override suspend fun addStandaloneAlarm(alarm: AlarmItem): Long {
        val now = timeProvider.nowEpochMillis()
        val (standaloneGroupId, savedAlarmId) = database.withTransaction {
            val existingStandalone = groupDao.getStandaloneGroup()
            val groupId = existingStandalone?.id ?: run {
                val settings = settingsDao.getSettings()?.toDomain() ?: AppSettings()
                groupDao.insertGroup(
                    AlarmGroup(
                        name = STANDALONE_GROUP_NAME,
                        isEnabled = true,
                        defaultSchedule = RepeatSchedule.ONCE,
                        vibrationPattern = settings.defaultVibrationPattern,
                        sunriseMinutes = settings.defaultSunriseMinutes,
                        isStandalone = true,
                        sortOrder = groupDao.nextSortOrder(),
                        createdAtEpochMillis = now,
                    ).toEntity(),
                )
            }
            val savedId = alarmDao.upsertAlarm(
                alarm.copy(
                    id = 0L,
                    groupId = groupId,
                    createdAtEpochMillis = if (alarm.createdAtEpochMillis > 0L) alarm.createdAtEpochMillis else now,
                ).toEntity(),
            )
            groupId to savedId
        }
        scheduler.rescheduleGroup(standaloneGroupId)
        notifyWidgets()
        return savedAlarmId
    }

    /**
     * Fresh installs intentionally start completely empty (0 groups, 0 alarms) like a
     * standard alarm clock. No starter groups or placeholder alarms are pre-seeded.
     */
    override suspend fun seedDefaultDataIfEmpty() = Unit

    private fun earlyMornings(zoneId: java.time.ZoneId): EarlyMornings = directBootStore?.earlyMornings(zoneId) ?: EarlyMornings.NONE

    private suspend fun currentHolidayCountryCode(): String =
        settingsDao.getSettings()?.holidayCountryCode.orEmpty()

    private fun notifyWidgets() {
        runCatching { widgetAndTileUpdater?.notifyStateChanged() }
    }

    private fun GroupWithAlarmsRelation.toDomainWithScheduleMetadata(
        nowEpochMillis: Long,
        zoneId: java.time.ZoneId,
        holidayCountryCode: String,
    ): GroupWithAlarms {
        val domainGroup = group.toDomain()
        val sortedAlarms = alarms
            .map { it.toDomain() }
            .sortedWith(compareBy<AlarmItem> { it.hour }.thenBy { it.minute }.thenBy { it.id })
        val provisional = GroupWithAlarms(
            group = domainGroup,
            alarms = sortedAlarms,
        )
        val remainingTodayIds = AlarmTimeCalculator
            .getRemainingTodayAlarms(provisional, nowEpochMillis, zoneId, holidayCountryCode, earlyMornings(zoneId))
            .map { it.id }
            .toSet()
        val nextTrigger = AlarmTimeCalculator.computeNextGroupTriggerEpochMillis(
            group = domainGroup,
            alarms = sortedAlarms,
            nowEpochMillis = nowEpochMillis,
            zoneId = zoneId,
            holidayCountryCode = holidayCountryCode,
            early = earlyMornings(zoneId),
        )
        return GroupWithAlarms(
            group = domainGroup,
            alarms = sortedAlarms,
            nextTriggerEpochMillis = nextTrigger,
            remainingTodayAlarmIds = remainingTodayIds,
        )
    }

    companion object {
        private const val EARLY_DISMISS_GUARD_MS = 5_000L
        private const val MINUTES_PER_DAY = 24 * 60
        const val STANDALONE_GROUP_NAME = "Quick alarms"
    }
}
