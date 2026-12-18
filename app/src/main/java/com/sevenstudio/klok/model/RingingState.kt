package com.sevenstudio.klok.model

/**
 * Live state exposed by [com.sevenstudio.klok.contract.AlarmRingingController] and observed
 * by both [com.sevenstudio.klok.AlarmRingingActivity] and the home banner.
 */
sealed interface RingingState {
    data object Idle : RingingState

    data class Ringing(
        val payload: AlarmTriggerPayload,
        val startedAtEpochMillis: Long,
        /** Remaining enabled alarms in the same group still scheduled later today. */
        val remainingInGroupToday: List<AlarmItem> = emptyList(),
        /** Current crescendo ramp fraction in 0f..1f. */
        val currentVolumeFraction: Float = 1f,
    ) : RingingState {
        val remainingCount: Int
            get() = maxOf(remainingInGroupToday.size, payload.remainingInGroupTodayCount)
    }
}
