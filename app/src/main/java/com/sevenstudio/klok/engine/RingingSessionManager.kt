package com.sevenstudio.klok.engine

import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.RingingState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Pure, thread-safe state machine governing active and overlapping/back-to-back ringing sessions.
 *
 * Overlapping cluster rules:
 * - Same group (e.g. 7:25 fires while 7:23 is ringing): 7:25 atomically supersedes 7:23 and
 *   reports 7:23 in [TriggerResult.supersededAlarmIds] so the service cleans up/reschedules 7:23.
 * - Different group (e.g. Group B fires while Group A is ringing): Group B becomes active and
 *   Group A is preserved in the pending queue so dismissing/snoozing Group B seamlessly transitions
 *   back to Group A with zero dropped alarms.
 * - Duplicate broadcast for the already-active `alarmId`: idempotent update without duplicating.
 * - "Skip rest": dismisses active alarm, purges any queued alarms from
 *   the same group, and promotes the next queued alarm from another group (if any) or goes [RingingState.Idle].
 */
class RingingSessionManager {

    data class TriggerResult(
        val activeState: RingingState.Ringing,
        val supersededAlarmIds: List<Long> = emptyList(),
        val wasDuplicate: Boolean = false,
    )

    data class ResolutionResult(
        val resolvedPayload: AlarmTriggerPayload?,
        val purgedSameGroupAlarmIds: List<Long> = emptyList(),
        val nextActiveState: RingingState,
    )

    private val lock = Any()
    private val queuedPayloads = ArrayDeque<AlarmTriggerPayload>()
    private val _state = MutableStateFlow<RingingState>(RingingState.Idle)
    val state: StateFlow<RingingState> = _state.asStateFlow()

    val pendingQueueSize: Int
        get() = synchronized(lock) { queuedPayloads.size }

    fun onAlarmTriggered(
        payload: AlarmTriggerPayload,
        nowEpochMillis: Long,
        remainingInGroupToday: List<AlarmItem> = emptyList(),
    ): TriggerResult = synchronized(lock) {
        val current = _state.value
        val superseded = mutableListOf<Long>()

        if (current is RingingState.Ringing) {
            if (current.payload.alarmId == payload.alarmId) {
                val updated = current.copy(
                    payload = payload,
                    remainingInGroupToday = remainingInGroupToday.ifEmpty { current.remainingInGroupToday },
                )
                _state.value = updated
                return@synchronized TriggerResult(
                    activeState = updated,
                    supersededAlarmIds = emptyList(),
                    wasDuplicate = true,
                )
            }

            if (payload.groupId > 0L && current.payload.groupId == payload.groupId) {
                // Same-group cluster alarm (e.g. 7:25 firing while 7:23 is still active):
                // atomically supersede 7:23 and mark it for clean dismissal/reschedule.
                superseded.add(current.payload.alarmId)
            } else {
                // Different group: preserve the interrupted alarm in the queue so it is never dropped.
                if (queuedPayloads.none { it.alarmId == current.payload.alarmId }) {
                    queuedPayloads.addLast(current.payload)
                }
            }
        }

        // Remove any stale queued entry for the newly active alarm or earlier alarms in the same group.
        val iterator = queuedPayloads.iterator()
        while (iterator.hasNext()) {
            val queued = iterator.next()
            when {
                queued.alarmId == payload.alarmId -> iterator.remove()
                payload.groupId > 0L && queued.groupId == payload.groupId -> {
                    superseded.add(queued.alarmId)
                    iterator.remove()
                }
            }
        }

        val nextActive = RingingState.Ringing(
            payload = payload,
            startedAtEpochMillis = nowEpochMillis,
            remainingInGroupToday = remainingInGroupToday,
            currentVolumeFraction = if (payload.crescendoSeconds > 0) 0.1f else 1f,
        )
        _state.value = nextActive
        TriggerResult(
            activeState = nextActive,
            supersededAlarmIds = superseded,
            wasDuplicate = false,
        )
    }

    fun updateRemainingInGroup(
        alarmId: Long,
        remainingInGroupToday: List<AlarmItem>,
    ): RingingState.Ringing? = synchronized(lock) {
        val current = _state.value as? RingingState.Ringing ?: return@synchronized null
        if (current.payload.alarmId != alarmId) return@synchronized current
        val updated = current.copy(
            payload = current.payload.copy(remainingInGroupTodayCount = remainingInGroupToday.size),
            remainingInGroupToday = remainingInGroupToday,
        )
        _state.value = updated
        updated
    }

    fun updateVolumeFraction(fraction: Float) = synchronized(lock) {
        val current = _state.value as? RingingState.Ringing ?: return@synchronized
        _state.value = current.copy(currentVolumeFraction = fraction.coerceIn(0f, 1f))
    }

    /**
     * Resolves the currently active alarm (used for both Dismiss and Snooze).
     * If a different-group alarm is queued, promotes it immediately; otherwise transitions to [RingingState.Idle].
     */
    fun resolveCurrentAlarm(nowEpochMillis: Long): ResolutionResult = synchronized(lock) {
        val current = _state.value as? RingingState.Ringing
            ?: return@synchronized ResolutionResult(
                resolvedPayload = null,
                nextActiveState = RingingState.Idle,
            )

        val nextQueued = queuedPayloads.removeFirstOrNull()
        val nextState = if (nextQueued != null) {
            RingingState.Ringing(
                payload = nextQueued,
                startedAtEpochMillis = nowEpochMillis,
                currentVolumeFraction = if (nextQueued.crescendoSeconds > 0) 0.1f else 1f,
            )
        } else {
            RingingState.Idle
        }
        _state.value = nextState
        ResolutionResult(
            resolvedPayload = current.payload,
            nextActiveState = nextState,
        )
    }

    /**
     * Resolves the currently active alarm AND purges any queued alarms belonging to the same group.
     */
    fun resolveAndSkipGroup(nowEpochMillis: Long): ResolutionResult = synchronized(lock) {
        val current = _state.value as? RingingState.Ringing
            ?: return@synchronized ResolutionResult(
                resolvedPayload = null,
                nextActiveState = RingingState.Idle,
            )

        val groupId = current.payload.groupId
        val purged = mutableListOf<Long>()
        if (groupId > 0L) {
            val iterator = queuedPayloads.iterator()
            while (iterator.hasNext()) {
                val queued = iterator.next()
                if (queued.groupId == groupId) {
                    purged.add(queued.alarmId)
                    iterator.remove()
                }
            }
        }

        val nextQueued = queuedPayloads.removeFirstOrNull()
        val nextState = if (nextQueued != null) {
            RingingState.Ringing(
                payload = nextQueued,
                startedAtEpochMillis = nowEpochMillis,
                currentVolumeFraction = if (nextQueued.crescendoSeconds > 0) 0.1f else 1f,
            )
        } else {
            RingingState.Idle
        }
        _state.value = nextState
        ResolutionResult(
            resolvedPayload = current.payload,
            purgedSameGroupAlarmIds = purged,
            nextActiveState = nextState,
        )
    }

    fun resetToIdle() = synchronized(lock) {
        queuedPayloads.clear()
        _state.value = RingingState.Idle
    }
}
