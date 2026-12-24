package com.sevenstudio.klok.ui.home

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.sevenstudio.klok.AppContainer
import com.sevenstudio.klok.contract.AlarmRepository
import com.sevenstudio.klok.contract.AlarmRingingController
import com.sevenstudio.klok.contract.AlarmScheduler
import com.sevenstudio.klok.contract.AlarmSoundPreviewer
import com.sevenstudio.klok.contract.ReliabilityChecker
import com.sevenstudio.klok.contract.TimeProvider
import com.sevenstudio.klok.contract.VibrationPreviewer
import com.sevenstudio.klok.contract.WeatherRepository
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AlarmWithGroup
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.GroupPreset
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.model.ReliabilityStatus
import com.sevenstudio.klok.model.RingingState
import com.sevenstudio.klok.model.WeatherSnapshot
import com.sevenstudio.klok.ui.common.TimeFormatting
import java.time.LocalTime
import java.time.ZoneId
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val groups: List<GroupWithAlarms> = emptyList(),
    val allRegularGroups: List<GroupWithAlarms> = emptyList(),
    val standaloneGroup: GroupWithAlarms? = null,
    val standaloneAlarms: List<AlarmItem> = emptyList(),
    val allGroupsCount: Int = 0,
    val totalStandaloneAlarmsCount: Int = 0,
    val activeArmedGroupsCount: Int = 0,
    val activeStandaloneAlarmsCount: Int = 0,
    val nextAlarm: AlarmWithGroup? = null,
    val awakeCandidateGroup: GroupWithAlarms? = null,
    val ringingState: RingingState = RingingState.Idle,
    val reliabilityStatus: ReliabilityStatus = ReliabilityStatus(),
    val settings: AppSettings = AppSettings(),
    val expandedGroupIds: Set<Long> = emptySet(),
    val nowEpochMillis: Long = System.currentTimeMillis(),
    val zoneId: ZoneId = ZoneId.systemDefault(),
    val searchQuery: String = "",
    val isSearchVisible: Boolean = false,
    val weatherSnapshot: WeatherSnapshot? = null,
    /** Everything known about the coming hours, to show the sky at the next alarm. */
    val forecast: WeatherSnapshot? = null,
    val isLoaded: Boolean = false,
) {
    val hasAnyContent: Boolean get() = allGroupsCount > 0 || totalStandaloneAlarmsCount > 0
    val hasAnyArmedAlarms: Boolean get() = activeArmedGroupsCount > 0 || activeStandaloneAlarmsCount > 0
}

sealed interface HomeSnackbarAction {
    data class UndoSkipGroup(val groupId: Long) : HomeSnackbarAction
    data class UndoSkipAlarm(val alarmId: Long) : HomeSnackbarAction
    /** @param order the ids of all groups as they stood on the page. */
    data class UndoDeleteGroup(val deleted: GroupWithAlarms, val order: List<Long> = emptyList()) : HomeSnackbarAction
    data class UndoDeleteAlarm(val deleted: AlarmItem, val isStandalone: Boolean = false) : HomeSnackbarAction
    data class UndoTimeChange(val before: AlarmItem) : HomeSnackbarAction
    data class UndoShiftGroup(val groupId: Long, val reverseDeltaMinutes: Int) : HomeSnackbarAction
}

data class HomeSnackbarEvent(
    val message: String,
    val actionLabel: String? = null,
    val action: HomeSnackbarAction? = null,
)

