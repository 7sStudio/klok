package com.sevenstudio.klok.engine

import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.RingingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RingingSessionManagerTest {

    private fun payload(
        alarmId: Long,
        groupId: Long,
        hour: Int,
        minute: Int,
        groupName: String = "Morning",
    ) = AlarmTriggerPayload(
        alarmId = alarmId,
        groupId = groupId,
        groupName = groupName,
        scheduledHour = hour,
        scheduledMinute = minute,
        triggerEpochMillis = 1_000_000L,
        crescendoSeconds = 30,
    )

    @Test
    fun sameGroupBackToBackAlarms_supersedePreviousAndNeverLeakQueue() {
        val manager = RingingSessionManager()

        // 7:23 fires
        val r1 = manager.onAlarmTriggered(payload(1, groupId = 10, hour = 7, minute = 23), nowEpochMillis = 100L)
        assertEquals(1L, r1.activeState.payload.alarmId)
        assertTrue(r1.supersededAlarmIds.isEmpty())
        assertEquals(0, manager.pendingQueueSize)

        // 7:25 fires while 7:23 is still ringing -> 7:25 supersedes 7:23
        val r2 = manager.onAlarmTriggered(payload(2, groupId = 10, hour = 7, minute = 25), nowEpochMillis = 200L)
        assertEquals(2L, r2.activeState.payload.alarmId)
        assertEquals(listOf(1L), r2.supersededAlarmIds)
        assertEquals(0, manager.pendingQueueSize)

        // 7:27 fires while 7:25 is still ringing -> 7:27 supersedes 7:25
        val r3 = manager.onAlarmTriggered(payload(3, groupId = 10, hour = 7, minute = 27), nowEpochMillis = 300L)
        assertEquals(3L, r3.activeState.payload.alarmId)
        assertEquals(listOf(2L), r3.supersededAlarmIds)
        assertEquals(0, manager.pendingQueueSize)

        // Dismissing 7:27 cleanly transitions to Idle
        val dismissed = manager.resolveCurrentAlarm(nowEpochMillis = 400L)
        assertEquals(3L, dismissed.resolvedPayload?.alarmId)
        assertEquals(RingingState.Idle, dismissed.nextActiveState)
        assertEquals(RingingState.Idle, manager.state.value)
    }

    @Test
    fun differentGroupOverlappingAlarms_queueAndPromoteWithoutDropping() {
        val manager = RingingSessionManager()

        // Group 10 alarm rings
        manager.onAlarmTriggered(payload(1, groupId = 10, hour = 7, minute = 30, groupName = "Work"), nowEpochMillis = 100L)

        // Group 20 alarm fires while Group 10 is still active
        val r2 = manager.onAlarmTriggered(payload(2, groupId = 20, hour = 7, minute = 30, groupName = "Meds"), nowEpochMillis = 200L)
        assertEquals(2L, r2.activeState.payload.alarmId)
        assertTrue(r2.supersededAlarmIds.isEmpty())
        assertEquals(1, manager.pendingQueueSize)

        // Dismiss Group 20 -> Group 10 is automatically promoted!
        val res1 = manager.resolveCurrentAlarm(nowEpochMillis = 300L)
        assertEquals(2L, res1.resolvedPayload?.alarmId)
        assertTrue(res1.nextActiveState is RingingState.Ringing)
        assertEquals(1L, (res1.nextActiveState as RingingState.Ringing).payload.alarmId)
        assertEquals(0, manager.pendingQueueSize)

        // Dismiss Group 10 -> Idle
        val res2 = manager.resolveCurrentAlarm(nowEpochMillis = 400L)
        assertEquals(1L, res2.resolvedPayload?.alarmId)
        assertEquals(RingingState.Idle, res2.nextActiveState)
    }

    @Test
    fun duplicateBroadcastForActiveAlarm_isIdempotent() {
        val manager = RingingSessionManager()
        val p = payload(1, groupId = 10, hour = 7, minute = 23)

        val r1 = manager.onAlarmTriggered(p, nowEpochMillis = 100L)
        assertFalse(r1.wasDuplicate)

        val r2 = manager.onAlarmTriggered(p, nowEpochMillis = 150L)
        assertTrue(r2.wasDuplicate)
        assertTrue(r2.supersededAlarmIds.isEmpty())
        assertEquals(0, manager.pendingQueueSize)
    }

    @Test
    fun awakeSkipGroup_dismissesActiveAndPreservesOtherGroupQueue() {
        val manager = RingingSessionManager()

        // Group 20 triggers first, then Group 10 triggers (Group 20 queued)
        manager.onAlarmTriggered(payload(20, groupId = 2, hour = 7, minute = 23, groupName = "Other"), nowEpochMillis = 100L)
        manager.onAlarmTriggered(payload(10, groupId = 1, hour = 7, minute = 25, groupName = "Morning"), nowEpochMillis = 200L)

        // User taps "Skip rest" on Group 1
        val result = manager.resolveAndSkipGroup(nowEpochMillis = 300L)
        assertEquals(10L, result.resolvedPayload?.alarmId)
        // Group 2's alarm is still promoted rather than lost!
        assertTrue(result.nextActiveState is RingingState.Ringing)
        assertEquals(20L, (result.nextActiveState as RingingState.Ringing).payload.alarmId)
    }

    @Test
    fun updateMetadataAndVolumeFraction_reflectedInStateFlow() {
        val manager = RingingSessionManager()
        manager.onAlarmTriggered(payload(1, groupId = 10, hour = 7, minute = 23), nowEpochMillis = 100L)

        val remaining = listOf(
            AlarmItem(id = 2, groupId = 10, hour = 7, minute = 25),
            AlarmItem(id = 3, groupId = 10, hour = 7, minute = 27),
        )
        manager.updateRemainingInGroup(1L, remaining)
        manager.updateVolumeFraction(0.65f)

        val state = manager.state.value as RingingState.Ringing
        assertEquals(2, state.remainingCount)
        assertEquals(2, state.remainingInGroupToday.size)
        assertEquals(0.65f, state.currentVolumeFraction, 0.001f)
    }
}
