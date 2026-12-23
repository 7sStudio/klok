package com.sevenstudio.klok.ui

import android.content.Intent
import com.sevenstudio.klok.contract.AlarmRepository
import com.sevenstudio.klok.contract.AlarmRingingController
import com.sevenstudio.klok.contract.AlarmScheduler
import com.sevenstudio.klok.contract.AlarmSoundPreviewer
import com.sevenstudio.klok.contract.ReliabilityChecker
import com.sevenstudio.klok.contract.TimeProvider
import com.sevenstudio.klok.contract.UpdateManager
import com.sevenstudio.klok.contract.VibrationPreviewer
import com.sevenstudio.klok.contract.WeatherRepository
import com.sevenstudio.klok.contract.WidgetAndTileUpdater
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.AlarmWithGroup
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.GroupPreset
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.model.LocationWeatherResult
import com.sevenstudio.klok.model.ReleaseInfo
import com.sevenstudio.klok.model.ReliabilityStatus
import com.sevenstudio.klok.model.RingingState
import com.sevenstudio.klok.model.SequenceSpec
import com.sevenstudio.klok.model.UpdateCheckResult
import com.sevenstudio.klok.model.VibrationPattern
import com.sevenstudio.klok.model.WeatherCity
import com.sevenstudio.klok.model.WeatherSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}

class FakeTimeProvider(
    var currentEpochMillis: Long = LocalDateTime.of(2026, 6, 15, 7, 0) // Monday 07:00 UTC
        .atZone(ZoneId.of("UTC"))
        .toInstant()
        .toEpochMilli(),
    var currentZoneId: ZoneId = ZoneId.of("UTC"),
) : TimeProvider {
    override fun nowEpochMillis(): Long = currentEpochMillis
    override fun zoneId(): ZoneId = currentZoneId
}

class FakeAlarmScheduler : AlarmScheduler {
    override suspend fun rescheduleAll() = Unit
    override suspend fun rescheduleGroup(groupId: Long) = Unit
    override suspend fun scheduleAlarm(alarmWithGroup: AlarmWithGroup): Long? = null
    override fun cancelAlarm(alarmId: Long) = Unit

    override fun computeNextTriggerEpochMillis(
        alarm: AlarmItem,
        group: AlarmGroup,
        nowEpochMillis: Long,
        zoneId: ZoneId,
    ): Long? {
        if (!group.isEnabled || !alarm.isEnabled) return null
        val effectiveSkip = listOfNotNull(group.skippedUntilEpochMillis, alarm.skippedUntilEpochMillis).maxOrNull()
        val floorMillis = maxOf(nowEpochMillis, effectiveSkip ?: 0L)
        val floorZdt = Instant.ofEpochMilli(floorMillis).atZone(zoneId)
        val candidateToday = floorZdt.toLocalDate().atTime(alarm.localTime).atZone(zoneId).toInstant().toEpochMilli()
        return if (candidateToday > floorMillis) {
            candidateToday
        } else {
            floorZdt.toLocalDate().plusDays(1).atTime(alarm.localTime).atZone(zoneId).toInstant().toEpochMilli()
        }
    }

    override fun getRemainingTodayAlarms(
        groupWithAlarms: GroupWithAlarms,
        nowEpochMillis: Long,
        zoneId: ZoneId,
    ): List<AlarmItem> {
        if (!groupWithAlarms.group.isEnabled || groupWithAlarms.group.isSkippedAt(nowEpochMillis)) {
            return emptyList()
        }
        val today = Instant.ofEpochMilli(nowEpochMillis).atZone(zoneId).toLocalDate()
        return groupWithAlarms.alarms.filter { alarm ->
            if (!alarm.isEnabled || alarm.isSkippedAt(nowEpochMillis)) return@filter false
            val next = computeNextTriggerEpochMillis(alarm, groupWithAlarms.group, nowEpochMillis, zoneId)
                ?: return@filter false
            Instant.ofEpochMilli(next).atZone(zoneId).toLocalDate() == today
        }
    }
}

