package com.sevenstudio.klok.ui.ringing.weather

import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Water on a window pane. Drops land, grow as rain feeds them, stick through surface tension,
 * then break free, run down in stop-and-go steps, swallow drops in their path and leave beads.
 *
 * Units: the pane is 1.0 wide and [aspect] tall, y pointing down.
 */
internal class GlassRain(private val aspect: Float, seed: Int = 7) {

    private class Drop(var x: Float, var y: Float, var r: Float, val seed: Float) {
        var speed = 0f
        var target = 0f
        var hold = 0f
        var drift = 0f
        var sinceTrail = 0f
        var nextTrail = 0f
        var age = 0f
        var dead = false
    }

    private val random = Random(seed)
    private val drops = ArrayList<Drop>(MAX_DROPS)
    private var spawnDebt = 0f
    private var beadDebt = 0f

    /** Tiny static beads to stamp into the persistent layer this frame: x, y, r, seed, stretch. */
    val newBeads = ArrayList<FloatArray>()

    fun reset(intensity: Float) {
        drops.clear()
        newBeads.clear()
        repeat((INITIAL_BEADS * (0.15f + 0.85f * intensity)).toInt()) { addBead() }
        // Let the pane get properly wet before it is first seen.
        repeat(360) { step(1f / 30f, intensity) }
    }

    private fun addBead() {
        val r = 0.0011f + 0.0030f * random.nextFloat() * random.nextFloat()
        newBeads.add(floatArrayOf(random.nextFloat(), random.nextFloat() * aspect, r, random.nextFloat(), 1f))
    }

    fun step(dt: Float, intensity: Float) {
        spawnDebt += dt * (0.5f + 17f * intensity * intensity)
        while (spawnDebt >= 1f) {
            spawnDebt -= 1f
            if (drops.size < MAX_DROPS) {
                val u = random.nextFloat()
                val r = 0.0034f + 0.0130f * u * u * u * (0.35f + 0.75f * intensity)
                drops.add(Drop(random.nextFloat(), random.nextFloat() * aspect * 1.02f - 0.02f, r, random.nextFloat()))
            }
        }
        beadDebt += dt * (8f + 120f * intensity * intensity)
        while (beadDebt >= 1f) {
            beadDebt -= 1f
            addBead()
        }

        for (i in drops.indices) {
            val d = drops[i]
            if (d.dead) continue
            d.age += dt
            // Rain keeps feeding random drops until gravity beats surface tension.
            if (random.nextFloat() < dt * (0.05f + 0.65f * intensity * intensity)) d.r = min(d.r + 0.0011f, MAX_RADIUS)
            if (d.r > SLIDE_RADIUS) {
                d.hold -= dt
                if (d.hold <= 0f) {
                    val heavy = (d.r - SLIDE_RADIUS) / (MAX_RADIUS - SLIDE_RADIUS)
                    val sticks = random.nextFloat() < 0.38f
                    d.target = if (sticks) 0.004f else (0.10f + 0.75f * heavy) * (0.5f + random.nextFloat())
                    d.drift = (random.nextFloat() - 0.5f) * 0.16f
                    d.hold = if (sticks) 0.2f + 0.9f * random.nextFloat() else 0.15f + 0.5f * random.nextFloat()
                }
            } else {
                d.target = 0f
            }
            d.speed += (d.target - d.speed) * min(1f, dt * if (d.target > d.speed) 5f else 9f)
            if (d.speed < 0.0008f) continue

            val dy = d.speed * dt
            d.y += dy
            d.x += dy * d.drift
            d.sinceTrail += dy
            if (d.sinceTrail > d.nextTrail && d.speed > 0.03f) {
                d.sinceTrail = 0f
                d.nextTrail = d.r * (1.6f + 3.5f * random.nextFloat())
                val left = d.r * (0.16f + 0.22f * random.nextFloat())
                newBeads.add(
                    floatArrayOf(
                        d.x + (random.nextFloat() - 0.5f) * d.r * 0.5f,
                        d.y - d.r * 1.5f, left, random.nextFloat(), 1.15f,
                    ),
                )
                d.r = sqrt(max(d.r * d.r - left * left * 0.55f, 0f))
            }
            for (other in drops) {
                if (other === d || other.dead) continue
                val ox = other.x - d.x
                if (abs(ox) > 0.05f) continue
                val oy = other.y - d.y
                val reach = (d.r + other.r) * 0.80f
                if (ox * ox + oy * oy < reach * reach) {
                    d.r = min(sqrt(d.r * d.r + other.r * other.r * 0.8f), MAX_RADIUS)
                    d.x += ox * 0.35f * (other.r / d.r)
                    d.target = max(d.target, 0.28f)
                    d.hold = max(d.hold, 0.2f)
                    other.dead = true
                }
            }
            if (d.y - d.r * 3f > aspect) d.dead = true
        }
        drops.removeAll { it.dead }
    }

    /** Writes x, y, r, seed, stretch per drop and returns the number of drops. */
    fun writeDrops(out: FloatBuffer): Int {
        out.clear()
        var n = 0
        for (d in drops) {
            val grow = min(1f, d.age * 9f)
            out.put(d.x).put(d.y).put(d.r * (0.6f + 0.4f * grow)).put(d.seed)
            out.put(1f + min(d.speed * 1.5f, 0.75f))
            n++
        }
        out.flip()
        return n
    }

    /** Writes the footprint of running drops, which wipes beads off the glass. */
    fun writeWipes(out: FloatBuffer): Int {
        out.clear()
        var n = 0
        for (d in drops) {
            if (d.speed < 0.02f && d.age > 0.2f) continue
            out.put(d.x).put(d.y - d.r * 0.3f).put(d.r * 1.15f).put(d.seed).put(1.2f)
            n++
        }
        out.flip()
        return n
    }

    fun writeBeads(out: FloatBuffer): Int {
        out.clear()
        val n = min(newBeads.size, MAX_BEADS_PER_FRAME)
        for (i in 0 until n) out.put(newBeads[i])
        newBeads.clear()
        out.flip()
        return n
    }

    companion object {
        const val MAX_DROPS = 260
        const val MAX_BEADS_PER_FRAME = 6000
        const val FLOATS = 5
        private const val INITIAL_BEADS = 1500
        private const val SLIDE_RADIUS = 0.0135f
        private const val MAX_RADIUS = 0.027f
    }
}