class HomeViewModel(
    private val repository: AlarmRepository,
    private val scheduler: AlarmScheduler,
    private val ringingController: AlarmRingingController,
    private val reliabilityChecker: ReliabilityChecker,
    private val timeProvider: TimeProvider,
    val soundPreviewer: AlarmSoundPreviewer? = null,
    private val enableMinuteTicker: Boolean = true,
    val vibrationPreviewer: VibrationPreviewer? = null,
    private val weatherRepository: WeatherRepository? = null,
    /** Where alarms are written and worked out: setting one takes several calls to Android, and none is the page's business. */
    private val background: CoroutineContext = EmptyCoroutineContext,
) : ViewModel() {

    private val expandedGroupIds = MutableStateFlow<Set<Long>>(emptySet())
    private var hasAutoExpandedInitial = false
    private val searchQuery = MutableStateFlow("")
    private val isSearchVisible = MutableStateFlow(false)
    private val manualClockPulse = MutableStateFlow(0L)

    private val _snackbarEvents = MutableSharedFlow<HomeSnackbarEvent>(extraBufferCapacity = 6)
    val snackbarEvents: SharedFlow<HomeSnackbarEvent> = _snackbarEvents.asSharedFlow()

    /**
     * Lifecycle-scoped minute-aligned clock ticker:
     * Sleeps precisely until the next :00 second boundary and stops automatically when backgrounded
     * via SharingStarted.WhileSubscribed(5_000L).
     */
    private val minuteAlignedTickerFlow: Flow<Long> = flow {
        emit(timeProvider.nowEpochMillis())
        if (!enableMinuteTicker) return@flow
        while (true) {
            val now = timeProvider.nowEpochMillis()
            val millisUntilNextMinute = 60_000L - (now % 60_000L)
            delay(millisUntilNextMinute.coerceIn(1_000L, 60_000L))
            emit(timeProvider.nowEpochMillis())
        }
    }

    private val clockNowMillisFlow: Flow<Long> = combine(
        minuteAlignedTickerFlow,
        manualClockPulse,
    ) { _, _ ->
        timeProvider.nowEpochMillis()
    }

    private val weatherFlow: Flow<WeatherSnapshot?> =
        weatherRepository?.currentWeather ?: flowOf(null)

    /** Switches that have been flipped but not yet written: the page shows them at once. */
    private val flips = MutableStateFlow(Flips())

    private data class Flip(val isOn: Boolean, val writes: Int)

    private data class Flips(val groups: Map<Long, Flip> = emptyMap(), val alarms: Map<Long, Flip> = emptyMap()) {
        fun on(all: List<GroupWithAlarms>): List<GroupWithAlarms> {
            if (groups.isEmpty() && alarms.isEmpty()) return all
            return all.map { board ->
                val flip = groups[board.group.id]?.takeIf { it.isOn != board.group.isEnabled }
                // As the repository does it: switching on ends a pause, switching off a snooze.
                val group = when (flip?.isOn) {
                    null -> board.group
                    true -> board.group.copy(isEnabled = true, skippedUntilEpochMillis = null)
                    false -> board.group.copy(isEnabled = false)
                }
                board.copy(
                    group = group,
                    alarms = board.alarms.map { alarm ->
                        val own = alarms[alarm.id]?.takeIf { it.isOn != alarm.isEnabled }
                        when {
                            own?.isOn == true -> alarm.copy(isEnabled = true, skippedUntilEpochMillis = null)
                            own?.isOn == false -> alarm.copy(isEnabled = false, snoozedUntilEpochMillis = null)
                            flip?.isOn == false -> alarm.copy(snoozedUntilEpochMillis = null)
                            else -> alarm
                        }
                    },
                )
            }
        }

        /** Without those that [all] already says. */
        fun without(all: List<GroupWithAlarms>): Flips {
            if (groups.isEmpty() && alarms.isEmpty()) return this
            val isOn = all.associate { it.group.id to it.group.isEnabled }
            val rings = all.flatMap { it.alarms }.associate { it.id to it.isEnabled }
            return Flips(
                groups.filterNot { (id, flip) -> flip.writes <= 0 && isOn[id].let { it == null || it == flip.isOn } },
                alarms.filterNot { (id, flip) -> flip.writes <= 0 && rings[id].let { it == null || it == flip.isOn } },
            )
        }
    }

    private fun Map<Long, Flip>.flipped(id: Long, isOn: Boolean) = this + (id to Flip(isOn, (this[id]?.writes ?: 0) + 1))
    private fun Map<Long, Flip>.written(id: Long, failed: Boolean) =
        this[id]?.let { if (failed) this - id else this + (id to it.copy(writes = it.writes - 1)) } ?: this

    // Single Room subscription (avoids opening a redundant duplicate observeNextUpcomingAlarm observer)
    private val baseDataFlow = combine(
        combine(repository.observeGroupsWithAlarms(), flips) { groups, now ->
            flips.update { it.without(groups) }
            now.on(groups)
        },
        repository.observeAppSettings(),
        reliabilityChecker.observeStatus(),
        ringingController.ringingState,
        weatherFlow,
    ) { groups, settings, reliability, ringing, weather ->
        BaseHomeData(
            groups = groups,
            settings = settings,
            reliability = reliability,
            ringing = ringing,
            weather = weather,
        )
    }

    private val uiInteractionFlow = combine(
        expandedGroupIds,
        searchQuery,
        isSearchVisible,
        clockNowMillisFlow,
    ) { expanded, query, searchVisible, nowMillis ->
        UiInteractionState(
            expandedIds = expanded,
            searchQuery = query,
            isSearchVisible = searchVisible,
            nowEpochMillis = nowMillis,
        )
    }

    val uiState: StateFlow<HomeUiState> = combine(
        baseDataFlow,
        uiInteractionFlow,
    ) { base, interaction ->
        val now = interaction.nowEpochMillis
        val zoneId = timeProvider.zoneId()

        // Enrich groups with live remainingTodayAlarmIds & nextTrigger
        val enrichedGroups = base.groups.map { gwa ->
            val liveRemainingIds = if (!gwa.group.isEnabled || gwa.group.isSkippedAt(now)) {
                emptySet()
            } else {
                scheduler.getRemainingTodayAlarms(gwa, now, zoneId).map { it.id }.toSet()
            }
            val liveNextTrigger = if (gwa.group.isEnabled) {
                gwa.alarms
                    .asSequence()
                    .filter { it.isEnabled }
                    .mapNotNull { alarm ->
                        scheduler.computeNextTriggerEpochMillis(alarm, gwa.group, now, zoneId)
                    }
                    .minOrNull()
            } else {
                null
            }
            gwa.copy(
                nextTriggerEpochMillis = liveNextTrigger,
                remainingTodayAlarmIds = liveRemainingIds,
            )
        }

        val regularGroups = enrichedGroups.filter { !it.group.isStandalone }
        val standaloneGroup = enrichedGroups.firstOrNull { it.group.isStandalone }

        // Auto-expand the first active regular group (or first regular group) once on initial load
        val effectiveExpanded = if (!hasAutoExpandedInitial && regularGroups.isNotEmpty()) {
            hasAutoExpandedInitial = true
            val firstGroupId = (regularGroups.firstOrNull { it.group.isEnabled } ?: regularGroups.first()).group.id
            val initialSet = setOf(firstGroupId)
            expandedGroupIds.value = initialSet
            initialSet
        } else {
            interaction.expandedIds
        }

        val query = interaction.searchQuery.trim()
        val filteredGroups = if (query.isBlank()) {
            regularGroups
        } else {
            regularGroups.filter { gwa ->
                gwa.group.name.contains(query, ignoreCase = true) ||
                    gwa.alarms.any { it.label.contains(query, ignoreCase = true) }
            }
        }

        val filteredStandaloneAlarms = if (standaloneGroup == null) {
            emptyList()
        } else if (query.isBlank()) {
            standaloneGroup.alarms
        } else {
            standaloneGroup.alarms.filter { alarm ->
                alarm.label.contains(query, ignoreCase = true) ||
                    "Quick alarms".contains(query, ignoreCase = true)
            }
        }

        // Derive next upcoming alarm from the single enriched stream (includes both groups & quick alarms)
        val resolvedNextAlarm = computeNextUpcoming(enrichedGroups, now, zoneId)

        val nextAlarmGroup = resolvedNextAlarm?.let { next ->
            regularGroups.firstOrNull { it.group.id == next.group.id && it.hasUpcomingToday }
        }
        val awakeCandidate = nextAlarmGroup ?: regularGroups
            .filter { it.hasUpcomingToday }
            .minByOrNull { it.nextTriggerEpochMillis ?: Long.MAX_VALUE }

        val armedCount = regularGroups.count { it.group.isEnabled && it.enabledAlarmCount > 0 }
        val armedStandaloneCount = standaloneGroup?.takeIf { it.group.isEnabled }?.enabledAlarmCount ?: 0

        HomeUiState(
            groups = filteredGroups,
            allRegularGroups = regularGroups,
            standaloneGroup = standaloneGroup,
            standaloneAlarms = filteredStandaloneAlarms,
            allGroupsCount = regularGroups.size,
            totalStandaloneAlarmsCount = standaloneGroup?.alarms?.size ?: 0,
            activeArmedGroupsCount = armedCount,
            activeStandaloneAlarmsCount = armedStandaloneCount,
            nextAlarm = resolvedNextAlarm,
            awakeCandidateGroup = awakeCandidate,
            ringingState = base.ringing,
            reliabilityStatus = base.reliability,
            settings = base.settings,
            expandedGroupIds = effectiveExpanded,
            nowEpochMillis = now,
            zoneId = zoneId,
            searchQuery = interaction.searchQuery,
            isSearchVisible = interaction.isSearchVisible,
            weatherSnapshot = if (base.settings.weatherBackdropEnabled) base.weather?.at(now) else null,
            forecast = base.weather.takeIf { base.settings.weatherBackdropEnabled },
            isLoaded = true,
        )
    // Rings, countdowns and holidays of every alarm: nothing for the thread that draws the page.
    }.flowOn(background).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HomeUiState(
            nowEpochMillis = timeProvider.nowEpochMillis(),
            zoneId = timeProvider.zoneId(),
        ),
    )

    private fun triggerClockRefresh() {
        manualClockPulse.update { it + 1L }
    }

    fun currentLocalTime(): LocalTime = timeProvider.nowZonedDateTime().toLocalTime()

    fun refreshClockAndReliability() {
        triggerClockRefresh()
        reliabilityChecker.refresh()
    }

    fun totalSilenceSettingsIntent(): Intent = reliabilityChecker.totalSilenceSettingsIntent()

    fun appInfoIntent(): Intent = reliabilityChecker.appInfoIntent()

    fun dismissTotalSilenceOffer() = reliabilityChecker.dismissTotalSilenceOffer()

    fun toggleGroupExpanded(groupId: Long) {
        hasAutoExpandedInitial = true
        expandedGroupIds.update { current ->
            if (groupId in current) current - groupId else current + groupId
        }
    }

    fun toggleSearch() {
        isSearchVisible.update { visible ->
            if (visible) {
                searchQuery.value = ""
            }
            !visible
        }
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun setGroupEnabled(groupId: Long, enabled: Boolean, use24Hour: Boolean = false) {
        flips.update { it.copy(groups = it.groups.flipped(groupId, enabled)) }
        viewModelScope.launch(background) {
            var failed = true
            try {
                repository.setGroupEnabled(groupId, enabled)
                failed = false
            } finally {
                flips.update { it.copy(groups = it.groups.written(groupId, failed)) }
            }
            triggerClockRefresh()
            if (enabled) {
                val updated = repository.getGroupWithAlarms(groupId)
                if (updated != null) {
                    val now = timeProvider.nowEpochMillis()
                    val zone = timeProvider.zoneId()
                    val nextTrigger = updated.alarms
                        .asSequence()
                        .filter { it.isEnabled }
                        .mapNotNull { alarm ->
                            scheduler.computeNextTriggerEpochMillis(alarm, updated.group, now, zone)
                        }
                        .minOrNull()
                    val message = if (nextTrigger != null) {
                        val countdown = TimeFormatting.formatCountdown(nextTrigger, now)
                        val relTime = TimeFormatting.formatRelativeDayAndTime(nextTrigger, now, zone, use24Hour)
                        "${updated.group.name} armed \u00B7 Next $countdown ($relTime)"
                    } else {
                        "${updated.group.name} on \u00B7 Enable an alarm"
                    }
                    _snackbarEvents.tryEmit(HomeSnackbarEvent(message = message))
                }
            }
        }
    }

    fun setAlarmEnabled(alarmId: Long, enabled: Boolean) {
        flips.update { it.copy(alarms = it.alarms.flipped(alarmId, enabled)) }
        viewModelScope.launch(background) {
            var failed = true
            try {
                repository.setAlarmEnabled(alarmId, enabled)
                failed = false
            } finally {
                flips.update { it.copy(alarms = it.alarms.written(alarmId, failed)) }
            }
            triggerClockRefresh()
        }
    }

    fun saveAlarm(alarm: AlarmItem, previousGroupId: Long? = null) {
        viewModelScope.launch(background) {
            if (alarm.id > 0L && previousGroupId != null && alarm.groupId != previousGroupId) {
                repository.moveAlarmToGroup(alarm.id, alarm.groupId)
            }
            repository.upsertAlarm(alarm)
            val isStandaloneTarget = uiState.value.standaloneGroup?.group?.id == alarm.groupId
            if (!isStandaloneTarget && alarm.groupId > 0L) {
                expandedGroupIds.update { it + alarm.groupId }
            }
            triggerClockRefresh()
        }
    }

    /** Only the time changes; everything else about the alarm stays. */
    fun changeAlarmTime(alarm: AlarmItem, minutesOfDay: Int, use24Hour: Boolean) {
        if (alarm.totalMinutesOfDay == minutesOfDay) return
        viewModelScope.launch(background) {
            val changed = alarm.movedTo(minutesOfDay)
            repository.upsertAlarm(changed)
            triggerClockRefresh()
            _snackbarEvents.tryEmit(
                HomeSnackbarEvent(
                    message = "${TimeFormatting.formatTime(alarm.localTime, use24Hour)} is now ${TimeFormatting.formatTime(changed.localTime, use24Hour)}",
                    actionLabel = "Undo",
                    action = HomeSnackbarAction.UndoTimeChange(alarm),
                )
            )
        }
    }

    fun addStandaloneAlarm(alarm: AlarmItem) {
        viewModelScope.launch(background) {
            repository.addStandaloneAlarm(alarm)
            triggerClockRefresh()
            _snackbarEvents.tryEmit(HomeSnackbarEvent(message = "Alarm added"))
        }
    }

    fun reorderGroups(orderedGroupIds: List<Long>) {
        if (orderedGroupIds.size < 2) return
        viewModelScope.launch(background) {
            repository.reorderGroups(orderedGroupIds)
            triggerClockRefresh()
        }
    }

    fun moveGroupUp(groupId: Long) {
        val currentIds = uiState.value.allRegularGroups.map { it.group.id }.toMutableList()
        val index = currentIds.indexOf(groupId)
        if (index <= 0) return
        val item = currentIds.removeAt(index)
        currentIds.add(index - 1, item)
        reorderGroups(currentIds)
    }

    fun moveGroupDown(groupId: Long) {
        val currentIds = uiState.value.allRegularGroups.map { it.group.id }.toMutableList()
        val index = currentIds.indexOf(groupId)
        if (index < 0 || index >= currentIds.lastIndex) return
        val item = currentIds.removeAt(index)
        currentIds.add(index + 1, item)
        reorderGroups(currentIds)
    }

    fun moveAlarmToGroup(
        alarmId: Long,
        targetGroupId: Long,
        timeLabel: String = "",
        targetGroupName: String = "",
    ) {
        viewModelScope.launch(background) {
            repository.moveAlarmToGroup(alarmId, targetGroupId)
            val isStandaloneTarget = uiState.value.standaloneGroup?.group?.id == targetGroupId
            if (!isStandaloneTarget && targetGroupId > 0L) {
                expandedGroupIds.update { it + targetGroupId }
            }
            triggerClockRefresh()
            val message = when {
                timeLabel.isNotBlank() && targetGroupName.isNotBlank() -> "Moved $timeLabel to $targetGroupName"
                targetGroupName.isNotBlank() -> "Moved to $targetGroupName"
                else -> "Alarm moved"
            }
            _snackbarEvents.tryEmit(HomeSnackbarEvent(message = message))
        }
    }

    fun skipRemainingInGroupToday(groupId: Long, groupName: String) {
        viewModelScope.launch(background) {
            val skippedCount = repository.skipRemainingInGroupToday(groupId)
            triggerClockRefresh()
            val updated = repository.getGroupWithAlarms(groupId)
            val now = timeProvider.nowEpochMillis()
            val zone = timeProvider.zoneId()
            val nextAfterSkip = updated?.let { gwa ->
                gwa.alarms.filter { it.isEnabled }.mapNotNull { alarm ->
                    scheduler.computeNextTriggerEpochMillis(alarm, gwa.group, now, zone)
                }.minOrNull()
            }
            val resumeSuffix = if (nextAfterSkip != null) {
                " \u00B7 ${TimeFormatting.formatResumeLabel(nextAfterSkip, updated.group.skippedUntilEpochMillis, now, zone)}"
            } else {
                ""
            }
            val message = when {
                skippedCount > 1 -> "Skipped $skippedCount in $groupName$resumeSuffix"
                skippedCount == 1 -> "Skipped 1 in $groupName$resumeSuffix"
                else -> "Skipped $groupName$resumeSuffix"
            }
            _snackbarEvents.tryEmit(
                HomeSnackbarEvent(
                    message = message,
                    actionLabel = "Undo",
                    action = HomeSnackbarAction.UndoSkipGroup(groupId),
                )
            )
        }
    }

    fun pauseGroupUntil(groupId: Long, groupName: String, untilEpochMillis: Long) {
        viewModelScope.launch(background) {
            repository.pauseGroupUntil(groupId, untilEpochMillis)
            triggerClockRefresh()
            val dateLabel = TimeFormatting.formatShortDate(untilEpochMillis, timeProvider.zoneId())
            _snackbarEvents.tryEmit(
                HomeSnackbarEvent(
                    message = "Paused $groupName until $dateLabel",
                    actionLabel = "Undo",
                    action = HomeSnackbarAction.UndoSkipGroup(groupId),
                )
            )
        }
    }

    fun shiftGroupAlarms(groupId: Long, groupName: String, deltaMinutes: Int) {
        if (deltaMinutes == 0) return
        viewModelScope.launch(background) {
            repository.shiftGroupAlarms(groupId, deltaMinutes)
            triggerClockRefresh()
            val sign = if (deltaMinutes > 0) "+" else ""
            _snackbarEvents.tryEmit(
                HomeSnackbarEvent(
                    message = "Shifted $groupName by $sign${deltaMinutes}m",
                    actionLabel = "Undo",
                    action = HomeSnackbarAction.UndoShiftGroup(groupId, -deltaMinutes),
                )
            )
        }
    }

    fun clearGroupSkip(groupId: Long, groupName: String) {
        viewModelScope.launch(background) {
            repository.clearGroupSkip(groupId)
            triggerClockRefresh()
            _snackbarEvents.tryEmit(
                HomeSnackbarEvent(message = "$groupName resumed")
            )
        }
    }

    fun skipNextAlarm(alarmId: Long, timeLabel: String) {
        viewModelScope.launch(background) {
            repository.skipNextAlarm(alarmId)
            triggerClockRefresh()
            _snackbarEvents.tryEmit(
                HomeSnackbarEvent(
                    message = "Skipped next $timeLabel alarm",
                    actionLabel = "Undo",
                    action = HomeSnackbarAction.UndoSkipAlarm(alarmId),
                )
            )
        }
    }

    fun clearAlarmSkip(alarmId: Long) {
        viewModelScope.launch(background) {
            repository.clearAlarmSkip(alarmId)
            triggerClockRefresh()
        }
    }

    fun duplicateGroup(groupId: Long, originalName: String) {
        viewModelScope.launch(background) {
            val newId = repository.duplicateGroup(groupId, "$originalName Copy")
            expandedGroupIds.update { it + newId }
            _snackbarEvents.tryEmit(
                HomeSnackbarEvent(message = "Duplicated \"$originalName\"")
            )
        }
    }

    fun deleteGroup(groupWithAlarms: GroupWithAlarms) {
        val order = uiState.value.allRegularGroups.map { it.group.id }
        viewModelScope.launch(background) {
            repository.deleteGroup(groupWithAlarms.group.id)
            expandedGroupIds.update { it - groupWithAlarms.group.id }
            _snackbarEvents.tryEmit(
                HomeSnackbarEvent(
                    message = "Deleted \"${groupWithAlarms.group.name}\"",
                    actionLabel = "Undo",
                    action = HomeSnackbarAction.UndoDeleteGroup(groupWithAlarms, order),
                )
            )
        }
    }

    fun deleteAlarm(alarm: AlarmItem, timeLabel: String, isStandalone: Boolean = false) {
        viewModelScope.launch(background) {
            repository.deleteAlarm(alarm.id)
            triggerClockRefresh()
            _snackbarEvents.tryEmit(
                HomeSnackbarEvent(
                    message = "Deleted $timeLabel alarm",
                    actionLabel = "Undo",
                    action = HomeSnackbarAction.UndoDeleteAlarm(alarm, isStandalone = isStandalone),
                )
            )
        }
    }

    fun addQuickBackupAlarm(groupId: Long, groupName: String, offsetMinutes: Int = 5) {
        viewModelScope.launch(background) {
            repository.addQuickBackupAlarm(groupId, offsetMinutes)
            expandedGroupIds.update { it + groupId }
            triggerClockRefresh()
            _snackbarEvents.tryEmit(
                HomeSnackbarEvent(message = "Added +${offsetMinutes}m backup")
            )
        }
    }

    fun createGroupFromPreset(preset: GroupPreset) {
        viewModelScope.launch(background) {
            val newId = repository.createGroupFromPreset(preset)
            hasAutoExpandedInitial = true
            expandedGroupIds.update { it + newId }
            triggerClockRefresh()
            _snackbarEvents.tryEmit(
                HomeSnackbarEvent(message = "Created \"${preset.displayName}\" (${preset.times.size} alarms)")
            )
        }
    }

    fun performSnackbarAction(action: HomeSnackbarAction) {
        viewModelScope.launch(background) {
            when (action) {
                is HomeSnackbarAction.UndoSkipGroup -> repository.clearGroupSkip(action.groupId)
                is HomeSnackbarAction.UndoSkipAlarm -> repository.clearAlarmSkip(action.alarmId)
                is HomeSnackbarAction.UndoDeleteGroup -> {
                    val restoredId = repository.createGroup(
                        group = action.deleted.group.copy(id = 0L),
                        initialAlarms = action.deleted.alarms.map { it.copy(id = 0L, groupId = 0L) },
                    )
                    // Back to where it was, not to the end.
                    if (action.order.size > 1) {
                        repository.reorderGroups(action.order.map { if (it == action.deleted.group.id) restoredId else it })
                    }
                    expandedGroupIds.update { it + restoredId }
                }
                is HomeSnackbarAction.UndoDeleteAlarm -> {
                    if (action.isStandalone) {
                        repository.addStandaloneAlarm(action.deleted.copy(id = 0L))
                    } else {
                        repository.upsertAlarm(action.deleted.copy(id = 0L))
                    }
                }
                is HomeSnackbarAction.UndoTimeChange -> repository.upsertAlarm(action.before)
                is HomeSnackbarAction.UndoShiftGroup -> {
                    repository.shiftGroupAlarms(action.groupId, action.reverseDeltaMinutes)
                }
            }
            triggerClockRefresh()
        }
    }

    private fun computeNextUpcoming(
        groups: List<GroupWithAlarms>,
        nowEpochMillis: Long,
        zoneId: ZoneId,
    ): AlarmWithGroup? {
        var best: AlarmWithGroup? = null
        for (gwa in groups) {
            if (!gwa.group.isEnabled) continue
            for (alarm in gwa.alarms) {
                if (!alarm.isEnabled) continue
                val trigger = scheduler.computeNextTriggerEpochMillis(alarm, gwa.group, nowEpochMillis, zoneId)
                    ?: continue
                if (best == null || trigger < (best.nextTriggerEpochMillis ?: Long.MAX_VALUE)) {
                    best = AlarmWithGroup(alarm = alarm, group = gwa.group, nextTriggerEpochMillis = trigger)
                }
            }
        }
        return best
    }

    private data class BaseHomeData(
        val groups: List<GroupWithAlarms>,
        val settings: AppSettings,
        val reliability: ReliabilityStatus,
        val ringing: RingingState,
        val weather: WeatherSnapshot?,
    )

    private data class UiInteractionState(
        val expandedIds: Set<Long>,
        val searchQuery: String,
        val isSearchVisible: Boolean,
        val nowEpochMillis: Long,
    )

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return HomeViewModel(
                        repository = container.repository,
                        scheduler = container.scheduler,
                        ringingController = container.ringingController,
                        reliabilityChecker = container.reliabilityChecker,
                        timeProvider = container.timeProvider,
                        soundPreviewer = container.soundPreviewer,
                        vibrationPreviewer = container.vibrationPreviewer,
                        weatherRepository = container.weatherRepository,
                        background = Dispatchers.Default,
                    ) as T
                }
            }
    }
}
