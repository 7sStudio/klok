package com.sevenstudio.klok.contract

import kotlinx.coroutines.flow.StateFlow

/**
 * Live short-duration sound previewer for the Alarm bottom sheet and Group editor
 * so users can audition ringtones and progressive volume ramps safely at bedtime.
 */
interface AlarmSoundPreviewer {
    val isPreviewing: StateFlow<Boolean>

    fun startPreview(
        soundUri: String?,
        progressiveEnabled: Boolean,
        startPercent: Int,
        maxPercent: Int,
    )

    fun stopPreview()
}