class FakeAlarmRepository(
    private val timeProvider: FakeTimeProvider = FakeTimeProvider(),
    private val scheduler: FakeAlarmScheduler = FakeAlarmScheduler(),
) : AlarmRepository {

    private var nextGroupId = 1L
    private var nextAlarmId = 1L

    private val groupsMap = linkedMapOf<Long, AlarmGroup>()
    private val alarmsMap = linkedMapOf<Long, AlarmItem>()

    private val groupsFlow = MutableStateFlow<List<GroupWithAlarms>>(emptyList())
    private val settingsFlow = MutableStateFlow(AppSettings())

    var lastReorderedGroupIds: List<Long> = emptyList()
    var moveAlarmCallCount: Int = 0
    var lastMovedAlarmId: Long? = null
    var lastMoveTargetGroupId: Long? = null

    private fun emitSnapshot() {
        val now = timeProvider.nowEpochMillis()
        val zone = timeProvider.zoneId()
        val snapshot = groupsMap.values.sortedBy { it.sortOrder }.map { group ->
            val groupAlarms = alarmsMap.values
                .filter { it.groupId == group.id }
                .sortedBy { it.totalMinutesOfDay }
            val tempGwa = GroupWithAlarms(group = group, alarms = groupAlarms)
            val remainingIds = scheduler.getRemainingTodayAlarms(tempGwa, now, zone).map { it.id }.toSet()
            val nextTrigger = if (group.isEnabled) {
                groupAlarms.mapNotNull { alarm ->
                    scheduler.computeNextTriggerEpochMillis(alarm, group, now, zone)
                }.minOrNull()
            } else {
                null
            }
            GroupWithAlarms(
                group = group,
                alarms = groupAlarms,
                nextTriggerEpochMillis = nextTrigger,
                remainingTodayAlarmIds = remainingIds,
            )
        }
        groupsFlow.value = snapshot
    }

    override fun observeGroupsWithAlarms(): Flow<List<GroupWithAlarms>> = groupsFlow.asStateFlow()

    override fun observeGroupWithAlarms(groupId: Long): Flow<GroupWithAlarms?> =
        groupsFlow.map { list -> list.firstOrNull { it.group.id == groupId } }

    override fun observeNextUpcomingAlarm(): Flow<AlarmWithGroup?> = groupsFlow.map { list ->
        val now = timeProvider.nowEpochMillis()
        val zone = timeProvider.zoneId()
        list.asSequence()
            .filter { it.group.isEnabled }
            .flatMap { gwa ->
                gwa.alarms.asSequence()
                    .filter { it.isEnabled }
                    .mapNotNull { alarm ->
                        val trigger = scheduler.computeNextTriggerEpochMillis(alarm, gwa.group, now, zone)
                            ?: return@mapNotNull null
                        AlarmWithGroup(alarm = alarm, group = gwa.group, nextTriggerEpochMillis = trigger)
                    }
            }
            .minByOrNull { it.nextTriggerEpochMillis ?: Long.MAX_VALUE }
    }

    override fun observeAppSettings(): Flow<AppSettings> = settingsFlow.asStateFlow()

    override suspend fun getAllGroupsWithAlarms(): List<GroupWithAlarms> = groupsFlow.value

    override suspend fun getGroupWithAlarms(groupId: Long): GroupWithAlarms? =
        groupsFlow.value.firstOrNull { it.group.id == groupId }

    override suspend fun getAlarmWithGroup(alarmId: Long): AlarmWithGroup? {
        val alarm = alarmsMap[alarmId] ?: return null
        val group = groupsMap[alarm.groupId] ?: return null
        return AlarmWithGroup(alarm = alarm, group = group)
    }

    override suspend fun createGroup(group: AlarmGroup, initialAlarms: List<AlarmItem>): Long {
        val id = nextGroupId++
        val savedGroup = group.copy(id = id)
        groupsMap[id] = savedGroup
        initialAlarms.forEach { alarm ->
            val alarmId = nextAlarmId++
            alarmsMap[alarmId] = alarm.copy(id = alarmId, groupId = id)
        }
        emitSnapshot()
        return id
    }

    override suspend fun createGroupFromPreset(preset: GroupPreset): Long {
        val group = AlarmGroup(
            name = preset.displayName,
            color = preset.color,
            icon = preset.icon,
            defaultSchedule = preset.schedule,
        )
        val alarms = preset.times.map { t ->
            AlarmItem(groupId = 0L, hour = t.hour, minute = t.minute)
        }
        return createGroup(group, alarms)
    }

    override suspend fun updateGroup(group: AlarmGroup) {
        groupsMap[group.id] = group
        emitSnapshot()
    }

    override suspend fun deleteGroup(groupId: Long) {
        groupsMap.remove(groupId)
        alarmsMap.entries.removeAll { it.value.groupId == groupId }
        emitSnapshot()
    }

    override suspend fun duplicateGroup(groupId: Long, newName: String): Long {
        val existing = getGroupWithAlarms(groupId) ?: return -1L
        return createGroup(
            group = existing.group.copy(id = 0L, name = newName, skippedUntilEpochMillis = null),
            initialAlarms = existing.alarms.map { it.copy(id = 0L, groupId = 0L) },
        )
    }

    override suspend fun setGroupEnabled(groupId: Long, enabled: Boolean) {
        val group = groupsMap[groupId] ?: return
        groupsMap[groupId] = group.copy(
            isEnabled = enabled,
            skippedUntilEpochMillis = if (enabled) null else group.skippedUntilEpochMillis,
        )
        emitSnapshot()
    }

    override suspend fun upsertAlarm(alarm: AlarmItem): Long {
        val id = if (alarm.id > 0L) alarm.id else nextAlarmId++
        alarmsMap[id] = alarm.copy(id = id)
        emitSnapshot()
        return id
    }

    override suspend fun addAlarmSequence(groupId: Long, spec: SequenceSpec): List<Long> {
        val ids = mutableListOf<Long>()
        spec.expandTimes().forEachIndexed { index, time ->
            val label = if (spec.labelPrefix.isBlank()) "" else "${spec.labelPrefix} ${index + 1}"
            val id = nextAlarmId++
            alarmsMap[id] = AlarmItem(
                id = id,
                groupId = groupId,
                hour = time.hour,
                minute = time.minute,
                label = label,
            )
            ids += id
        }
        emitSnapshot()
        return ids
    }

    override suspend fun deleteAlarm(alarmId: Long) {
        alarmsMap.remove(alarmId)
        emitSnapshot()
    }

    override suspend fun setAlarmEnabled(alarmId: Long, enabled: Boolean) {
        val alarm = alarmsMap[alarmId] ?: return
        alarmsMap[alarmId] = alarm.copy(isEnabled = enabled)
        emitSnapshot()
    }

    override suspend fun skipRemainingInGroupToday(groupId: Long): Int {
        val gwa = getGroupWithAlarms(groupId) ?: return 0
        val count = gwa.remainingTodayCount
        val endOfToday = timeProvider.nowZonedDateTime()
            .toLocalDate()
            .plusDays(1)
            .atStartOfDay(timeProvider.zoneId())
            .toInstant()
            .toEpochMilli()
        groupsMap[groupId] = gwa.group.copy(skippedUntilEpochMillis = endOfToday)
        emitSnapshot()
        return count
    }

    override suspend fun clearGroupSkip(groupId: Long) {
        val group = groupsMap[groupId] ?: return
        groupsMap[groupId] = group.copy(skippedUntilEpochMillis = null)
        emitSnapshot()
    }

    override suspend fun skipNextAlarm(alarmId: Long) {
        val alarm = alarmsMap[alarmId] ?: return
        val group = groupsMap[alarm.groupId] ?: return
        val next = scheduler.computeNextTriggerEpochMillis(
            alarm,
            group,
            timeProvider.nowEpochMillis(),
            timeProvider.zoneId(),
        ) ?: return
        alarmsMap[alarmId] = alarm.copy(skippedUntilEpochMillis = next + 60_000L)
        emitSnapshot()
    }

    override suspend fun clearAlarmSkip(alarmId: Long) {
        val alarm = alarmsMap[alarmId] ?: return
        alarmsMap[alarmId] = alarm.copy(skippedUntilEpochMillis = null)
        emitSnapshot()
    }

    override suspend fun recordAlarmSnoozed(alarmId: Long, snoozedUntilEpochMillis: Long, newSnoozeCount: Int) {
        val alarm = alarmsMap[alarmId] ?: return
        alarmsMap[alarmId] = alarm.copy(
            snoozedUntilEpochMillis = snoozedUntilEpochMillis,
            currentSnoozeCount = newSnoozeCount,
        )
        emitSnapshot()
    }

    override suspend fun recordAlarmDismissed(alarmId: Long) {
        val alarm = alarmsMap[alarmId] ?: return
        alarmsMap[alarmId] = alarm.copy(snoozedUntilEpochMillis = null, currentSnoozeCount = 0)
        emitSnapshot()
    }

    override suspend fun addQuickBackupAlarm(groupId: Long, offsetMinutes: Int): Long {
        val t = timeProvider.nowZonedDateTime().toLocalTime().plusMinutes(offsetMinutes.toLong())
        return upsertAlarm(AlarmItem(groupId = groupId, hour = t.hour, minute = t.minute, label = "Backup"))
    }

    override suspend fun shiftGroupAlarms(groupId: Long, deltaMinutes: Int) {
        alarmsMap.values
            .filter { it.groupId == groupId }
            .forEach { alarm ->
                val shifted = ((alarm.totalMinutesOfDay + deltaMinutes) % 1440 + 1440) % 1440
                alarmsMap[alarm.id] = alarm.copy(
                    hour = shifted / 60,
                    minute = shifted % 60,
                )
            }
        emitSnapshot()
    }

    override suspend fun pauseGroupUntil(groupId: Long, untilEpochMillis: Long) {
        val group = groupsMap[groupId] ?: return
        groupsMap[groupId] = group.copy(skippedUntilEpochMillis = untilEpochMillis)
        emitSnapshot()
    }

    override suspend fun dismissUpcomingAlarmEarly(alarmId: Long) {
        skipNextAlarm(alarmId)
    }

    override suspend fun updateLastUpdateCheck(epochMillis: Long, dismissedVersion: String?) {
        settingsFlow.value = settingsFlow.value.copy(
            lastUpdateCheckEpochMillis = epochMillis,
            dismissedUpdateVersion = dismissedVersion ?: settingsFlow.value.dismissedUpdateVersion,
        )
    }

    override suspend fun reorderGroups(orderedGroupIds: List<Long>) {
        lastReorderedGroupIds = orderedGroupIds
        orderedGroupIds.forEachIndexed { index, groupId ->
            val group = groupsMap[groupId] ?: return@forEachIndexed
            groupsMap[groupId] = group.copy(sortOrder = index)
        }
        emitSnapshot()
    }

    override suspend fun moveAlarmToGroup(alarmId: Long, targetGroupId: Long) {
        moveAlarmCallCount++
        lastMovedAlarmId = alarmId
        lastMoveTargetGroupId = targetGroupId
        val alarm = alarmsMap[alarmId] ?: return
        alarmsMap[alarmId] = alarm.copy(groupId = targetGroupId)
        emitSnapshot()
    }

    override suspend fun addStandaloneAlarm(alarm: AlarmItem): Long {
        val groupId = groupsMap.values.firstOrNull { it.isStandalone }?.id
            ?: createGroup(AlarmGroup(name = "Quick alarms", isStandalone = true))
        return upsertAlarm(alarm.copy(groupId = groupId))
    }

    override suspend fun updateAppSettings(transform: (AppSettings) -> AppSettings) {
        settingsFlow.value = transform(settingsFlow.value)
    }

    override suspend fun seedDefaultDataIfEmpty() = Unit
}

