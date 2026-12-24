package com.sevenstudio.klok.ui

import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.contract.AlarmRepository
import com.sevenstudio.klok.model.GroupPreset
import com.sevenstudio.klok.model.WeatherCondition
import com.sevenstudio.klok.model.WeatherSnapshot
import com.sevenstudio.klok.ui.home.HomeSnackbarAction
import com.sevenstudio.klok.ui.home.HomeSnackbarEvent
import com.sevenstudio.klok.ui.home.HomeViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun createSut(): Triple<HomeViewModel, FakeAlarmRepository, FakeTimeProvider> {
        val timeProvider = FakeTimeProvider()
        val scheduler = FakeAlarmScheduler()
        val repository = FakeAlarmRepository(timeProvider, scheduler)
        val viewModel = HomeViewModel(
            repository = repository,
            scheduler = scheduler,
            ringingController = FakeAlarmRingingController(),
            reliabilityChecker = FakeReliabilityChecker(),
            timeProvider = timeProvider,
            enableMinuteTicker = false,
        )
        return Triple(viewModel, repository, timeProvider)
    }

    @Test
    fun freshInstall_startsCompletelyEmpty() = runTest {
        val (vm, repository, _) = createSut()
        repository.seedDefaultDataIfEmpty()
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        val state = vm.uiState.value
        assertTrue(state.isLoaded)
        assertEquals(0, state.allGroupsCount)
        assertTrue(state.groups.isEmpty())
        assertNull(state.nextAlarm)
        assertNull(state.awakeCandidateGroup)

        collectJob.cancel()
    }

    @Test
    fun createFromHeavySleeperPreset_populatesClusterAndAutoExpands() = runTest {
        val (vm, _, _) = createSut()
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        assertEquals(0, vm.uiState.value.allGroupsCount)

        vm.createGroupFromPreset(GroupPreset.HEAVY_SLEEPER)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(1, state.allGroupsCount)
        val group = state.groups.first()
        assertEquals("Heavy sleeper", group.group.name)
        assertEquals(6, group.alarms.size)
        assertTrue(group.group.id in state.expandedGroupIds)
        assertNotNull(state.nextAlarm)
        assertEquals(7, state.nextAlarm?.alarm?.hour)
        assertEquals(23, state.nextAlarm?.alarm?.minute)
        assertNotNull(state.awakeCandidateGroup)
        assertEquals(6, state.awakeCandidateGroup?.remainingTodayCount)

        collectJob.cancel()
    }

    @Test
    fun masterToggleOffAndOn_updatesStateAndEmitsBedtimeConfirmation() = runTest {
        val (vm, repository, _) = createSut()
        val groupId = repository.createGroupFromPreset(GroupPreset.HEAVY_SLEEPER)
        val collectJob = launch { vm.uiState.collect {} }
        val snackbars = mutableListOf<HomeSnackbarEvent>()
        val snackbarJob = launch { vm.snackbarEvents.collect { snackbars.add(it) } }
        advanceUntilIdle()

        vm.setGroupEnabled(groupId, false)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.groups.first().group.isEnabled)
        assertNull(vm.uiState.value.nextAlarm)
        assertNull(vm.uiState.value.awakeCandidateGroup)

        vm.setGroupEnabled(groupId, true, use24Hour = true)
        advanceUntilIdle()

        assertTrue(vm.uiState.value.groups.first().group.isEnabled)
        assertTrue(snackbars.last().message.contains("armed"))
        assertTrue(snackbars.last().message.contains("07:23"))

        collectJob.cancel()
        snackbarJob.cancel()
    }

    @Test
    fun skipRemainingInGroupToday_emitsUndoAndCanResumeToday() = runTest {
        val (vm, repository, _) = createSut()
        val groupId = repository.createGroupFromPreset(GroupPreset.HEAVY_SLEEPER)
        val collectJob = launch { vm.uiState.collect {} }
        val snackbars = mutableListOf<HomeSnackbarEvent>()
        val snackbarJob = launch { vm.snackbarEvents.collect { snackbars.add(it) } }
        advanceUntilIdle()

        vm.skipRemainingInGroupToday(groupId, "Heavy sleeper")
        advanceUntilIdle()

        assertTrue(vm.uiState.value.groups.first().group.isSkippedAt(vm.uiState.value.nowEpochMillis))
        assertNull(vm.uiState.value.awakeCandidateGroup)
        assertEquals(1, snackbars.size)
        assertTrue(snackbars.first().action is HomeSnackbarAction.UndoSkipGroup)

        vm.performSnackbarAction(snackbars.first().action!!)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.groups.first().group.isSkippedAt(vm.uiState.value.nowEpochMillis))
        assertNotNull(vm.uiState.value.awakeCandidateGroup)

        collectJob.cancel()
        snackbarJob.cancel()
    }

    @Test
    fun shiftGroupAlarms_shiftsClusterAndSupportsUndo() = runTest {
        val (vm, repository, _) = createSut()
        val groupId = repository.createGroupFromPreset(GroupPreset.HEAVY_SLEEPER)
        val collectJob = launch { vm.uiState.collect {} }
        val snackbars = mutableListOf<HomeSnackbarEvent>()
        val snackbarJob = launch { vm.snackbarEvents.collect { snackbars.add(it) } }
        advanceUntilIdle()

        vm.shiftGroupAlarms(groupId, "Heavy sleeper", 30)
        advanceUntilIdle()

        val firstShifted = vm.uiState.value.groups.first().alarms.first()
        assertEquals(7, firstShifted.hour)
        assertEquals(53, firstShifted.minute)

        val undo = snackbars.last().action as HomeSnackbarAction.UndoShiftGroup
        vm.performSnackbarAction(undo)
        advanceUntilIdle()

        val restored = vm.uiState.value.groups.first().alarms.first()
        assertEquals(7, restored.hour)
        assertEquals(23, restored.minute)

        collectJob.cancel()
        snackbarJob.cancel()
    }

    @Test
    fun deleteGroupAndUndo_restoresGroupWithAllAlarms() = runTest {
        val (vm, repository, _) = createSut()
        repository.createGroupFromPreset(GroupPreset.HEAVY_SLEEPER)
        val collectJob = launch { vm.uiState.collect {} }
        val snackbars = mutableListOf<HomeSnackbarEvent>()
        val snackbarJob = launch { vm.snackbarEvents.collect { snackbars.add(it) } }
        advanceUntilIdle()

        val gwa = vm.uiState.value.groups.first()
        vm.deleteGroup(gwa)
        advanceUntilIdle()

        assertEquals(0, vm.uiState.value.allGroupsCount)
        val undoAction = snackbars.last().action as HomeSnackbarAction.UndoDeleteGroup
        vm.performSnackbarAction(undoAction)
        advanceUntilIdle()

        assertEquals(1, vm.uiState.value.allGroupsCount)
        assertEquals(6, vm.uiState.value.groups.first().alarms.size)

        collectJob.cancel()
        snackbarJob.cancel()
    }

    @Test
    fun searchFiltersGroupsByName() = runTest {
        val (vm, repository, _) = createSut()
        repository.createGroupFromPreset(GroupPreset.HEAVY_SLEEPER)
        repository.createGroupFromPreset(GroupPreset.GYM_MORNING)
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        assertEquals(2, vm.uiState.value.groups.size)

        vm.toggleSearch()
        vm.updateSearchQuery("Gym")
        advanceUntilIdle()

        assertEquals(1, vm.uiState.value.groups.size)
        assertEquals("Early gym", vm.uiState.value.groups.first().group.name)

        collectJob.cancel()
    }

    @Test
    fun clockTickPastLastAlarmOfDay_clearsStaleRemainingTodayAndAdvancesNextAlarm() = runTest {
        val (vm, repository, timeProvider) = createSut()
        repository.createGroupFromPreset(GroupPreset.HEAVY_SLEEPER)
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        assertNotNull(vm.uiState.value.awakeCandidateGroup)
        assertEquals(6, vm.uiState.value.awakeCandidateGroup?.remainingTodayCount)

        timeProvider.currentEpochMillis += 2 * 60 * 60 * 1000L
        vm.refreshClockAndReliability()
        advanceUntilIdle()

        assertNull(vm.uiState.value.awakeCandidateGroup)
        assertTrue(vm.uiState.value.groups.first().remainingTodayAlarmIds.isEmpty())
        val nextTrigger = vm.uiState.value.nextAlarm?.nextTriggerEpochMillis
        assertNotNull(nextTrigger)
        assertTrue(nextTrigger!! > timeProvider.currentEpochMillis)

        collectJob.cancel()
    }

    @Test
    fun standaloneQuickAlarms_appearInDedicatedLaneAndFeedNextAlarm() = runTest {
        val (vm, _, _) = createSut()
        val collectJob = launch { vm.uiState.collect {} }
        val snackbars = mutableListOf<HomeSnackbarEvent>()
        val snackbarJob = launch { vm.snackbarEvents.collect { snackbars.add(it) } }
        advanceUntilIdle()

        assertFalse(vm.uiState.value.hasAnyContent)

        vm.addStandaloneAlarm(AlarmItem(groupId = 0L, hour = 7, minute = 45, label = "Laundry"))
        advanceUntilIdle()

        val state = vm.uiState.value
        assertTrue(state.hasAnyContent)
        assertEquals(0, state.allGroupsCount)
        assertTrue(state.groups.isEmpty())
        assertEquals(1, state.standaloneAlarms.size)
        assertEquals("Laundry", state.standaloneAlarms.first().label)
        assertEquals(7, state.nextAlarm?.alarm?.hour)
        assertEquals(45, state.nextAlarm?.alarm?.minute)

        val quickAlarm = state.standaloneAlarms.first()
        vm.deleteAlarm(quickAlarm, "07:45", isStandalone = true)
        advanceUntilIdle()

        assertEquals(0, vm.uiState.value.totalStandaloneAlarmsCount)
        val undo = snackbars.last().action as HomeSnackbarAction.UndoDeleteAlarm
        assertTrue(undo.isStandalone)
        vm.performSnackbarAction(undo)
        advanceUntilIdle()

        assertEquals(1, vm.uiState.value.standaloneAlarms.size)

        collectJob.cancel()
        snackbarJob.cancel()
    }

    @Test
    fun reorderGroups_andMoveUpDown_persistExplicitGroupOrder() = runTest {
        val (vm, repository, _) = createSut()
        val firstId = repository.createGroupFromPreset(GroupPreset.HEAVY_SLEEPER)
        val secondId = repository.createGroupFromPreset(GroupPreset.GYM_MORNING)
        val thirdId = repository.createGroupFromPreset(GroupPreset.WEEKEND_EASE)
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        assertEquals(listOf(firstId, secondId, thirdId), vm.uiState.value.groups.map { it.group.id })

        vm.moveGroupDown(firstId)
        advanceUntilIdle()
        assertEquals(listOf(secondId, firstId, thirdId), vm.uiState.value.groups.map { it.group.id })
        assertEquals(listOf(secondId, firstId, thirdId), repository.lastReorderedGroupIds)

        vm.moveGroupUp(thirdId)
        advanceUntilIdle()
        assertEquals(listOf(secondId, thirdId, firstId), vm.uiState.value.groups.map { it.group.id })

        vm.reorderGroups(listOf(thirdId, firstId, secondId))
        advanceUntilIdle()
        assertEquals(listOf(thirdId, firstId, secondId), vm.uiState.value.groups.map { it.group.id })

        collectJob.cancel()
    }

    @Test
    fun moveAlarmToGroup_andSaveAlarmGroupChange_callRepositoryMove() = runTest {
        val (vm, repository, _) = createSut()
        val groupA = repository.createGroupFromPreset(GroupPreset.HEAVY_SLEEPER)
        val groupB = repository.createGroupFromPreset(GroupPreset.GYM_MORNING)
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        val alarmToMove = vm.uiState.value.groups.first { it.group.id == groupA }.alarms.first()
        vm.moveAlarmToGroup(alarmToMove.id, groupB, "07:23", "Early gym")
        advanceUntilIdle()

        assertEquals(1, repository.moveAlarmCallCount)
        assertEquals(alarmToMove.id, repository.lastMovedAlarmId)
        assertEquals(groupB, repository.lastMoveTargetGroupId)
        assertTrue(vm.uiState.value.groups.first { it.group.id == groupB }.alarms.any { it.id == alarmToMove.id })

        // Changing group via saveAlarm also routes through repository.moveAlarmToGroup
        val movedAlarm = vm.uiState.value.groups.first { it.group.id == groupB }.alarms.first { it.id == alarmToMove.id }
        vm.saveAlarm(movedAlarm.copy(groupId = groupA), previousGroupId = groupB)
        advanceUntilIdle()

        assertEquals(2, repository.moveAlarmCallCount)
        assertEquals(groupA, repository.lastMoveTargetGroupId)
        assertTrue(vm.uiState.value.groups.first { it.group.id == groupA }.alarms.any { it.id == alarmToMove.id })

        collectJob.cancel()
    }

    @Test
    fun homeViewModel_exposesCurrentDeviceTimeAndOptInWeatherSnapshot() = runTest {
        val timeProvider = FakeTimeProvider(
            currentEpochMillis = java.time.LocalDateTime.of(2026, 6, 15, 18, 42)
                .atZone(java.time.ZoneId.of("UTC"))
                .toInstant()
                .toEpochMilli(),
        )
        val scheduler = FakeAlarmScheduler()
        val repository = FakeAlarmRepository(timeProvider, scheduler)
        val snapshot = WeatherSnapshot(
            cityName = "Algiers",
            temperatureCelsius = 22.4,
            condition = WeatherCondition.CLEAR,
            isDay = true,
            fetchedAtEpochMillis = timeProvider.nowEpochMillis(),
        )
        val weatherRepo = FakeWeatherRepository(initialWeather = snapshot)
        val vm = HomeViewModel(
            repository = repository,
            scheduler = scheduler,
            ringingController = FakeAlarmRingingController(),
            reliabilityChecker = FakeReliabilityChecker(),
            timeProvider = timeProvider,
            enableMinuteTicker = false,
            weatherRepository = weatherRepo,
        )
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        assertEquals(18, vm.currentLocalTime().hour)
        assertEquals(42, vm.currentLocalTime().minute)
        assertNull(vm.uiState.value.weatherSnapshot)

        repository.updateAppSettings { it.copy(weatherBackdropEnabled = true) }
        advanceUntilIdle()
        assertEquals(snapshot, vm.uiState.value.weatherSnapshot)

        collectJob.cancel()
    }

    @Test
    fun undoingTheDeletionOfTheFirstGroup_putsItBackFirst() = runTest {
        val (vm, _, _) = createSut()
        val snackbars = mutableListOf<HomeSnackbarEvent>()
        val jobs = listOf(launch { vm.uiState.collect {} }, launch { vm.snackbarEvents.collect { snackbars += it } })
        advanceUntilIdle()
        GroupPreset.entries.take(3).forEach { vm.createGroupFromPreset(it) }
        advanceUntilIdle()
        val before = vm.uiState.value.allRegularGroups.map { it.group.name }

        vm.deleteGroup(vm.uiState.value.allRegularGroups.first())
        advanceUntilIdle()
        vm.performSnackbarAction(snackbars.last().action!!)
        advanceUntilIdle()

        assertEquals(before, vm.uiState.value.allRegularGroups.map { it.group.name })
        jobs.forEach { it.cancel() }
    }

    @Test
    fun changingOnlyTheTime_keepsTheRestAndCanBeUndone() = runTest {
        val (vm, repository, time) = createSut()
        val snackbars = mutableListOf<HomeSnackbarEvent>()
        val jobs = listOf(launch { vm.uiState.collect {} }, launch { vm.snackbarEvents.collect { snackbars += it } })
        vm.createGroupFromPreset(GroupPreset.HEAVY_SLEEPER)
        advanceUntilIdle()
        val alarm = vm.uiState.value.allRegularGroups.first().alarms.first()
            .copy(label = "Tea", skippedUntilEpochMillis = time.nowEpochMillis() + 86_400_000L, currentSnoozeCount = 2)
        repository.upsertAlarm(alarm)
        advanceUntilIdle()
        fun now() = vm.uiState.value.allRegularGroups.first().alarms.first { it.id == alarm.id }

        vm.changeAlarmTime(alarm, 9 * 60 + 5, use24Hour = true)
        advanceUntilIdle()
        assertEquals(9 * 60 + 5, now().totalMinutesOfDay)
        assertEquals("Tea", now().label)
        assertNull("An old skip must not silence the new time", now().skippedUntilEpochMillis)
        assertEquals(0, now().currentSnoozeCount)

        vm.performSnackbarAction(snackbars.last().action!!)
        advanceUntilIdle()
        assertEquals(alarm.totalMinutesOfDay, now().totalMinutesOfDay)
        jobs.forEach { it.cancel() }
    }

    @Test
    fun aFlippedSwitchShowsAtOnce_howeverLongItTakesToWrite() = runTest {
        val timeProvider = FakeTimeProvider()
        val scheduler = FakeAlarmScheduler()
        val slow = FakeAlarmRepository(timeProvider, scheduler)
        val mayWrite = CompletableDeferred<Unit>()
        val repository = object : AlarmRepository by slow {
            override suspend fun setGroupEnabled(groupId: Long, enabled: Boolean) {
                mayWrite.await()
                slow.setGroupEnabled(groupId, enabled)
            }
        }
        val vm = HomeViewModel(
            repository, scheduler, FakeAlarmRingingController(), FakeReliabilityChecker(), timeProvider, enableMinuteTicker = false,
        )
        val id = slow.createGroupFromPreset(GroupPreset.HEAVY_SLEEPER)
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.nextAlarm)

        vm.setGroupEnabled(id, false)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.groups.first().group.isEnabled)
        assertNull(vm.uiState.value.nextAlarm)
        assertTrue(slow.getGroupWithAlarms(id)!!.group.isEnabled)

        // On again before the first has been written: what counts is the last word, at every moment.
        vm.setGroupEnabled(id, true)
        val seen = mutableListOf<Boolean>()
        val watcher = launch { vm.uiState.collect { seen += it.groups.first().group.isEnabled } }
        advanceUntilIdle()
        seen.clear()
        mayWrite.complete(Unit)
        advanceUntilIdle()
        assertTrue("went back in between: $seen", seen.all { it })
        assertTrue(slow.getGroupWithAlarms(id)!!.group.isEnabled)

        // From here on the page follows the repository again.
        slow.setGroupEnabled(id, false)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.groups.first().group.isEnabled)
        watcher.cancel()
        collectJob.cancel()
    }

    @Test
    fun aFlipThatCannotBeWrittenIsTakenBack() = runTest {
        val timeProvider = FakeTimeProvider()
        val scheduler = FakeAlarmScheduler()
        val real = FakeAlarmRepository(timeProvider, scheduler)
        val repository = object : AlarmRepository by real {
            override suspend fun setAlarmEnabled(alarmId: Long, enabled: Boolean) = throw CancellationException("disk full")
        }
        val vm = HomeViewModel(
            repository, scheduler, FakeAlarmRingingController(), FakeReliabilityChecker(), timeProvider, enableMinuteTicker = false,
        )
        real.createGroupFromPreset(GroupPreset.HEAVY_SLEEPER)
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()
        val alarm = vm.uiState.value.groups.first().alarms.first()
        vm.setAlarmEnabled(alarm.id, false)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.groups.first().alarms.first { it.id == alarm.id }.isEnabled)
        collectJob.cancel()
    }
}
