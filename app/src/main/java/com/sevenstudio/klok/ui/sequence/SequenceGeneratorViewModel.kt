package com.sevenstudio.klok.ui.sequence

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.sevenstudio.klok.AppContainer
import com.sevenstudio.klok.contract.AlarmRepository
import com.sevenstudio.klok.contract.TimeProvider
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.GroupColor
import com.sevenstudio.klok.model.GroupIcon
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.model.RepeatSchedule
import com.sevenstudio.klok.model.SequenceSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalTime

enum class SequenceMode(val label: String) {
    INTERVAL_BURST("Interval Burst"),
    CUSTOM_CLUSTER("Custom Cluster"),
}

data class SequenceGeneratorUiState(
    val mode: SequenceMode = SequenceMode.INTERVAL_BURST,
    val availableGroups: List<GroupWithAlarms> = emptyList(),
    val selectedGroupId: Long? = null, // null means create new group
    val createNewGroup: Boolean = false,
    val newGroupName: String = "Morning Cluster",
    val newGroupColor: GroupColor = GroupColor.INDIGO,
    val newGroupIcon: GroupIcon = GroupIcon.NONE,
    val repeatSchedule: RepeatSchedule = RepeatSchedule.WEEKDAYS,

    // Interval Burst fields
    val startHour: Int = 7,
    val startMinute: Int = 23,
    val intervalMinutes: Int = 2,
    val count: Int = 5,
    val labelPrefix: String = "",

    // Custom Cluster fields
    val customTimes: List<LocalTime> = listOf(LocalTime.of(7, 23)),
    val rawQuickText: String = "",
    val parseError: String? = null,

    val isSaving: Boolean = false,
    val savedSuccessfully: Boolean = false,
    val errorMessage: String? = null,
) {
    val previewTimes: List<LocalTime>
        get() = when (mode) {
            SequenceMode.INTERVAL_BURST -> SequenceSpec.IntervalBurst(
                startHour = startHour,
                startMinute = startMinute,
                intervalMinutes = intervalMinutes.coerceIn(1, 240),
                count = count.coerceIn(1, 30),
                labelPrefix = labelPrefix.trim(),
            ).expandTimes()
            SequenceMode.CUSTOM_CLUSTER -> customTimes.distinct().sorted()
        }

    val canSubmit: Boolean
        get() = !isSaving &&
            previewTimes.isNotEmpty() &&
            (!createNewGroup || newGroupName.isNotBlank())
}