class FakeAlarmRingingController : AlarmRingingController {
    private val _ringingState = MutableStateFlow<RingingState>(RingingState.Idle)
    override val ringingState: StateFlow<RingingState> = _ringingState.asStateFlow()

    var lastTestAlarmGroupId: Long? = null
    var testAlarmTriggeredCount: Int = 0
    var dismissCount: Int = 0
    var snoozeCount: Int = 0
    var lastSnoozeCustomMinutes: Int? = null
    var awakeSkipCount: Int = 0

    override fun startRinging(payload: AlarmTriggerPayload) {
        _ringingState.value = RingingState.Ringing(
            payload = payload,
            startedAtEpochMillis = payload.triggerEpochMillis,
        )
    }

    override fun dismissCurrentAlarm() {
        dismissCount++
        _ringingState.value = RingingState.Idle
    }

    override fun snoozeCurrentAlarm(customMinutes: Int?) {
        snoozeCount++
        lastSnoozeCustomMinutes = customMinutes
        _ringingState.value = RingingState.Idle
    }

    override fun awakeSkipRemainingInGroup() {
        awakeSkipCount++
        _ringingState.value = RingingState.Idle
    }

    override fun triggerTestAlarm(groupId: Long?) {
        testAlarmTriggeredCount++
        lastTestAlarmGroupId = groupId
    }
}

