package com.sevenstudio.klok.ui

import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.DismissMethod
import com.sevenstudio.klok.model.GroupColor
import com.sevenstudio.klok.model.GroupIcon
import com.sevenstudio.klok.model.LocationWeatherResult
import com.sevenstudio.klok.model.ReleaseInfo
import com.sevenstudio.klok.model.RepeatSchedule
import com.sevenstudio.klok.model.ThemeMode
import com.sevenstudio.klok.model.UpdateCheckResult
import com.sevenstudio.klok.model.UpdateState
import com.sevenstudio.klok.model.VibrationPattern
import com.sevenstudio.klok.model.VolumeButtonAction
import com.sevenstudio.klok.model.WeatherCity
import com.sevenstudio.klok.model.WeatherProvider
import com.sevenstudio.klok.ui.common.TimeFormatting
import com.sevenstudio.klok.ui.editor.AlarmEditorViewModel
import com.sevenstudio.klok.ui.editor.GroupEditorViewModel
import com.sevenstudio.klok.ui.settings.SettingsViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalTime

@OptIn(ExperimentalCoroutinesApi::class)
class EditorAndSettingsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun groupEditor_createsGroupWithProgressiveVolumeAndSpokenTime() = runTest {
        val repo = FakeAlarmRepository()
        val previewer = FakeAlarmSoundPreviewer()
        val vibrationPreviewer = FakeVibrationPreviewer()
        val vm = GroupEditorViewModel(
            repository = repo,
            groupId = null,
            soundPreviewer = previewer,
            vibrationPreviewer = vibrationPreviewer,
        )

        vm.updateName("Weekday Sprint")
        vm.updateColor(GroupColor.OCEAN)
        vm.updateIcon(GroupIcon.WORK)
        vm.updateSnoozeMinutes(5)
        vm.updateProgressiveVolumeEnabled(true)
        vm.updateProgressiveStartPercent(25)
        vm.updateProgressiveMaxPercent(95)
        vm.updateCrescendoSeconds(60)
        vm.updateSpokenTimeEnabled(true)
        vm.updateVibrationPattern(VibrationPattern.HEARTBEAT)
        vm.updateSunriseMinutes(3)
        vm.updateSkipPublicHolidays(true)
        vm.updateDecreasingSnoozeEnabled(true)
        vm.updateCustomEmoji("")

        // Toggle inline 3s progressive sound preview on and off
        vm.toggleSoundPreview()
        assertTrue(vm.isPreviewing.value)
        assertEquals(1, previewer.startCount)
        assertEquals(true, previewer.lastProgressiveEnabled)
        assertEquals(25, previewer.lastStartPercent)
        assertEquals(95, previewer.lastMaxPercent)

        vm.toggleSoundPreview()
        assertFalse(vm.isPreviewing.value)
        assertEquals(1, previewer.stopCount)

