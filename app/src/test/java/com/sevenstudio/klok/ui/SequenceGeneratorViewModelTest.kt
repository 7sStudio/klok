package com.sevenstudio.klok.ui

import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.ui.sequence.SequenceGeneratorViewModel
import com.sevenstudio.klok.ui.sequence.SequenceMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalTime

@OptIn(ExperimentalCoroutinesApi::class)
class SequenceGeneratorViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun intervalBurst_generatesPreviewAndAddsToExistingGroup() = runTest {
        val repo = FakeAlarmRepository()
        val groupId = repo.createGroup(AlarmGroup(name = "Morning"))
        val vm = SequenceGeneratorViewModel(repo, initialGroupId = groupId)
        advanceUntilIdle()

        vm.setMode(SequenceMode.INTERVAL_BURST)
        vm.setStartTime(7, 23)
        vm.setIntervalMinutes(2)
        vm.setCount(4)

        assertEquals(
            listOf(
                LocalTime.of(7, 23),
                LocalTime.of(7, 25),
                LocalTime.of(7, 27),
                LocalTime.of(7, 29),
            ),
            vm.uiState.value.previewTimes,
        )

        vm.confirmAndAdd()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.savedSuccessfully)
        val updatedGroup = repo.getGroupWithAlarms(groupId)
        assertEquals(4, updatedGroup?.alarms?.size)
    }

    @Test
    fun customCluster_supportsOffsetChipsAndQuickTextParsing() = runTest {
        val repo = FakeAlarmRepository()
        val vm = SequenceGeneratorViewModel(repo, initialGroupId = null)
        advanceUntilIdle()

        vm.setMode(SequenceMode.CUSTOM_CLUSTER)
        vm.clearCustomTimes()
        vm.updateRawQuickText("7:23, 7:25, 7:27, 7:30")
        vm.parseAndAddQuickText()
        vm.appendOffsetMinutes(30) // 8:00
        vm.appendOffsetMinutes(50) // 8:50

        assertEquals(
            listOf(
                LocalTime.of(7, 23),
                LocalTime.of(7, 25),
                LocalTime.of(7, 27),
                LocalTime.of(7, 30),
                LocalTime.of(8, 0),
                LocalTime.of(8, 50),
            ),
            vm.uiState.value.previewTimes,
        )

        vm.updateNewGroupName("Heavy Sleeper")
        vm.confirmAndAdd()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.savedSuccessfully)
        val allGroups = repo.getAllGroupsWithAlarms()
        assertEquals(1, allGroups.size)
        assertEquals("Heavy Sleeper", allGroups.first().group.name)
        assertEquals(6, allGroups.first().alarms.size)
    }

    @Test
    fun customCluster_removingChipUpdatesPreview() = runTest {
        val repo = FakeAlarmRepository()
        val vm = SequenceGeneratorViewModel(repo, initialGroupId = null)
        advanceUntilIdle()

        vm.setMode(SequenceMode.CUSTOM_CLUSTER)
        vm.applyHeavySleeperSampleCluster()
        assertEquals(6, vm.uiState.value.previewTimes.size)

        vm.removeCustomTime(LocalTime.of(8, 50))
        assertEquals(5, vm.uiState.value.previewTimes.size)
    }

    @Test
    fun initialStartTime_defaultsToCurrentDeviceTime() = runTest {
        val repo = FakeAlarmRepository()
        val timeProvider = FakeTimeProvider(
            currentEpochMillis = java.time.LocalDateTime.of(2026, 6, 15, 16, 15)
                .atZone(java.time.ZoneId.of("UTC"))
                .toInstant()
                .toEpochMilli(),
        )
        val vm = SequenceGeneratorViewModel(
            repository = repo,
            initialGroupId = null,
            timeProvider = timeProvider,
        )
        advanceUntilIdle()

        assertEquals(16, vm.uiState.value.startHour)
        assertEquals(15, vm.uiState.value.startMinute)
        assertEquals(listOf(LocalTime.of(16, 15)), vm.uiState.value.customTimes)
    }
}
