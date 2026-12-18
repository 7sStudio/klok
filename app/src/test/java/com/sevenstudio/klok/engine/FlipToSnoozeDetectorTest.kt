package com.sevenstudio.klok.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlipToSnoozeDetectorTest {

    @Test
    fun phoneAlreadyFaceDownOvernight_neverTriggersAutoSnooze() {
        val sm = FlipToSnoozeStateMachine()
        // Phone starts face-down (z = -9.8 m/s^2) and remains face-down for seconds
        assertFalse(sm.onGravityZ(-9.8f, nowMs = 0L))
        assertFalse(sm.onGravityZ(-9.7f, nowMs = 500L))
        assertFalse(sm.onGravityZ(-9.8f, nowMs = 2000L))
    }

    @Test
    fun faceUpToSustainedFaceDown_triggersExactlyOnce() {
        val sm = FlipToSnoozeStateMachine()
        // Phone starts face-up -> arms detector
        assertFalse(sm.onGravityZ(9.5f, nowMs = 0L))
        // User flips face-down
        assertFalse(sm.onGravityZ(-8.5f, nowMs = 100L))
        assertFalse(sm.onGravityZ(-9.2f, nowMs = 350L)) // only 250ms so far
        // Sustained >= 400ms -> triggers!
        assertTrue(sm.onGravityZ(-9.4f, nowMs = 500L))
        // Subsequent readings do not re-trigger
        assertFalse(sm.onGravityZ(-9.6f, nowMs = 1000L))
    }

    @Test
    fun briefFaceDownDipUnder400ms_resetsWithoutTriggering() {
        val sm = FlipToSnoozeStateMachine()
        assertFalse(sm.onGravityZ(9.0f, nowMs = 0L))
        assertFalse(sm.onGravityZ(-8.8f, nowMs = 100L))
        assertFalse(sm.onGravityZ(-8.9f, nowMs = 300L))
        // Lifted back up before 400ms
        assertFalse(sm.onGravityZ(2.0f, nowMs = 350L))
        // Flipped again -> timer restarts from 600ms, so 800ms is only 200ms
        assertFalse(sm.onGravityZ(-9.1f, nowMs = 600L))
        assertFalse(sm.onGravityZ(-9.1f, nowMs = 800L))
        assertTrue(sm.onGravityZ(-9.1f, nowMs = 1050L))
    }
}
