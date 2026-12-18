package com.sevenstudio.klok.ui.settings

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.sevenstudio.klok.AppContainer
import com.sevenstudio.klok.BuildConfig
import com.sevenstudio.klok.contract.AlarmRepository
import com.sevenstudio.klok.contract.AlarmRingingController
import com.sevenstudio.klok.contract.ReliabilityChecker
import com.sevenstudio.klok.contract.TimeProvider
import com.sevenstudio.klok.contract.UpdateManager
import com.sevenstudio.klok.engine.GitHubUpdateManager
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.DismissMethod
import com.sevenstudio.klok.model.ReleaseInfo
import com.sevenstudio.klok.model.ReliabilityStatus
import com.sevenstudio.klok.model.ThemeMode
import com.sevenstudio.klok.model.UpdateCheckResult
import com.sevenstudio.klok.model.UpdateState
import com.sevenstudio.klok.model.VibrationPattern
import com.sevenstudio.klok.model.VolumeButtonAction
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class SettingsUiState(
    val reliabilityStatus: ReliabilityStatus = ReliabilityStatus(),
    val settings: AppSettings = AppSettings(),
    val updateState: UpdateState = UpdateState.Idle,
    val currentVersionName: String = BuildConfig.VERSION_NAME,
    val defaultGithubRepo: String = GitHubUpdateManager.resolveDefaultRepo(),
) {
    val effectiveGithubRepo: String
        get() = GitHubUpdateManager.resolveEffectiveRepo(settings.githubRepo, defaultGithubRepo)
}