class FakeReliabilityChecker(
    initialStatus: ReliabilityStatus = ReliabilityStatus(),
) : ReliabilityChecker {
    private val statusFlow = MutableStateFlow(initialStatus)
    var refreshCount: Int = 0

    fun setStatus(status: ReliabilityStatus) {
        statusFlow.value = status
    }

    override fun observeStatus(): Flow<ReliabilityStatus> = statusFlow.asStateFlow()
    override fun getCurrentStatus(): ReliabilityStatus = statusFlow.value
    override fun refresh() {
        refreshCount++
    }

    override fun exactAlarmSettingsIntent(): Intent = Intent("test.exact")
    override fun fullScreenIntentSettingsIntent(): Intent = Intent("test.fsi")
    override fun notificationSettingsIntent(): Intent = Intent("test.notif")
    override fun dismissTotalSilenceOffer() {
        statusFlow.value = statusFlow.value.copy(totalSilenceOfferDismissed = true)
    }

    override fun appInfoIntent(): Intent = Intent("test.appinfo")
    override fun totalSilenceSettingsIntent(): Intent = Intent("test.silence")
    override fun batteryOptimizationSettingsIntent(): Intent = Intent("test.battery")
    override fun soundSettingsIntent(): Intent = Intent("test.sound")
}

class FakeUpdateManager(
    var nextCheckResult: UpdateCheckResult = UpdateCheckResult.UpToDate,
    var installPermissionGranted: Boolean = true,
) : UpdateManager {
    var checkCount: Int = 0
    var downloadCount: Int = 0
    var installLaunchCount: Int = 0

    override suspend fun checkForUpdate(repoSlug: String, currentVersionName: String): UpdateCheckResult {
        checkCount++
        return nextCheckResult
    }

    override suspend fun downloadUpdate(release: ReleaseInfo, onProgress: (Int?) -> Unit): File {
        downloadCount++
        onProgress(50)
        onProgress(100)
        return File("/tmp/klok-update.apk")
    }

    override fun canInstall(): Boolean = installPermissionGranted
    override fun requestInstallPermissionIntent(): Intent = Intent("test.install_perm")
    override fun installUpdateIntent(apkFile: File): Intent = Intent("test.install_apk")
    override fun launchInstall(apkFile: File): Boolean {
        installLaunchCount++
        return true
    }

    override fun isCheckDue(lastCheckEpochMillis: Long, nowEpochMillis: Long): Boolean =
        lastCheckEpochMillis == 0L || nowEpochMillis - lastCheckEpochMillis >= 3_600_000L
}