class SequenceGeneratorViewModel(
    private val repository: AlarmRepository,
    private val initialGroupId: Long?,
    private val timeProvider: TimeProvider? = null,
) : ViewModel() {

    private val initialStartTime: LocalTime =
        timeProvider?.nowZonedDateTime()?.toLocalTime()?.withSecond(0)?.withNano(0)
            ?: LocalTime.now().withSecond(0).withNano(0)

    private val _uiState = MutableStateFlow(
        SequenceGeneratorUiState(
            selectedGroupId = initialGroupId,
            createNewGroup = initialGroupId == null,
            startHour = initialStartTime.hour,
            startMinute = initialStartTime.minute,
            customTimes = listOf(initialStartTime),
        )
    )
    val uiState: StateFlow<SequenceGeneratorUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeGroupsWithAlarms().collect { allGroups ->
                val groups = allGroups.filter { !it.group.isStandalone }
                _uiState.update { current ->
                    val validSelectedId = when {
                        current.createNewGroup -> null
                        current.selectedGroupId != null && groups.any { it.group.id == current.selectedGroupId } ->
                            current.selectedGroupId
                        initialGroupId != null && groups.any { it.group.id == initialGroupId } ->
                            initialGroupId
                        groups.isNotEmpty() -> groups.first().group.id
                        else -> null
                    }
                    val shouldCreateNew = current.createNewGroup || groups.isEmpty() || validSelectedId == null
                    val selectedGroupSchedule = groups.firstOrNull { it.group.id == validSelectedId }
                        ?.group?.defaultSchedule
                    current.copy(
                        availableGroups = groups,
                        selectedGroupId = if (shouldCreateNew) null else validSelectedId,
                        createNewGroup = shouldCreateNew,
                        repeatSchedule = if (!shouldCreateNew && selectedGroupSchedule != null) {
                            selectedGroupSchedule
                        } else {
                            current.repeatSchedule
                        },
                    )
                }
            }
        }
    }

    fun setMode(mode: SequenceMode) {
        _uiState.update { it.copy(mode = mode, errorMessage = null, parseError = null) }
    }

    fun selectExistingGroup(groupId: Long) {
        _uiState.update { state ->
            val group = state.availableGroups.firstOrNull { it.group.id == groupId }?.group
            state.copy(
                selectedGroupId = groupId,
                createNewGroup = false,
                repeatSchedule = group?.defaultSchedule ?: state.repeatSchedule,
                errorMessage = null,
            )
        }
    }

    fun selectCreateNewGroup() {
        _uiState.update { it.copy(createNewGroup = true, selectedGroupId = null, errorMessage = null) }
    }

    fun updateNewGroupName(name: String) {
        _uiState.update { it.copy(newGroupName = name, errorMessage = null) }
    }

    fun updateNewGroupColor(color: GroupColor) {
        _uiState.update { it.copy(newGroupColor = color) }
    }

    fun updateNewGroupIcon(icon: GroupIcon) {
        _uiState.update { it.copy(newGroupIcon = icon) }
    }

    fun updateRepeatSchedule(schedule: RepeatSchedule) {
        _uiState.update { it.copy(repeatSchedule = schedule) }
    }

    fun setStartTime(hour: Int, minute: Int) {
        _uiState.update {
            it.copy(
                startHour = hour.coerceIn(0, 23),
                startMinute = minute.coerceIn(0, 59),
            )
        }
    }

    fun setIntervalMinutes(minutes: Int) {
        _uiState.update { it.copy(intervalMinutes = minutes.coerceIn(1, 60)) }
    }

    fun setCount(count: Int) {
        _uiState.update { it.copy(count = count.coerceIn(2, 12)) }
    }

    fun updateLabelPrefix(prefix: String) {
        _uiState.update { it.copy(labelPrefix = prefix) }
    }

    fun addCustomTime(time: LocalTime) {
        _uiState.update { state ->
            state.copy(
                customTimes = (state.customTimes + time).distinct().sorted(),
                parseError = null,
            )
        }
    }

    fun appendOffsetMinutes(offsetMinutes: Int) {
        _uiState.update { state ->
            val anchor = state.customTimes.lastOrNull() ?: LocalTime.of(state.startHour, state.startMinute)
            val next = anchor.plusMinutes(offsetMinutes.toLong())
            state.copy(
                customTimes = (state.customTimes + next).distinct().sorted(),
                parseError = null,
            )
        }
    }

    fun removeCustomTime(time: LocalTime) {
        _uiState.update { state ->
            state.copy(customTimes = state.customTimes.filterNot { it == time })
        }
    }

    fun clearCustomTimes() {
        _uiState.update { it.copy(customTimes = emptyList(), parseError = null) }
    }

    fun applyHeavySleeperSampleCluster() {
        _uiState.update {
            it.copy(
                customTimes = listOf(
                    LocalTime.of(7, 23),
                    LocalTime.of(7, 25),
                    LocalTime.of(7, 27),
                    LocalTime.of(7, 30),
                    LocalTime.of(8, 0),
                    LocalTime.of(8, 50),
                ),
                parseError = null,
            )
        }
    }

    fun updateRawQuickText(text: String) {
        _uiState.update { it.copy(rawQuickText = text, parseError = null) }
    }

    fun parseAndAddQuickText() {
        val raw = _uiState.value.rawQuickText
        val parsed = SequenceSpec.parseQuickTimes(raw)
        if (parsed.isEmpty()) {
            _uiState.update {
                it.copy(parseError = "Enter times like 7:23, 7:25, 7:30 or 6:30am")
            }
            return
        }
        _uiState.update { state ->
            state.copy(
                customTimes = (state.customTimes + parsed).distinct().sorted(),
                rawQuickText = "",
                parseError = null,
            )
        }
    }

    fun confirmAndAdd() {
        val state = _uiState.value
        if (!state.canSubmit) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, errorMessage = null) }
            try {
                val targetGroupId = if (state.createNewGroup || state.selectedGroupId == null) {
                    repository.createGroup(
                        group = AlarmGroup(
                            name = state.newGroupName.trim().ifBlank { "Alarm Sequence" },
                            color = state.newGroupColor,
                            icon = state.newGroupIcon,
                            defaultSchedule = state.repeatSchedule,
                        ),
                        initialAlarms = emptyList(),
                    )
                } else {
                    // Never silently overwrite an existing group's default schedule when adding a sequence
                    state.selectedGroupId
                }

                val spec: SequenceSpec = when (state.mode) {
                    SequenceMode.INTERVAL_BURST -> SequenceSpec.IntervalBurst(
                        startHour = state.startHour,
                        startMinute = state.startMinute,
                        intervalMinutes = state.intervalMinutes,
                        count = state.count,
                        labelPrefix = state.labelPrefix.trim(),
                    )
                    SequenceMode.CUSTOM_CLUSTER -> SequenceSpec.CustomTimes(
                        times = state.previewTimes,
                        labelPrefix = state.labelPrefix.trim(),
                    )
                }

                repository.addAlarmSequence(targetGroupId, spec)
                _uiState.update { it.copy(isSaving = false, savedSuccessfully = true) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        errorMessage = e.message ?: "Failed to add alarm sequence",
                    )
                }
            }
        }
    }

    companion object {
        fun factory(container: AppContainer, initialGroupId: Long?): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return SequenceGeneratorViewModel(
                        repository = container.repository,
                        initialGroupId = initialGroupId,
                        timeProvider = container.timeProvider,
                    ) as T
                }
            }
    }
}
