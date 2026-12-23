package com.sevenstudio.klok.ui

import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.exponentialDecay
import com.sevenstudio.klok.ui.home.WheelRun
import kotlin.math.abs
import kotlin.math.ln
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WheelRunTest {

    @Test
    fun aGentleFlickRunsOutLikeAnIphonePage() {
        assertEquals(-1000 * ln(0.998), WheelRun.GENTLE_RATE.toDouble(), 1e-3)
        val run = WheelRun.of(from = 30f, velocity = 12f, count = 60)
        assertEquals(30f + 12f / WheelRun.GENTLE_RATE, run.goal, 0.5f)
    }

    @Test
    fun noFlickEverPassesTheSameNumberTwice() {
        for (count in listOf(24, 60)) for (velocity in listOf(40f, 100f, 250f, 5_000f)) {
            assertTrue(WheelRun.of(0f, velocity, count).goal <= count / 2f)
            assertTrue(WheelRun.of(0f, -velocity, count).goal >= -count / 2f)
        }
    }

    @Test
    fun aHarderFlickNeverGoesLessFar() {
        val goals = (0..200).map { WheelRun.of(0f, it.toFloat(), 60).goal }
        assertEquals(goals.sorted(), goals)
        assertTrue(goals.last() >= 24f)
    }

    @Test
    fun stopsExactlyOnANumberAndStartsWithTheSpeedOfTheFinger() {
        for (velocity in listOf(-60f, -7.3f, 0f, 0.4f, 12f, 55f)) {
            val run = WheelRun.of(30.2f, velocity, 60)
            assertEquals(run.goal, run.goal.toInt().toFloat(), 0f)
            assertTrue(abs(run.speed - velocity) <= run.rate * 0.5f + 1e-3f)
            val end = exponentialDecay<Float>(run.rate / WheelRun.COMPOSE_BRAKE).calculateTargetValue(30.2f, run.speed)
            assertEquals(run.goal, end, 0.1f)
        }
    }
}
