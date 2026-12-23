package com.sevenstudio.klok.ui.ringing.weather

import java.nio.FloatBuffer
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Falling rain, snow and hail as individually simulated particles, in metres around the viewer.
 *
 * Raindrop diameters follow the Marshall-Palmer distribution for the current rain rate, and each
 * drop falls at the terminal speed measured for its size (Atlas et al. 1973). Drag pulls every
 * particle towards a gusting, turbulent wind: drizzle and snow are carried around by eddies while
 * heavy drops cut almost straight through them.
 */
internal class Precipitation(private val tanX: Float, private val tanY: Float, seed: Int = 3) {

    private val random = Random(seed)
    private val x = FloatArray(MAX)
    private val y = FloatArray(MAX)
    private val z = FloatArray(MAX)
    private val vx = FloatArray(MAX)
    private val vy = FloatArray(MAX)
    private val vz = FloatArray(MAX)
    private val diameter = FloatArray(MAX)
    private val fallSpeed = FloatArray(MAX)
    private val kind = FloatArray(MAX)
    private val phase = FloatArray(MAX)
    private var clock = 0f
    private var windMs = 0f
    var count = 0
        private set

    /** Current mean wind, shared with the far rain curtains so they lean the same way. */
    var windX = 0f
        private set

    fun reset(scene: WeatherScene) {
        val rain = if (scene.rain > 0f) (300 + 9500 * scene.rain.pow(1.7f)).toInt() else 0
        val snow = if (scene.snow > 0f) (1500 + 6000 * scene.snow).toInt() else 0
        val hail = if (scene.hail > 0f) (420 * scene.hail).toInt() else 0
        count = min(rain + snow + hail, MAX)
        // Wind close to the ground is weaker than the 10 m value in forecasts.
        windMs = scene.windMs * 0.42f
        val rainRate = 0.3f + 48f * scene.rain * scene.rain * scene.rain
        val slope = 4.1f * rainRate.pow(-0.21f)
        for (i in 0 until count) {
            phase[i] = random.nextFloat() * 6.2832f
            when {
                i < rain -> {
                    val mm = (0.35f - ln(1f - 0.995f * random.nextFloat()) / slope).coerceAtMost(5f)
                    kind[i] = RAIN
                    diameter[i] = mm * 0.001f
                    fallSpeed[i] = max(9.65f - 10.3f * exp(-0.6f * mm), 1.1f)
                }
                i < rain + snow -> {
                    val u = random.nextFloat()
                    val mm = 2.2f + 13f * u * u * u
                    kind[i] = SNOW
                    diameter[i] = mm * 0.001f
                    fallSpeed[i] = 0.62f + 0.075f * mm + 0.25f * random.nextFloat()
                }
                else -> {
                    val mm = 5f + 5f * random.nextFloat()
                    kind[i] = HAIL
                    diameter[i] = mm * 0.001f
                    fallSpeed[i] = 3.6f * sqrt(mm)
                }
            }
            place(i, anywhere = true)
            vy[i] = -fallSpeed[i]
        }
    }

    private fun halfWidth(depth: Float) = tanX * depth * 1.25f + 0.5f
    private fun bottom(depth: Float) = -0.60f * tanY * depth - 0.2f
    private fun height(depth: Float) = 2.10f * tanY * depth + 0.6f

    private fun place(i: Int, anywhere: Boolean) {
        val far = if (kind[i] == SNOW) 15f else 20f
        z[i] = NEAR + (far - NEAR) * random.nextFloat().pow(if (kind[i] == SNOW) 1.5f else 1.25f)
        x[i] = (random.nextFloat() * 2f - 1f) * halfWidth(z[i])
        y[i] = bottom(z[i]) + height(z[i]) * if (anywhere) random.nextFloat() else 1f - 0.04f * random.nextFloat()
    }

    fun step(dt: Float) {
        clock += dt
        val t = clock
        // Gusts: slow swells with sharper bursts on top, and a direction that wanders in depth.
        val swell = 0.72f + 0.38f * sin(t * 0.37f) + 0.24f * sin(t * 0.91f + 1.3f)
        val burst = max(0f, sin(t * 0.53f + 0.4f) * sin(t * 1.31f)).pow(2) * 1.1f
        val gust = swell + burst
        windX = windMs * gust
        val windZ = windMs * (0.42f * sin(t * 0.23f + 2f) + 0.22f * sin(t * 0.71f))
        val eddy = 0.25f + 0.34f * windMs * (0.6f + 0.6f * gust)

        for (i in 0 until count) {
            val px = x[i]
            val py = y[i]
            val pz = z[i]
            // Two scales of rolling eddies, drifting with the mean wind.
            val ax = px - t * windMs * 0.8f
            val s1 = sin(0.85f * py + 0.55f * pz + 0.9f * t)
            val s2 = sin(0.95f * ax - 0.60f * pz + 1.1f * t)
            val s3 = sin(2.3f * ax + 1.7f * py - 1.9f * t + pz)
            val s4 = sin(2.7f * py - 1.3f * ax + 2.3f * t + 2f * pz)
            // Drops are heavy: they all fall along one slant, only flakes follow every eddy.
            val stir = if (kind[i] == SNOW) eddy else eddy * 0.22f
            var wx = windX + stir * (0.75f * s1 + 0.42f * s4)
            var wy = stir * (0.50f * s2 + 0.30f * s3)
            var wz = windZ + stir * (0.55f * s2 - 0.38f * s4)
            if (kind[i] == SNOW) {
                // Flat flakes slip sideways as they fall.
                val flutter = 0.22f + 0.05f * diameter[i] * 1000f
                wx += flutter * sin(t * (2.1f + phase[i] * 0.35f) + phase[i])
                wz += flutter * sin(t * (1.7f + phase[i] * 0.30f) + phase[i] * 2f)
                wy += 0.16f * sin(t * (3.1f + phase[i] * 0.2f))
            }
            // Drag relaxation time for a body falling at terminal speed v is v / g.
            val response = min(1f, dt * 9.81f / fallSpeed[i])
            vx[i] += (wx - vx[i]) * response
            vy[i] += (wy - fallSpeed[i] - vy[i]) * response
            vz[i] += (wz - vz[i]) * response
            x[i] = px + vx[i] * dt
            y[i] = py + vy[i] * dt
            z[i] = pz + vz[i] * dt

            if (z[i] < NEAR || z[i] > 22f) {
                place(i, anywhere = true)
            } else {
                val edge = halfWidth(z[i])
                if (x[i] > edge) x[i] -= 2f * edge else if (x[i] < -edge) x[i] += 2f * edge
                if (y[i] < bottom(z[i])) place(i, anywhere = false)
            }
        }
    }

    fun write(out: FloatBuffer): Int {
        out.clear()
        for (i in 0 until count) {
            out.put(x[i]).put(y[i]).put(z[i]).put(diameter[i])
            out.put(vx[i]).put(vy[i]).put(vz[i]).put(kind[i] + phase[i] * 0.1f)
        }
        out.flip()
        return count
    }

    companion object {
        const val MAX = 10_500
        private const val NEAR = 0.55f
        private const val RAIN = 0f
        private const val SNOW = 1f
        private const val HAIL = 2f
    }
}
