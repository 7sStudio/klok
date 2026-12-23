package com.sevenstudio.klok.contract

import android.content.Intent
import com.sevenstudio.klok.model.ReliabilityStatus
import kotlinx.coroutines.flow.Flow

/**
 * Inspects Android 12–17 alarm reliability prerequisites (Exact Alarm, Notifications,
 * Full-Screen Intent, Battery Optimization, Alarm Stream Volume, DND) and supplies
 * one-tap system settings intents.
 */
interface ReliabilityChecker {
    fun observeStatus(): Flow<ReliabilityStatus>
    fun getCurrentStatus(): ReliabilityStatus
    fun refresh()

    fun exactAlarmSettingsIntent(): Intent
    fun fullScreenIntentSettingsIntent(): Intent
    fun notificationSettingsIntent(): Intent
    fun batteryOptimizationSettingsIntent(): Intent
    fun soundSettingsIntent(): Intent
    fun totalSilenceSettingsIntent(): Intent
    fun appInfoIntent(): Intent

    /** Stops offering the Total silence permission on the home screen. */
    fun dismissTotalSilenceOffer()
}
