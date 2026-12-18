package com.sevenstudio.klok.contract

import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.RingingState
import kotlinx.coroutines.flow.StateFlow

/**
 * Coordinates active alarm ringing lifecycle between [com.sevenstudio.klok.engine.AlarmRingingService],
 * [com.sevenstudio.klok.AlarmRingingActivity], and the home UI.
 */
interface AlarmRingingController {
    val ringingState: StateFlow<RingingState>

    /** Starts (or atomically supersedes) an active ringing session for [payload]. */
    fun startRinging(payload: AlarmTriggerPayload)

    /** Dismisses only the currently ringing alarm; remaining group alarms stay scheduled. */
    fun dismissCurrentAlarm()

    /** Snoozes the currently ringing alarm for [customMinutes] or its effective snooze duration. */
    fun snoozeCurrentAlarm(customMinutes: Int? = null)

    /**
     * "Skip rest":
     * Dismisses the ringing alarm AND skips all remaining alarms in its group for today only.
     */
    fun awakeSkipRemainingInGroup()

    /**
     * Triggers an immediate ringing preview (for Reliability/Settings testing and emulator QA).
     */
    fun triggerTestAlarm(groupId: Long? = null)
}