        vm.save()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isDone)
        val saved = repo.getAllGroupsWithAlarms().first().group
        assertEquals("Weekday Sprint", saved.name)
        assertEquals(GroupColor.OCEAN, saved.color)
        assertEquals(GroupIcon.WORK, saved.icon)
        assertEquals(5, saved.defaultSnoozeMinutes)
        assertEquals(25, saved.progressiveStartPercent)
        assertEquals(95, saved.progressiveMaxPercent)
        assertEquals(60, saved.defaultCrescendoSeconds)
        assertTrue(saved.spokenTimeEnabled)
        assertEquals(VibrationPattern.HEARTBEAT, saved.vibrationPattern)
        assertEquals(1, vibrationPreviewer.previewCount)
        assertEquals(VibrationPattern.HEARTBEAT, vibrationPreviewer.lastPattern)
        assertEquals(3, saved.sunriseMinutes)
        assertTrue(saved.skipPublicHolidays)
        assertTrue(saved.decreasingSnoozeEnabled)
        assertNull(saved.customEmoji)
    }

    @Test
    fun alarmEditor_loadsExistingAlarmAndPreservesSkipAndMaxSnoozeOnLabelEdit() = runTest {
        val repo = FakeAlarmRepository()
        val groupId = repo.createGroup(
            AlarmGroup(name = "Morning", defaultSchedule = RepeatSchedule.WEEKDAYS),
            listOf(
                AlarmItem(
                    groupId = 0L,
                    hour = 7,
                    minute = 23,
                    label = "First",
                    maxSnoozeCountOverride = 5,
                    skippedUntilEpochMillis = 9_999_999L,
                    snoozedUntilEpochMillis = 8_888_888L,
                    currentSnoozeCount = 1,
                )
            ),
        )
        val alarmId = repo.getGroupWithAlarms(groupId)!!.alarms.first().id

        val vm = AlarmEditorViewModel(repo, initialGroupId = groupId, alarmId = alarmId)
        advanceUntilIdle()

        assertEquals(7, vm.uiState.value.hour)
        assertEquals(23, vm.uiState.value.minute)
        assertEquals("First", vm.uiState.value.label)
        assertEquals(5, vm.uiState.value.maxSnoozeCountOverride)

        // Edit label & schedule without changing time -> skip/snooze preserved
        vm.updateLabel("Updated")
        vm.updateCustomSchedule(RepeatSchedule.DAILY)
        vm.updateSnoozeMinutesOverride(10)
        vm.updateVibrationPatternOverride(VibrationPattern.STRONG)
        vm.updateProgressiveStartOverride(15)
        vm.updateProgressiveMaxOverride(85)
        vm.save(currentHour = 7, currentMinute = 23)
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isDone)
        val updated = repo.getAlarmWithGroup(alarmId)!!.alarm
        assertEquals("Updated", updated.label)
        assertEquals(RepeatSchedule.DAILY, updated.scheduleOverride)
        assertEquals(10, updated.snoozeMinutesOverride)
        assertEquals(VibrationPattern.STRONG, updated.vibrationPatternOverride)
        assertEquals(5, updated.maxSnoozeCountOverride)
        assertEquals(15, updated.progressiveStartPercentOverride)
        assertEquals(85, updated.progressiveMaxPercentOverride)
        assertEquals(9_999_999L, updated.skippedUntilEpochMillis)
        assertEquals(8_888_888L, updated.snoozedUntilEpochMillis)
        assertEquals(1, updated.currentSnoozeCount)
    }

    @Test
    fun settingsViewModel_updatesWakeControlsAndChecksGitHubRelease() = runTest {
        val repo = FakeAlarmRepository()
        val groupId = repo.createGroup(AlarmGroup(name = "Morning"))
        val checker = FakeReliabilityChecker()
        val ringingController = FakeAlarmRingingController()
        val release = ReleaseInfo(
            versionName = "1.2.0",
            notes = "Progressive volume & swipe gestures",
            apkUrl = "https://github.com/7sStudio/klok/releases/download/v1.2.0/klok.apk",
            apkSizeBytes = 12_500_000L,
        )
        val updateManager = FakeUpdateManager(
            nextCheckResult = UpdateCheckResult.UpdateAvailable(release),
            installPermissionGranted = true,
        )
        val timeProvider = FakeTimeProvider()
        val weatherRepo = FakeWeatherRepository().apply {
            searchResults = listOf(
                WeatherCity(name = "Algiers", country = "Algeria", latitude = 36.7538, longitude = 3.0588),
            )
            currentLocationCity = WeatherCity(
                name = "Paris",
                country = "France",
                latitude = 48.8566,
                longitude = 2.3522,
            )
        }
        val vibrationPreviewer = FakeVibrationPreviewer()
        val vm = SettingsViewModel(
            repository = repo,
            reliabilityChecker = checker,
            ringingController = ringingController,
            updateManager = updateManager,
            timeProvider = timeProvider,
            currentVersionName = "1.2.0",
            defaultGithubRepo = "7sStudio/klok",
            weatherRepository = weatherRepo,
            vibrationPreviewer = vibrationPreviewer,
        )
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        vm.setThemeMode(ThemeMode.DARK)
        vm.setUseDynamicColor(false)
        vm.setVolumeButtonAction(VolumeButtonAction.DISMISS)
        vm.setFlipToSnoozeEnabled(false)
        vm.setDismissMethod(DismissMethod.MATH_EASY)
        vm.setAwakeSkipRequiresHold(false)
        vm.setShowNextAlarmNotification(false)
        vm.setPreAlarmNotificationMinutes(60)
        vm.setWakeUpCheckMinutes(5)
        vm.setSpokenTimeEnabled(true)
        vm.setDefaultVibrationPattern(VibrationPattern.GENTLE)
        vm.setDefaultSunriseMinutes(5)
        vm.setHolidayCountryCode("dz")
        vm.setWeatherBackdropEnabled(true)
        vm.setWeatherProvider(WeatherProvider.METEO_FRANCE)
        vm.useCurrentLocation()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.settings.weatherUseCurrentLocation)
        assertEquals("Paris", vm.uiState.value.settings.weatherCityName)
        assertEquals(1, weatherRepo.currentLocationRefreshCount)

        vm.searchWeatherCities("Algiers", debounceMs = 0L)
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.citySearchResults.size)
        vm.selectWeatherCity(vm.uiState.value.citySearchResults.first())
        vm.setAutoUpdateCheckEnabled(true)
        vm.triggerTestAlarmNow()
        vm.checkForUpdates()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(ThemeMode.DARK, state.settings.themeMode)
        assertFalse(state.settings.useDynamicColor)
        assertEquals(VolumeButtonAction.DISMISS, state.settings.volumeButtonAction)
        assertFalse(state.settings.flipToSnoozeEnabled)
        assertEquals(DismissMethod.MATH_EASY, state.settings.dismissMethod)
        assertFalse(state.settings.awakeSkipRequiresHold)
        assertFalse(state.settings.showNextAlarmNotification)
        assertEquals(60, state.settings.preAlarmNotificationMinutes)
        assertEquals(5, state.settings.wakeUpCheckMinutes)
        assertTrue(state.settings.spokenTimeEnabled)
        assertEquals(VibrationPattern.GENTLE, state.settings.defaultVibrationPattern)
        assertEquals(1, vibrationPreviewer.previewCount)
        assertEquals(VibrationPattern.GENTLE, vibrationPreviewer.lastPattern)
        assertEquals(5, state.settings.defaultSunriseMinutes)
        assertEquals("DZ", state.settings.holidayCountryCode)
        assertTrue(state.settings.weatherBackdropEnabled)
        assertEquals(WeatherProvider.METEO_FRANCE, state.settings.weatherProvider)
        assertFalse(state.settings.weatherUseCurrentLocation)
        assertEquals("Algiers", state.settings.weatherCityName)
        assertEquals("Algiers", weatherRepo.lastSelectedCity?.name)
        assertTrue(weatherRepo.refreshCount >= 1)
        assertTrue(state.settings.autoUpdateCheckEnabled)
        assertEquals(1, ringingController.testAlarmTriggeredCount)
        assertEquals(groupId, ringingController.lastTestAlarmGroupId)
        assertTrue(state.updateState is UpdateState.Available)
        assertEquals("1.2.0", (state.updateState as UpdateState.Available).release.versionName)

        vm.downloadUpdate(release)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.updateState is UpdateState.ReadyToInstall)
        assertEquals(1, updateManager.downloadCount)
        assertEquals(1, updateManager.installLaunchCount)

        collectJob.cancel()
    }

    @Test
    fun timeFormatting_formatsCountdownAndRangesCleanly() {
        val now = 1_000_000L
        assertEquals("in < 1m", TimeFormatting.formatCountdown(now + 30_000L, now))
        assertEquals("in 14m", TimeFormatting.formatCountdown(now + 14 * 60_000L, now))
        assertEquals("in 6h 42m", TimeFormatting.formatCountdown(now + (6 * 60 + 42) * 60_000L, now))

        val alarms = listOf(
            AlarmItem(groupId = 1L, hour = 7, minute = 23),
            AlarmItem(groupId = 1L, hour = 8, minute = 50),
        )
        assertEquals("07:23\u201308:50", TimeFormatting.formatCompactTimeRange(alarms, use24Hour = true))
        assertEquals("7:23\u20138:50 AM", TimeFormatting.formatCompactTimeRange(alarms, use24Hour = false))
        assertEquals("07:23", TimeFormatting.formatTime(LocalTime.of(7, 23), use24Hour = true))
        assertNull(TimeFormatting.formatTimeParts(LocalTime.of(7, 23), use24Hour = true).meridiem)
        assertEquals("2m", TimeFormatting.formatCrescendoLabel(120))
        assertEquals("9m \u2192 6m \u2192 4m", TimeFormatting.formatDecreasingSnoozePreview(9))
        val zone = java.time.ZoneId.of("UTC")
        assertEquals("Rings in 14m", TimeFormatting.formatRingsInLabel(now + 14 * 60_000L, now, zone))
    }

    @Test
    fun alarmEditor_newAlarmDefaultsToCurrentDeviceTimeAndPreviewsVibration() = runTest {
        val repo = FakeAlarmRepository()
        val timeProvider = FakeTimeProvider(
            currentEpochMillis = java.time.LocalDateTime.of(2026, 6, 15, 14, 42)
                .atZone(java.time.ZoneId.of("UTC"))
                .toInstant()
                .toEpochMilli(),
        )
        val vibrationPreviewer = FakeVibrationPreviewer()
        val vm = AlarmEditorViewModel(
            repository = repo,
            initialGroupId = null,
            alarmId = null,
            timeProvider = timeProvider,
            vibrationPreviewer = vibrationPreviewer,
        )

        assertEquals(14, vm.uiState.value.hour)
        assertEquals(42, vm.uiState.value.minute)

        vm.updateVibrationPatternOverride(VibrationPattern.STRONG)
        assertEquals(1, vibrationPreviewer.previewCount)
        assertEquals(VibrationPattern.STRONG, vibrationPreviewer.lastPattern)
    }

    @Test
    fun settingsViewModel_handlesAllLocationWeatherResultsAndResetsSpinner() = runTest {
        val repo = FakeAlarmRepository()
        val weatherRepo = FakeWeatherRepository()
        val vm = SettingsViewModel(
            repository = repo,
            reliabilityChecker = FakeReliabilityChecker(),
            ringingController = FakeAlarmRingingController(),
            updateManager = FakeUpdateManager(),
            timeProvider = FakeTimeProvider(),
            weatherRepository = weatherRepo,
        )
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        // 1. PermissionDenied
        weatherRepo.currentLocationResult = LocationWeatherResult.PermissionDenied
        vm.useCurrentLocation()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLocatingCity)
        assertEquals("Location permission denied", vm.uiState.value.locationFeedback?.message)
        assertFalse(vm.uiState.value.locationFeedback?.showOpenLocationSettings ?: true)

        // 2. LocationDisabled -> offers "Open settings"
        weatherRepo.currentLocationResult = LocationWeatherResult.LocationDisabled
        vm.useCurrentLocation()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLocatingCity)
        assertEquals("Turn on device location", vm.uiState.value.locationFeedback?.message)
        assertTrue(vm.uiState.value.locationFeedback?.showOpenLocationSettings == true)

        // 3. FixUnavailable
        weatherRepo.currentLocationResult = LocationWeatherResult.FixUnavailable
        vm.useCurrentLocation()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLocatingCity)
        assertEquals(
            "Could not get location. Search a city instead.",
            vm.uiState.value.locationFeedback?.message,
        )

        // 4. Success -> clears feedback, updates settings, invokes onResolved
        var resolvedCalled = false
        val lyon = WeatherCity(name = "Lyon", country = "France", latitude = 45.764, longitude = 4.8357)
        weatherRepo.currentLocationResult = LocationWeatherResult.Success(lyon, null)
        vm.useCurrentLocation(onResolved = { resolvedCalled = true })
        advanceUntilIdle()
        assertTrue(resolvedCalled)
        assertFalse(vm.uiState.value.isLocatingCity)
        assertNull(vm.uiState.value.locationFeedback)
        assertTrue(vm.uiState.value.settings.weatherUseCurrentLocation)
        assertEquals("Lyon", vm.uiState.value.settings.weatherCityName)

        collectJob.cancel()
    }
}