class FakeAlarmSoundPreviewer : AlarmSoundPreviewer {
    private val _isPreviewing = MutableStateFlow(false)
    override val isPreviewing: StateFlow<Boolean> = _isPreviewing.asStateFlow()
    var lastSoundUri: String? = null
    var lastProgressiveEnabled: Boolean? = null
    var lastStartPercent: Int? = null
    var lastMaxPercent: Int? = null
    var startCount: Int = 0
    var stopCount: Int = 0

    override fun startPreview(
        soundUri: String?,
        progressiveEnabled: Boolean,
        startPercent: Int,
        maxPercent: Int,
    ) {
        startCount++
        lastSoundUri = soundUri
        lastProgressiveEnabled = progressiveEnabled
        lastStartPercent = startPercent
        lastMaxPercent = maxPercent
        _isPreviewing.value = true
    }

    override fun stopPreview() {
        stopCount++
        _isPreviewing.value = false
    }
}

class FakeWidgetAndTileUpdater : WidgetAndTileUpdater {
    var notifyCount: Int = 0
    override fun notifyStateChanged() {
        notifyCount++
    }
}

class FakeWeatherRepository(
    initialWeather: WeatherSnapshot? = null,
) : WeatherRepository {
    private val _currentWeather = MutableStateFlow(initialWeather)
    override val currentWeather: StateFlow<WeatherSnapshot?> = _currentWeather.asStateFlow()

    var searchResults: List<WeatherCity> = emptyList()
    var lastSelectedCity: WeatherCity? = null
    var currentLocationCity: WeatherCity? = null
    var currentLocationResult: LocationWeatherResult? = null
    var refreshCount: Int = 0
    var currentLocationRefreshCount: Int = 0

    fun setWeather(snapshot: WeatherSnapshot?) {
        _currentWeather.value = snapshot
    }

    override suspend fun searchCities(query: String): List<WeatherCity> = searchResults

    override suspend fun refreshWeather(force: Boolean): WeatherSnapshot? {
        refreshCount++
        return _currentWeather.value
    }

    override suspend fun setCity(city: WeatherCity?) {
        lastSelectedCity = city
        if (city == null) {
            _currentWeather.value = null
        }
    }

    override suspend fun refreshWithCurrentLocation(): LocationWeatherResult {
        currentLocationRefreshCount++
        val explicit = currentLocationResult
        if (explicit != null) {
            if (explicit is LocationWeatherResult.Success) {
                lastSelectedCity = explicit.city
            }
            return explicit
        }
        val resolved = currentLocationCity
        if (resolved != null) {
            lastSelectedCity = resolved
            return LocationWeatherResult.Success(resolved, _currentWeather.value)
        }
        return LocationWeatherResult.FixUnavailable
    }
}

class FakeVibrationPreviewer : VibrationPreviewer {
    var lastPattern: VibrationPattern? = null
    var previewCount: Int = 0
    var cancelCount: Int = 0

    override fun preview(pattern: VibrationPattern) {
        previewCount++
        lastPattern = pattern
    }

    override fun cancel() {
        cancelCount++
    }
}
