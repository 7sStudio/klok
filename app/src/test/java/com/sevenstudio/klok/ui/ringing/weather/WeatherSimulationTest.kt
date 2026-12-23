package com.sevenstudio.klok.ui.ringing.weather

import com.sevenstudio.klok.model.WeatherCondition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.FloatBuffer
import kotlin.math.abs

class WeatherSimulationTest {

    private fun scene(condition: WeatherCondition, intensity: Float, windMs: Float = 6f) =
        WeatherScene.forCondition(condition, sunElevationDeg = 30f, intensity = intensity, windMs = windMs)

    private fun simulate(condition: WeatherCondition, intensity: Float, windMs: Float = 6f): List<FloatArray> {
        val particles = Precipitation(tanX = 0.42f, tanY = 0.94f)
        particles.reset(scene(condition, intensity, windMs))
        repeat(240) { particles.step(1f / 60f) }
        val buffer = FloatBuffer.allocate(Precipitation.MAX * 8)
        val count = particles.write(buffer)
        return List(count) { i -> FloatArray(8) { buffer.get(i * 8 + it) } }
    }

    @Test
    fun rainfall_getsDenserAndCoarserWithIntensity() {
        val light = simulate(WeatherCondition.RAIN, 0.1f)
        val heavy = simulate(WeatherCondition.RAIN, 1f)
        assertTrue(heavy.size > light.size * 3)
        assertTrue(heavy.map { it[3] }.average() > light.map { it[3] }.average())
        assertTrue(simulate(WeatherCondition.DRIZZLE, 0.5f).size < light.size)
    }

    @Test
    fun drops_fallAtSizeDependentSpeedAndDoNotShareOneDirection() {
        val drops = simulate(WeatherCondition.RAIN, 1f, windMs = 9f)
        assertTrue(drops.all { drop -> drop.all { it.isFinite() } })
        val bySize = drops.sortedBy { it[3] }
        val small = bySize.take(drops.size / 5)
        val large = bySize.takeLast(drops.size / 5)
        assertTrue(large.map { -it[5] }.average() > small.map { -it[5] }.average() + 1.5)
        // Wind deflects small drops far more than big ones.
        assertTrue(small.map { abs(it[4] / it[5]) }.average() > large.map { abs(it[4] / it[5]) }.average() * 1.2)
        val slants = drops.map { it[4] / it[5] }
        val mean = slants.average()
        val deviation = kotlin.math.sqrt(slants.sumOf { (it - mean) * (it - mean) } / slants.size)
        assertTrue("slant deviation was $deviation", deviation > 0.08)
    }

    @Test
    fun snow_driftsSlowly() {
        val flakes = simulate(WeatherCondition.SNOW, 0.6f, windMs = 2f)
        val speed = flakes.map { -it[5] }.average()
        assertTrue("mean fall speed was $speed", speed in 0.4..2.2)
    }

    @Test
    fun glass_staysBoundedAndEmptiesDrops() {
        val glass = GlassRain(aspect = 2.24f)
        glass.reset(1f)
        val buffer = FloatBuffer.allocate(GlassRain.MAX_DROPS * GlassRain.FLOATS)
        repeat(1_200) { glass.step(1f / 60f, 1f) }
        val count = glass.writeDrops(buffer)
        assertTrue(count in 20..GlassRain.MAX_DROPS)
        for (i in 0 until count) assertTrue(buffer.get(i * GlassRain.FLOATS + 2) < 0.03f)
    }

    @Test
    fun lightning_neverFlashesMoreThanThreeTimesPerSecond() {
        val lightning = Lightning()
        val onsets = ArrayList<Float>()
        var previous = 0f
        val dt = 1f / 60f
        for (frame in 0 until 60 * 300) {
            lightning.update(dt, thunder = 1f)
            if (lightning.flash > previous + 0.05f) onsets.add(frame * dt)
            previous = lightning.flash
        }
        assertTrue("expected strikes", onsets.size > 40)
        for (i in onsets.indices) {
            val withinSecond = onsets.count { it >= onsets[i] && it < onsets[i] + 1f }
            assertTrue("$withinSecond flashes within a second", withinSecond <= 3)
        }
    }

    @Test
    fun sky_isBlueAtNoonWarmAtSunriseAndDarkAtNight() {
        fun bake(sun: Float) = SkyCamera(1080, 2424).let { camera ->
            Atmosphere.bake(camera, WeatherScene.forCondition(WeatherCondition.CLEAR, sunElevationDeg = sun, moonElevationDeg = -10f))
        }
        val noon = bake(45f)
        assertTrue(noon.ambient[2] > noon.ambient[0] * 1.5f)
        val sunrise = bake(1.5f)
        assertTrue(sunrise.lightAtGround[0] > sunrise.lightAtGround[2] * 2f)
        val night = bake(-30f)
        assertTrue(night.ambient[1] < noon.ambient[1] / 50f)
        assertEquals(0f, night.lightAtGround[0], 1e-3f)
    }
}