class SettingsViewModel(
    private val repository: AlarmRepository,
    private val reliabilityChecker: ReliabilityChecker,
    private val ringingController: AlarmRingingController,
    private val updateManager: UpdateManager,
    private val timeProvider: TimeProvider,
    private val currentVersionName: String = BuildConfig.VERSION_NAME,
    private val defaultGithubRepo: String = GitHubUpdateManager.resolveDefaultRepo(),
) : ViewModel() {

    private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    private val _toastMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastMessages: SharedFlow<String> = _toastMessages.asSharedFlow()

    val uiState: StateFlow<SettingsUiState> = combine(
        reliabilityChecker.observeStatus(),
        repository.observeAppSettings(),
        _updateState,
    ) { reliability, settings, updateState ->
        SettingsUiState(
            reliabilityStatus = reliability,
            settings = settings,
            updateState = updateState,
            currentVersionName = currentVersionName,
            defaultGithubRepo = defaultGithubRepo,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = SettingsUiState(
            reliabilityStatus = reliabilityChecker.getCurrentStatus(),
            currentVersionName = currentVersionName,
            defaultGithubRepo = defaultGithubRepo,
        ),
    )

    fun refreshReliability() {
        reliabilityChecker.refresh()
        // If user just returned from Unknown App Sources settings, advance automatically
        val currentUpdate = _updateState.value
        if (currentUpdate is UpdateState.NeedsInstallPermission && updateManager.canInstall()) {
            downloadUpdate(currentUpdate.release)
        }
    }

    fun exactAlarmSettingsIntent(): Intent = reliabilityChecker.exactAlarmSettingsIntent()
    fun notificationSettingsIntent(): Intent = reliabilityChecker.notificationSettingsIntent()
    fun fullScreenIntentSettingsIntent(): Intent = reliabilityChecker.fullScreenIntentSettingsIntent()
    fun batteryOptimizationSettingsIntent(): Intent = reliabilityChecker.batteryOptimizationSettingsIntent()
    fun soundSettingsIntent(): Intent = reliabilityChecker.soundSettingsIntent()
    fun installPermissionIntent(): Intent = updateManager.requestInstallPermissionIntent()

    fun triggerTestAlarmNow() {
        viewModelScope.launch {
            val firstGroupId = repository.getAllGroupsWithAlarms().firstOrNull()?.group?.id
            ringingController.triggerTestAlarm(groupId = firstGroupId)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.updateAppSettings { it.copy(themeMode = mode) } }
    }

    fun setUseDynamicColor(enabled: Boolean) {
        viewModelScope.launch { repository.updateAppSettings { it.copy(useDynamicColor = enabled) } }
    }

    fun setUse24HourFormat(use24Hour: Boolean?) {
        viewModelScope.launch { repository.updateAppSettings { it.copy(use24HourFormat = use24Hour) } }
    }

    fun setVolumeButtonAction(action: VolumeButtonAction) {
        viewModelScope.launch { repository.updateAppSettings { it.copy(volumeButtonAction = action) } }
    }

    fun setFlipToSnoozeEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.updateAppSettings { it.copy(flipToSnoozeEnabled = enabled) } }
    }

    fun setDismissMethod(method: DismissMethod) {
        viewModelScope.launch {
            repository.updateAppSettings {
                it.copy(
                    dismissMethod = method,
                    dismissRequiresSlide = method == DismissMethod.SLIDE,
                )
            }
        }
    }

    fun setAwakeSkipRequiresHold(enabled: Boolean) {
        viewModelScope.launch { repository.updateAppSettings { it.copy(awakeSkipRequiresHold = enabled) } }
    }

    fun setPreAlarmNotificationMinutes(minutes: Int) {
        viewModelScope.launch {
            repository.updateAppSettings { it.copy(preAlarmNotificationMinutes = minutes.coerceAtLeast(0)) }
        }
    }

    fun setWakeUpCheckMinutes(minutes: Int) {
        viewModelScope.launch {
            repository.updateAppSettings { it.copy(wakeUpCheckMinutes = minutes.coerceIn(0, 30)) }
        }
    }

    fun setSpokenTimeEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.updateAppSettings { it.copy(spokenTimeEnabled = enabled) } }
    }

    fun setDefaultVibrationPattern(pattern: VibrationPattern) {
        viewModelScope.launch { repository.updateAppSettings { it.copy(defaultVibrationPattern = pattern) } }
    }

    fun setDefaultSunriseMinutes(minutes: Int) {
        viewModelScope.launch {
            repository.updateAppSettings { it.copy(defaultSunriseMinutes = minutes.coerceIn(0, 60)) }
        }
    }

    fun setHolidayCountryCode(countryCode: String) {
        val normalized = countryCode.trim().uppercase()
        viewModelScope.launch {
            repository.updateAppSettings { it.copy(holidayCountryCode = normalized) }
        }
    }

    fun setAlarmVolumeFloorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateAppSettings { it.copy(alarmVolumeFloorEnabled = enabled) }
            reliabilityChecker.refresh()
        }
    }

    fun setAlarmVolumeFloorPercent(percent: Int) {
        viewModelScope.launch {
            repository.updateAppSettings {
                it.copy(alarmVolumeFloorPercent = percent.coerceIn(20, 100))
            }
            reliabilityChecker.refresh()
        }
    }

    fun setAutoSilenceMinutes(minutes: Int) {
        viewModelScope.launch {
            repository.updateAppSettings { it.copy(autoSilenceMinutes = minutes.coerceAtLeast(0)) }
        }
    }

    fun setAutoUpdateCheckEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.updateAppSettings { it.copy(autoUpdateCheckEnabled = enabled) } }
    }

    fun setGithubRepo(repo: String) {
        viewModelScope.launch { repository.updateAppSettings { it.copy(githubRepo = repo.trim()) } }
    }

    fun checkForUpdates() {
        if (_updateState.value is UpdateState.Checking || _updateState.value is UpdateState.Downloading) return
        val repoSlug = uiState.value.effectiveGithubRepo
        if (repoSlug.isBlank()) {
            _updateState.value = UpdateState.NotConfigured
            _toastMessages.tryEmit("Set a GitHub repo first")
            return
        }
        viewModelScope.launch {
            _updateState.value = UpdateState.Checking
            val result = updateManager.checkForUpdate(
                repoSlug = repoSlug,
                currentVersionName = currentVersionName,
            )
            repository.updateLastUpdateCheck(timeProvider.nowEpochMillis())
            when (result) {
                is UpdateCheckResult.UpToDate -> {
                    _updateState.value = UpdateState.UpToDate
                    _toastMessages.tryEmit("Klok v$currentVersionName is up to date")
                }
                is UpdateCheckResult.UpdateAvailable -> {
                    _updateState.value = UpdateState.Available(result.release)
                }
                is UpdateCheckResult.NotConfigured -> {
                    _updateState.value = UpdateState.NotConfigured
                }
                is UpdateCheckResult.Error -> {
                    _updateState.value = UpdateState.Failed(
                        release = null,
                        message = result.message.ifBlank { "Could not reach GitHub Releases" },
                    )
                    _toastMessages.tryEmit(result.message.ifBlank { "Could not reach GitHub Releases" })
                }
            }
        }
    }

    fun downloadUpdate(release: ReleaseInfo) {
        if (!updateManager.canInstall()) {
            _updateState.value = UpdateState.NeedsInstallPermission(release)
            return
        }
        viewModelScope.launch {
            _updateState.value = UpdateState.Downloading(release, progressPercent = 0)
            try {
                val apkFile = updateManager.downloadUpdate(release) { pct ->
                    _updateState.value = UpdateState.Downloading(release, progressPercent = pct)
                }
                _updateState.value = UpdateState.ReadyToInstall(release, apkFile.absolutePath)
                updateManager.launchInstall(apkFile)
            } catch (e: Exception) {
                _updateState.value = UpdateState.Failed(
                    release = release,
                    message = e.message ?: "Download failed",
                )
            }
        }
    }

    fun launchInstallFromPath(apkPath: String) {
        val launched = updateManager.launchInstall(File(apkPath))
        if (!launched) {
            _toastMessages.tryEmit("Could not open Android package installer")
        }
    }

    fun skipUpdateVersion(versionName: String) {
        viewModelScope.launch {
            repository.updateLastUpdateCheck(
                epochMillis = timeProvider.nowEpochMillis(),
                dismissedVersion = versionName,
            )
            _updateState.value = UpdateState.Idle
        }
    }

    fun dismissUpdateDialog() {
        _updateState.value = UpdateState.Idle
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return SettingsViewModel(
                        repository = container.repository,
                        reliabilityChecker = container.reliabilityChecker,
                        ringingController = container.ringingController,
                        updateManager = container.updateManager,
                        timeProvider = container.timeProvider,
                    ) as T
                }
            }
    }
}
