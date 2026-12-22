package com.sevenstudio.klok.ui.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.sevenstudio.klok.AppContainer
import com.sevenstudio.klok.contract.AlarmRepository
import com.sevenstudio.klok.contract.AlarmSoundPreviewer
import com.sevenstudio.klok.contract.TimeProvider
import com.sevenstudio.klok.contract.VibrationPreviewer
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.model.RepeatSchedule
import com.sevenstudio.klok.model.VibrationPattern
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalTime

data class AlarmEditorUiState(
    val editingAlarmId: Long? = null,
    val availableGroups: List<GroupWithAlarms> = emptyList(),
    val selectedGroupId: Long = 0L,
    val hour: Int = 7,
    val minute: Int = 30,
    val label: String = "",
    val isEnabled: Boolean = true,
    /** Null means inherit group default schedule. */
    val scheduleOverride: RepeatSchedule? = null,
    /** Null means inherit group default sound. */
    val soundUriOverride: String? = null,
    val hasExplicitSoundOverride: Boolean = false,
    /** Null means inherit group default vibrate. */
    val vibrateOverride: Boolean? = null,
    /** Null means inherit group default vibration pattern. */
    val vibrationPatternOverride: VibrationPattern? = null,
    /** Null means inherit group default snooze. */
    val snoozeMinutesOverride: Int? = null,
    /** Null means inherit group default max snooze count. */
    val maxSnoozeCountOverride: Int? = null,
    /** Null means inherit group default crescendo. */
    val crescendoSecondsOverride: Int? = null,
    /** Null means inherit group progressive volume settings. */
    val progressiveVolumeEnabledOverride: Boolean? = null,
    val progressiveStartPercentOverride: Int? = null,
    val progressiveMaxPercentOverride: Int? = null,
    /** Null means inherit group spoken time setting. */
    val spokenTimeOverride: Boolean? = null,
    val deleteAfterRing: Boolean = false,
    /** Preserved when editing an alarm so label/option tweaks don't wipe active skip/snooze state. */
    val skippedUntilEpochMillis: Long? = null,
    val snoozedUntilEpochMillis: Long? = null,
    val currentSnoozeCount: Int = 0,
    val createdAtEpochMillis: Long = 0L,
    val originalHour: Int? = null,
    val originalMinute: Int? = null,
    val pickerResetKey: Int = 0,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isDone: Boolean = false,
    val errorMessage: String? = null,
) {
    val isEditMode: Boolean get() = editingAlarmId != null
    val selectedGroup get() = availableGroups.firstOrNull { it.group.id == selectedGroupId }?.group
    val effectiveSchedule: RepeatSchedule get() = scheduleOverride ?: (selectedGroup?.defaultSchedule ?: RepeatSchedule.WEEKDAYS)
    val effectiveVibrate: Boolean get() = vibrateOverride ?: (selectedGroup?.defaultVibrate ?: true)
    val effectiveSpokenTime: Boolean get() = spokenTimeOverride ?: (selectedGroup?.spokenTimeEnabled ?: false)
    val effectiveProgressiveEnabled: Boolean
        get() = progressiveVolumeEnabledOverride ?: (selectedGroup?.progressiveVolumeEnabled ?: true)
    val effectiveProgressiveStart: Int
        get() = (progressiveStartPercentOverride ?: (selectedGroup?.progressiveStartPercent ?: 20)).coerceIn(5, 95)
    val effectiveProgressiveMax: Int
        get() = (progressiveMaxPercentOverride ?: (selectedGroup?.progressiveMaxPercent ?: 90))
            .coerceIn(maxOf(10, effectiveProgressiveStart), 100)
    val effectiveCrescendoSeconds: Int
        get() = crescendoSecondsOverride ?: (selectedGroup?.defaultCrescendoSeconds ?: 30)
    val hasCustomProgressiveOverride: Boolean
        get() = progressiveVolumeEnabledOverride != null ||
            progressiveStartPercentOverride != null ||
            progressiveMaxPercentOverride != null ||
            crescendoSecondsOverride != null
    val canSave: Boolean get() = !isSaving && selectedGroupId > 0L
}

