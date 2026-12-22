package com.sevenstudio.klok.contract

import com.sevenstudio.klok.model.VibrationPattern

/**
 * Plays a short tactile haptic audition for a chosen [VibrationPattern]
 * in Settings, Group Editor, and Alarm Bottom Sheet.
 */
interface VibrationPreviewer {
    fun preview(pattern: VibrationPattern)
    fun cancel()
}
