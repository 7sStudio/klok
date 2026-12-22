package com.sevenstudio.klok.ui.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.sevenstudio.klok.AppContainer
import com.sevenstudio.klok.contract.AlarmRepository
import com.sevenstudio.klok.contract.AlarmSoundPreviewer
import com.sevenstudio.klok.contract.VibrationPreviewer
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.GroupColor
import com.sevenstudio.klok.model.GroupIcon
import com.sevenstudio.klok.model.GroupPreset
import com.sevenstudio.klok.model.RepeatSchedule
import com.sevenstudio.klok.model.VibrationPattern
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GroupEditorUiState(
    val editingGroupId: Long? = null,
    val name: String = "",
    val color: GroupColor = GroupColor.INDIGO,
    val icon: GroupIcon = GroupIcon.NONE,
    val customEmoji: String = "",
    val defaultSchedule: RepeatSchedule = RepeatSchedule.WEEKDAYS,
    val defaultSnoozeMinutes: Int = 9,
    val defaultMaxSnoozeCount: Int = 3,
    val decreasingSnoozeEnabled: Boolean = false,
    val wakeUpCheckMinutesOverride: Int? = null,
    val defaultCrescendoSeconds: Int = 30,
    val defaultVibrate: Boolean = true,
    val vibrationPattern: VibrationPattern = VibrationPattern.STANDARD,
    val defaultSoundUri: String? = null,
    val progressiveVolumeEnabled: Boolean = true,
    val progressiveStartPercent: Int = 20,
    val progressiveMaxPercent: Int = 90,
    val spokenTimeEnabled: Boolean = false,
    val sunriseMinutes: Int = 0,
    val skipPublicHolidays: Boolean = false,
    val isStandalone: Boolean = false,
    val holidayCountryCode: String = "",
    val isEnabled: Boolean = true,
    val sortOrder: Int = 0,
    val createdAtEpochMillis: Long = 0L,
    val skippedUntilEpochMillis: Long? = null,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isDone: Boolean = false,
    val errorMessage: String? = null,
) {
    val isEditMode: Boolean get() = editingGroupId != null
    val canSave: Boolean get() = !isSaving && name.trim().isNotEmpty()
}

