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
import com.sevenstudio.klok.contract.VibrationPreviewer
import com.sevenstudio.klok.contract.WeatherRepository
import com.sevenstudio.klok.engine.GitHubUpdateManager
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.DismissMethod
import com.sevenstudio.klok.model.FaceDownMode
import com.sevenstudio.klok.model.LocationWeatherResult
import com.sevenstudio.klok.model.ReleaseInfo
import com.sevenstudio.klok.model.ReliabilityStatus
import com.sevenstudio.klok.model.ThemeMode
import com.sevenstudio.klok.model.UpdateCheckResult
import com.sevenstudio.klok.model.UpdateState
import com.sevenstudio.klok.model.VibrationPattern
import com.sevenstudio.klok.model.VolumeButtonAction
import com.sevenstudio.klok.model.WeatherCity
import com.sevenstudio.klok.model.WeatherProvider
import com.sevenstudio.klok.model.WeatherSnapshot
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class LocationFeedback(
    val message: String,
    val showOpenLocationSettings: Boolean = false,
)

data class SettingsUiState(
    val reliabilityStatus: ReliabilityStatus = ReliabilityStatus(),
    val settings: AppSettings = AppSettings(),
    val updateState: UpdateState = UpdateState.Idle,
    val currentWeather: WeatherSnapshot? = null,
    val citySearchResults: List<WeatherCity> = emptyList(),
    val isSearchingCities: Boolean = false,
    val isLocatingCity: Boolean = false,
    val locationFeedback: LocationFeedback? = null,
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
    private val weatherRepository: WeatherRepository? = null,
    private val vibrationPreviewer: VibrationPreviewer? = null,
) : ViewModel() {

    private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    private val _citySearchResults = MutableStateFlow<List<WeatherCity>>(emptyList())
    private val _isSearchingCities = MutableStateFlow(false)
    private val _isLocatingCity = MutableStateFlow(false)
    private val _locationFeedback = MutableStateFlow<LocationFeedback?>(null)
    private val _toastMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastMessages: SharedFlow<String> = _toastMessages.asSharedFlow()

    private var citySearchJob: Job? = null

    private val weatherFlow: Flow<WeatherSnapshot?> =
        weatherRepository?.currentWeather ?: flowOf(null)

    private val weatherUiFlow = combine(
        weatherFlow,
        _citySearchResults,
        _isSearchingCities,
        _isLocatingCity,
        _locationFeedback,
    ) { snapshot, results, searching, locating, feedback ->
        WeatherUiData(
            currentWeather = snapshot,
            citySearchResults = results,
            isSearchingCities = searching,
            isLocatingCity = locating,
            locationFeedback = feedback,
        )
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        reliabilityChecker.observeStatus(),
        repository.observeAppSettings(),
        _updateState,
        weatherUiFlow,
    ) { reliability, settings, updateState, weatherUi ->
        SettingsUiState(
            reliabilityStatus = reliability,
            settings = settings,
            updateState = updateState,
            currentWeather = weatherUi.currentWeather,
            citySearchResults = weatherUi.citySearchResults,
            isSearchingCities = weatherUi.isSearchingCities,
            isLocatingCity = weatherUi.isLocatingCity,
            locationFeedback = weatherUi.locationFeedback,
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
    fun totalSilenceSettingsIntent(): Intent = reliabilityChecker.totalSilenceSettingsIntent()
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

    fun setGoodnightCheckEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.updateAppSettings { it.copy(goodnightCheckEnabled = enabled) } }
    }

    fun setEveningHour(hour: Int) {
        viewModelScope.launch { repository.updateAppSettings { it.copy(eveningHour = hour.coerceIn(0, 23)) } }
    }

    fun setFaceDownMode(mode: FaceDownMode) {
        viewModelScope.launch { repository.updateAppSettings { it.copy(faceDownMode = mode) } }
    }

    fun setWeatherEarlyMinutes(minutes: Int) {
        viewModelScope.launch { repository.updateAppSettings { it.copy(weatherEarlyMinutes = minutes.coerceIn(0, 60)) } }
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
        vibrationPreviewer?.preview(pattern)
        viewModelScope.launch { repository.updateAppSettings { it.copy(defaultVibrationPattern = pattern) } }
    }

    fun setShowNextAlarmNotification(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateAppSettings { it.copy(showNextAlarmNotification = enabled) }
        }
    }

    fun setWeatherBackdropEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateAppSettings { it.copy(weatherBackdropEnabled = enabled) }
            if (enabled && uiState.value.settings.weatherCityName.isNotBlank()) {
                runCatching { weatherRepository?.refreshWeather(force = false) }
            }
        }
    }

    fun setWeatherProvider(provider: WeatherProvider) {
        viewModelScope.launch {
            repository.updateAppSettings { it.copy(weatherProvider = provider) }
            if (uiState.value.settings.weatherBackdropEnabled) {
                runCatching { weatherRepository?.refreshWeather(force = true) }
            }
        }
    }

    fun useCurrentLocation(onResolved: (() -> Unit)? = null) {
        if (_isLocatingCity.value) return
        val repo = weatherRepository ?: return
        viewModelScope.launch {
            _isLocatingCity.value = true
            _locationFeedback.value = null
            try {
                val result = runCatching { repo.refreshWithCurrentLocation() }
                    .getOrDefault(LocationWeatherResult.FixUnavailable)
                when (result) {
                    is LocationWeatherResult.Success -> {
                        repository.updateAppSettings {
                            it.copy(
                                weatherUseCurrentLocation = true,
                                weatherCityName = result.city.name,
                                weatherLatitude = result.city.latitude,
                                weatherLongitude = result.city.longitude,
                            )
                        }
                        _locationFeedback.value = null
                        _toastMessages.tryEmit("Weather set to ${result.city.name}")
                        onResolved?.invoke()
                    }
                    LocationWeatherResult.PermissionDenied -> {
                        val msg = "Location permission denied"
                        _locationFeedback.value = LocationFeedback(msg)
                        _toastMessages.tryEmit(msg)
                    }
                    LocationWeatherResult.LocationDisabled -> {
                        val msg = "Turn on device location"
                        _locationFeedback.value = LocationFeedback(msg, showOpenLocationSettings = true)
                        _toastMessages.tryEmit(msg)
                    }
                    LocationWeatherResult.FixUnavailable -> {
                        val msg = "Could not get location. Search a city instead."
                        _locationFeedback.value = LocationFeedback(msg)
                        _toastMessages.tryEmit(msg)
                    }
                }
            } finally {
                _isLocatingCity.value = false
            }
        }
    }

    fun onLocationPermissionDenied() {
        val msg = "Location permission denied"
        _locationFeedback.value = LocationFeedback(msg)
        _toastMessages.tryEmit(msg)
    }

    fun searchWeatherCities(query: String, debounceMs: Long = 350L) {
        citySearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _citySearchResults.value = emptyList()
            _isSearchingCities.value = false
            return
        }
        val repo = weatherRepository ?: return
        citySearchJob = viewModelScope.launch {
            _isSearchingCities.value = true
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            val results = runCatching { repo.searchCities(trimmed) }.getOrDefault(emptyList())
            _citySearchResults.value = results
            _isSearchingCities.value = false
        }
    }

    fun clearWeatherCitySearch() {
        citySearchJob?.cancel()
        _citySearchResults.value = emptyList()
        _isSearchingCities.value = false
        _locationFeedback.value = null
    }

    fun selectWeatherCity(city: WeatherCity?) {
        clearWeatherCitySearch()
        viewModelScope.launch {
            runCatching { weatherRepository?.setCity(city) }
            repository.updateAppSettings {
                it.copy(
                    weatherUseCurrentLocation = false,
                    weatherCityName = city?.name.orEmpty(),
                    weatherLatitude = city?.latitude,
                    weatherLongitude = city?.longitude,
                )
            }
            if (city != null && uiState.value.settings.weatherBackdropEnabled) {
                runCatching { weatherRepository?.refreshWeather(force = true) }
            }
        }
    }

    override fun onCleared() {
        citySearchJob?.cancel()
        vibrationPreviewer?.cancel()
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

    private data class WeatherUiData(
        val currentWeather: WeatherSnapshot?,
        val citySearchResults: List<WeatherCity>,
        val isSearchingCities: Boolean,
        val isLocatingCity: Boolean,
        val locationFeedback: LocationFeedback?,
    )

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
                        weatherRepository = container.weatherRepository,
                        vibrationPreviewer = container.vibrationPreviewer,
                    ) as T
                }
            }
    }
}