class AlarmEditorViewModel(
    private val repository: AlarmRepository,
    private val initialGroupId: Long?,
    private val alarmId: Long?,
    private val soundPreviewer: AlarmSoundPreviewer? = null,
    private val timeProvider: TimeProvider? = null,
    private val vibrationPreviewer: VibrationPreviewer? = null,
) : ViewModel() {

    private val initialLocalTime: LocalTime =
        timeProvider?.nowZonedDateTime()?.toLocalTime() ?: LocalTime.now()

    private val _uiState = MutableStateFlow(
        AlarmEditorUiState(
            editingAlarmId = alarmId,
            selectedGroupId = initialGroupId ?: 0L,
            hour = initialLocalTime.hour,
            minute = initialLocalTime.minute,
            isLoading = alarmId != null,
        )
    )
    val uiState: StateFlow<AlarmEditorUiState> = _uiState.asStateFlow()

    private val fallbackPreviewState = MutableStateFlow(false)
    val isPreviewing: StateFlow<Boolean>
        get() = soundPreviewer?.isPreviewing ?: fallbackPreviewState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeGroupsWithAlarms().collect { groups ->
                _uiState.update { state ->
                    val resolvedGroupId = when {
                        state.selectedGroupId > 0L && groups.any { it.group.id == state.selectedGroupId } ->
                            state.selectedGroupId
                        initialGroupId != null && groups.any { it.group.id == initialGroupId } ->
                            initialGroupId
                        groups.isNotEmpty() -> groups.first().group.id
                        else -> 0L
                    }
                    state.copy(
                        availableGroups = groups,
                        selectedGroupId = resolvedGroupId,
                    )
                }
            }
        }

        if (alarmId != null) {
            viewModelScope.launch {
                val existing = repository.getAlarmWithGroup(alarmId)
                if (existing != null) {
                    val alarm = existing.alarm
                    _uiState.update { state ->
                        state.copy(
                            editingAlarmId = alarm.id,
                            selectedGroupId = alarm.groupId,
                            hour = alarm.hour,
                            minute = alarm.minute,
                            originalHour = alarm.hour,
                            originalMinute = alarm.minute,
                            label = alarm.label,
                            isEnabled = alarm.isEnabled,
                            scheduleOverride = alarm.scheduleOverride,
                            soundUriOverride = alarm.soundUriOverride,
                            hasExplicitSoundOverride = alarm.soundUriOverride != null,
                            vibrateOverride = alarm.vibrateOverride,
                            vibrationPatternOverride = alarm.vibrationPatternOverride,
                            snoozeMinutesOverride = alarm.snoozeMinutesOverride,
                            maxSnoozeCountOverride = alarm.maxSnoozeCountOverride,
                            crescendoSecondsOverride = alarm.crescendoSecondsOverride,
                            progressiveVolumeEnabledOverride = alarm.progressiveVolumeEnabledOverride,
                            progressiveStartPercentOverride = alarm.progressiveStartPercentOverride,
                            progressiveMaxPercentOverride = alarm.progressiveMaxPercentOverride,
                            spokenTimeOverride = alarm.spokenTimeOverride,
                            deleteAfterRing = alarm.deleteAfterRing,
                            skippedUntilEpochMillis = alarm.skippedUntilEpochMillis,
                            snoozedUntilEpochMillis = alarm.snoozedUntilEpochMillis,
                            currentSnoozeCount = alarm.currentSnoozeCount,
                            createdAtEpochMillis = alarm.createdAtEpochMillis,
                            pickerResetKey = state.pickerResetKey + 1,
                            isLoading = false,
                        )
                    }
                } else {
                    _uiState.update { it.copy(isLoading = false) }
                }
            }
        }
    }

    fun selectGroup(groupId: Long) {
        _uiState.update { it.copy(selectedGroupId = groupId) }
    }

    fun updateTime(hour: Int, minute: Int) {
        _uiState.update {
            it.copy(
                hour = hour.coerceIn(0, 23),
                minute = minute.coerceIn(0, 59),
            )
        }
    }

    fun nudgeMinutes(deltaMinutes: Int) {
        _uiState.update { state ->
            val total = ((state.hour * 60 + state.minute + deltaMinutes) % 1440 + 1440) % 1440
            state.copy(
                hour = total / 60,
                minute = total % 60,
                pickerResetKey = state.pickerResetKey + 1,
            )
        }
    }

    fun updateLabel(label: String) {
        _uiState.update { it.copy(label = label) }
    }

    fun useGroupDefaultSchedule() {
        _uiState.update { it.copy(scheduleOverride = null) }
    }

    fun updateCustomSchedule(schedule: RepeatSchedule) {
        _uiState.update { it.copy(scheduleOverride = schedule) }
    }

    fun updateSoundUriOverride(uri: String?) {
        _uiState.update {
            it.copy(
                soundUriOverride = uri,
                hasExplicitSoundOverride = uri != null,
            )
        }
    }

    fun clearSoundOverride() {
        _uiState.update { it.copy(soundUriOverride = null, hasExplicitSoundOverride = false) }
    }

    fun updateVibrate(enabled: Boolean) {
        _uiState.update { state ->
            val groupDefault = state.selectedGroup?.defaultVibrate ?: true
            state.copy(vibrateOverride = if (enabled == groupDefault) null else enabled)
        }
    }

    fun updateVibrationPatternOverride(pattern: VibrationPattern?) {
        _uiState.update { it.copy(vibrationPatternOverride = pattern) }
        val previewTarget = pattern
            ?: _uiState.value.selectedGroup?.vibrationPattern
            ?: VibrationPattern.STANDARD
        vibrationPreviewer?.preview(previewTarget)
    }

    fun toggleSoundPreview() {
        val previewer = soundPreviewer ?: return
        if (previewer.isPreviewing.value) {
            previewer.stopPreview()
        } else {
            val state = _uiState.value
            val effectiveSoundUri = if (state.hasExplicitSoundOverride) {
                state.soundUriOverride
            } else {
                state.selectedGroup?.defaultSoundUri
            }
            previewer.startPreview(
                soundUri = effectiveSoundUri,
                progressiveEnabled = state.effectiveProgressiveEnabled,
                startPercent = state.effectiveProgressiveStart,
                maxPercent = state.effectiveProgressiveMax,
            )
        }
    }

    fun stopSoundPreview() {
        soundPreviewer?.stopPreview()
    }

    override fun onCleared() {
        soundPreviewer?.stopPreview()
        vibrationPreviewer?.cancel()
    }

    fun updateSnoozeMinutesOverride(minutes: Int?) {
        _uiState.update { it.copy(snoozeMinutesOverride = minutes) }
    }

    fun updateProgressiveEnabledOverride(enabled: Boolean) {
        _uiState.update { state ->
            state.copy(
                progressiveVolumeEnabledOverride = enabled,
                crescendoSecondsOverride = if (enabled && state.effectiveCrescendoSeconds <= 0) 30 else state.crescendoSecondsOverride,
            )
        }
    }

    fun updateProgressiveStartOverride(percent: Int) {
        _uiState.update { state ->
            val clamped = percent.coerceIn(5, 95)
            val currentMax = state.effectiveProgressiveMax
            state.copy(
                progressiveStartPercentOverride = clamped,
                progressiveMaxPercentOverride = if (clamped > currentMax) clamped.coerceIn(10, 100) else state.progressiveMaxPercentOverride,
            )
        }
    }

    fun updateProgressiveMaxOverride(percent: Int) {
        _uiState.update { state ->
            val minAllowed = maxOf(10, state.effectiveProgressiveStart)
            state.copy(progressiveMaxPercentOverride = percent.coerceIn(minAllowed, 100))
        }
    }

    fun updateCrescendoSecondsOverride(seconds: Int?) {
        _uiState.update { it.copy(crescendoSecondsOverride = seconds) }
    }

    fun clearProgressiveOverrides() {
        _uiState.update {
            it.copy(
                progressiveVolumeEnabledOverride = null,
                progressiveStartPercentOverride = null,
                progressiveMaxPercentOverride = null,
                crescendoSecondsOverride = null,
            )
        }
    }

    fun updateSpokenTime(enabled: Boolean) {
        _uiState.update { state ->
            val groupDefault = state.selectedGroup?.spokenTimeEnabled ?: false
            state.copy(spokenTimeOverride = if (enabled == groupDefault) null else enabled)
        }
    }

    fun updateDeleteAfterRing(enabled: Boolean) {
        _uiState.update { it.copy(deleteAfterRing = enabled) }
    }

    fun save(currentHour: Int = _uiState.value.hour, currentMinute: Int = _uiState.value.minute) {
        val state = _uiState.value
        if (!state.canSave) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, errorMessage = null) }
            try {
                val safeHour = currentHour.coerceIn(0, 23)
                val safeMinute = currentMinute.coerceIn(0, 59)
                val timeChanged = state.originalHour != null &&
                    (state.originalHour != safeHour || state.originalMinute != safeMinute)

                val alarm = AlarmItem(
                    id = state.editingAlarmId ?: 0L,
                    groupId = state.selectedGroupId,
                    hour = safeHour,
                    minute = safeMinute,
                    label = state.label.trim(),
                    isEnabled = state.isEnabled,
                    scheduleOverride = state.scheduleOverride,
                    soundUriOverride = if (state.hasExplicitSoundOverride) state.soundUriOverride else null,
                    vibrateOverride = state.vibrateOverride,
                    vibrationPatternOverride = state.vibrationPatternOverride,
                    snoozeMinutesOverride = state.snoozeMinutesOverride,
                    maxSnoozeCountOverride = state.maxSnoozeCountOverride,
                    crescendoSecondsOverride = state.crescendoSecondsOverride,
                    progressiveVolumeEnabledOverride = state.progressiveVolumeEnabledOverride,
                    progressiveStartPercentOverride = state.progressiveStartPercentOverride,
                    progressiveMaxPercentOverride = state.progressiveMaxPercentOverride,
                    spokenTimeOverride = state.spokenTimeOverride,
                    deleteAfterRing = state.deleteAfterRing,
                    // Preserve active skip/snooze metadata when time was not modified
                    skippedUntilEpochMillis = if (timeChanged) null else state.skippedUntilEpochMillis,
                    snoozedUntilEpochMillis = if (timeChanged) null else state.snoozedUntilEpochMillis,
                    currentSnoozeCount = if (timeChanged) 0 else state.currentSnoozeCount,
                    createdAtEpochMillis = state.createdAtEpochMillis,
                )
                repository.upsertAlarm(alarm)
                _uiState.update { it.copy(isSaving = false, isDone = true) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isSaving = false, errorMessage = e.message ?: "Failed to save alarm")
                }
            }
        }
    }

    fun deleteAlarm() {
        val id = _uiState.value.editingAlarmId ?: return
        if (_uiState.value.isSaving) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            try {
                repository.deleteAlarm(id)
                _uiState.update { it.copy(isSaving = false, isDone = true) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isSaving = false, errorMessage = e.message ?: "Failed to delete alarm")
                }
            }
        }
    }

    companion object {
        fun factory(
            container: AppContainer,
            initialGroupId: Long?,
            alarmId: Long?,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return AlarmEditorViewModel(
                    repository = container.repository,
                    initialGroupId = initialGroupId,
                    alarmId = alarmId,
                    soundPreviewer = container.soundPreviewer,
                    timeProvider = container.timeProvider,
                    vibrationPreviewer = container.vibrationPreviewer,
                ) as T
            }
        }
    }
}