class GroupEditorViewModel(
    private val repository: AlarmRepository,
    private val groupId: Long?,
    private val soundPreviewer: AlarmSoundPreviewer? = null,
    private val vibrationPreviewer: VibrationPreviewer? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        GroupEditorUiState(
            editingGroupId = groupId,
            isLoading = groupId != null,
        )
    )
    val uiState: StateFlow<GroupEditorUiState> = _uiState.asStateFlow()

    private val fallbackPreviewState = MutableStateFlow(false)
    val isPreviewing: StateFlow<Boolean>
        get() = soundPreviewer?.isPreviewing ?: fallbackPreviewState.asStateFlow()

    private var userModifiedVibrationPattern = false
    private var userModifiedSunriseMinutes = false
    private var appliedSettingsDefaults = false

    init {
        viewModelScope.launch {
            repository.observeAppSettings().collect { settings ->
                _uiState.update { state ->
                    val shouldApplyDefaults = groupId == null && !appliedSettingsDefaults
                    if (shouldApplyDefaults) {
                        appliedSettingsDefaults = true
                    }
                    state.copy(
                        holidayCountryCode = settings.holidayCountryCode,
                        vibrationPattern = if (shouldApplyDefaults && !userModifiedVibrationPattern) {
                            settings.defaultVibrationPattern
                        } else {
                            state.vibrationPattern
                        },
                        sunriseMinutes = if (shouldApplyDefaults && !userModifiedSunriseMinutes) {
                            settings.defaultSunriseMinutes
                        } else {
                            state.sunriseMinutes
                        },
                    )
                }
            }
        }

        if (groupId != null) {
            viewModelScope.launch {
                val existing = repository.getGroupWithAlarms(groupId)?.group
                if (existing != null) {
                    _uiState.update {
                        it.copy(
                            editingGroupId = existing.id,
                            name = existing.name,
                            color = existing.color,
                            icon = existing.icon,
                            customEmoji = existing.customEmoji.orEmpty(),
                            defaultSchedule = existing.defaultSchedule,
                            defaultSnoozeMinutes = existing.defaultSnoozeMinutes,
                            defaultMaxSnoozeCount = existing.defaultMaxSnoozeCount,
                            decreasingSnoozeEnabled = existing.decreasingSnoozeEnabled,
                            wakeUpCheckMinutesOverride = existing.wakeUpCheckMinutesOverride,
                            defaultCrescendoSeconds = existing.defaultCrescendoSeconds,
                            defaultVibrate = existing.defaultVibrate,
                            vibrationPattern = existing.vibrationPattern,
                            defaultSoundUri = existing.defaultSoundUri,
                            progressiveVolumeEnabled = existing.progressiveVolumeEnabled,
                            progressiveStartPercent = existing.progressiveStartPercent,
                            progressiveMaxPercent = existing.progressiveMaxPercent,
                            spokenTimeEnabled = existing.spokenTimeEnabled,
                            sunriseMinutes = existing.sunriseMinutes,
                            skipPublicHolidays = existing.skipPublicHolidays,
                            isStandalone = existing.isStandalone,
                            isEnabled = existing.isEnabled,
                            sortOrder = existing.sortOrder,
                            createdAtEpochMillis = existing.createdAtEpochMillis,
                            skippedUntilEpochMillis = existing.skippedUntilEpochMillis,
                            isLoading = false,
                        )
                    }
                } else {
                    _uiState.update { it.copy(isLoading = false) }
                }
            }
        }
    }

    fun updateName(name: String) {
        _uiState.update { it.copy(name = name, errorMessage = null) }
    }

    fun updateColor(color: GroupColor) {
        _uiState.update { it.copy(color = color) }
    }

    fun updateIcon(icon: GroupIcon) {
        _uiState.update { it.copy(icon = icon) }
    }

    fun updateCustomEmoji(raw: String) {
        val trimmed = raw.trim().take(4)
        _uiState.update { it.copy(customEmoji = trimmed) }
    }

    fun updateDecreasingSnoozeEnabled(enabled: Boolean) {
        _uiState.update { it.copy(decreasingSnoozeEnabled = enabled) }
    }

    fun updateSchedule(schedule: RepeatSchedule) {
        _uiState.update { it.copy(defaultSchedule = schedule) }
    }

    fun updateSnoozeMinutes(minutes: Int) {
        _uiState.update { it.copy(defaultSnoozeMinutes = minutes) }
    }

    fun updateMaxSnoozeCount(count: Int) {
        _uiState.update { it.copy(defaultMaxSnoozeCount = count) }
    }

    fun updateCrescendoSeconds(seconds: Int) {
        _uiState.update { it.copy(defaultCrescendoSeconds = seconds) }
    }

    fun updateVibrate(enabled: Boolean) {
        _uiState.update { it.copy(defaultVibrate = enabled) }
    }

    fun updateVibrationPattern(pattern: VibrationPattern) {
        userModifiedVibrationPattern = true
        _uiState.update { it.copy(vibrationPattern = pattern) }
        vibrationPreviewer?.preview(pattern)
    }

    fun updateSunriseMinutes(minutes: Int) {
        userModifiedSunriseMinutes = true
        _uiState.update { it.copy(sunriseMinutes = minutes.coerceIn(0, 60)) }
    }

    fun updateSkipPublicHolidays(enabled: Boolean) {
        _uiState.update { it.copy(skipPublicHolidays = enabled) }
    }

    fun toggleSoundPreview() {
        val previewer = soundPreviewer ?: return
        if (previewer.isPreviewing.value) {
            previewer.stopPreview()
        } else {
            val state = _uiState.value
            previewer.startPreview(
                soundUri = state.defaultSoundUri,
                progressiveEnabled = state.progressiveVolumeEnabled,
                startPercent = state.progressiveStartPercent,
                maxPercent = state.progressiveMaxPercent,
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

    fun updateSoundUri(uri: String?) {
        _uiState.update { it.copy(defaultSoundUri = uri) }
    }

    fun updateProgressiveVolumeEnabled(enabled: Boolean) {
        _uiState.update { state ->
            state.copy(
                progressiveVolumeEnabled = enabled,
                defaultCrescendoSeconds = if (enabled && state.defaultCrescendoSeconds <= 0) 30 else state.defaultCrescendoSeconds,
            )
        }
    }

    fun updateProgressiveStartPercent(percent: Int) {
        _uiState.update { state ->
            val clamped = percent.coerceIn(5, 95)
            state.copy(
                progressiveStartPercent = clamped,
                progressiveMaxPercent = state.progressiveMaxPercent.coerceAtLeast(maxOf(10, clamped)),
            )
        }
    }

    fun updateProgressiveMaxPercent(percent: Int) {
        _uiState.update { state ->
            val minAllowed = maxOf(10, state.progressiveStartPercent)
            state.copy(progressiveMaxPercent = percent.coerceIn(minAllowed, 100))
        }
    }

    fun updateSpokenTimeEnabled(enabled: Boolean) {
        _uiState.update { it.copy(spokenTimeEnabled = enabled) }
    }

    fun createFromPreset(preset: GroupPreset) {
        if (_uiState.value.isSaving) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, errorMessage = null) }
            try {
                repository.createGroupFromPreset(preset)
                _uiState.update { it.copy(isSaving = false, isDone = true) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isSaving = false, errorMessage = e.message ?: "Could not create preset")
                }
            }
        }
    }

    fun save() {
        val state = _uiState.value
        val trimmedName = state.name.trim()
        if (trimmedName.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Give your alarm group a name") }
            return
        }
        if (state.isSaving) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, errorMessage = null) }
            try {
                val group = AlarmGroup(
                    id = state.editingGroupId ?: 0L,
                    name = trimmedName,
                    color = state.color,
                    icon = state.icon,
                    customEmoji = state.customEmoji.trim().ifEmpty { null },
                    isEnabled = state.isEnabled,
                    defaultSchedule = state.defaultSchedule,
                    defaultSnoozeMinutes = state.defaultSnoozeMinutes,
                    defaultMaxSnoozeCount = state.defaultMaxSnoozeCount,
                    decreasingSnoozeEnabled = state.decreasingSnoozeEnabled,
                    wakeUpCheckMinutesOverride = state.wakeUpCheckMinutesOverride,
                    defaultCrescendoSeconds = state.defaultCrescendoSeconds,
                    defaultVibrate = state.defaultVibrate,
                    vibrationPattern = state.vibrationPattern,
                    defaultSoundUri = state.defaultSoundUri,
                    defaultMinVolumePercent = state.progressiveMaxPercent,
                    progressiveVolumeEnabled = state.progressiveVolumeEnabled,
                    progressiveStartPercent = state.progressiveStartPercent,
                    progressiveMaxPercent = state.progressiveMaxPercent,
                    spokenTimeEnabled = state.spokenTimeEnabled,
                    sunriseMinutes = state.sunriseMinutes,
                    skipPublicHolidays = state.skipPublicHolidays,
                    isStandalone = state.isStandalone,
                    skippedUntilEpochMillis = state.skippedUntilEpochMillis,
                    sortOrder = state.sortOrder,
                    createdAtEpochMillis = state.createdAtEpochMillis,
                )
                if (state.editingGroupId == null) {
                    repository.createGroup(group)
                } else {
                    repository.updateGroup(group)
                }
                _uiState.update { it.copy(isSaving = false, isDone = true) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isSaving = false, errorMessage = e.message ?: "Failed to save group")
                }
            }
        }
    }

    fun deleteGroup() {
        val id = _uiState.value.editingGroupId ?: return
        if (_uiState.value.isSaving) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            try {
                repository.deleteGroup(id)
                _uiState.update { it.copy(isSaving = false, isDone = true) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isSaving = false, errorMessage = e.message ?: "Failed to delete group")
                }
            }
        }
    }

    companion object {
        fun factory(container: AppContainer, groupId: Long?): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return GroupEditorViewModel(
                        repository = container.repository,
                        groupId = groupId,
                        soundPreviewer = container.soundPreviewer,
                        vibrationPreviewer = container.vibrationPreviewer,
                    ) as T
                }
            }
    }
}
