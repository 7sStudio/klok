package com.sevenstudio.klok.ui.ringing.weather

import java.nio.FloatBuffer
import kotlin.math.exp
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Schedules lightning and grows a branching channel for each ground strike.
 *
 * Every strike has one main return stroke and at most two weaker re-strikes inside a second, so the
 * scene never exceeds the three-flashes-per-second photosensitivity threshold.
 */
internal class Lightning(seed: Int = 11) {
    private val random = Random(seed)
    private var clock = 0f
    private var strikeAt = 1.6f
    private var pulses = floatArrayOf(0f)
    private var pulsePower = floatArrayOf(1f)

    /** Cloud-space position lit from inside, in kilometres. */
    val origin = floatArrayOf(0f, 1.6f, 3f)

    /** Light emitted into the clouds, 0..1. */
    var flash = 0f
        private set

    /** Brightness of the visible channel, 0..1. */
    var channel = 0f
        private set

    /** How far down the stepped leader has reached, 0..1. */
    var reveal = 0f
        private set
    var hasBolt = false
        private set

    /** x0, y0, x1, y1 (ndc), width, brightness, progress along the channel. */
    private val segments = ArrayList<FloatArray>()

    init {
        prepare()
    }

    fun update(dt: Float, thunder: Float) {
        clock += dt
        val t = clock - strikeAt
        flash = 0f
        channel = 0f
        reveal = ((t + LEADER_SECONDS) / LEADER_SECONDS).coerceIn(0f, 1f)
        if (t > -LEADER_SECONDS && t < 0f) channel = 0.10f
        for (i in pulses.indices) {
            val p = t - pulses[i]
            if (p >= 0f) {
                flash = maxOf(flash, pulsePower[i] * exp(-p * 7.5f))
                channel = maxOf(channel, pulsePower[i] * exp(-p * 11f))
            }
        }
        if (t > 1.6f) {
            strikeAt = clock + (2.2f + 6.5f * random.nextFloat()) / thunder.coerceAtLeast(0.2f)
            prepare()
        }
    }

    /** Called when a scene starts: the first strike comes soon, so a storm reads as one at once. */
    fun restart() {
        clock = 0f
        strikeAt = 1.6f
        prepare()
    }

    /** Jumps to the peak of a strike; used for the still frame shown with animations disabled. */
    fun freezeAfterStrike() {
        clock = strikeAt + 0.05f
        update(0f, 1f)
    }

    private fun prepare() {
        hasBolt = random.nextFloat() < 0.72f
        val x = (random.nextFloat() - 0.5f) * 1.5f
        val distance = 2.2f + 2.6f * random.nextFloat()
        pulses = if (random.nextFloat() < 0.6f) floatArrayOf(0f, 0.16f, 0.42f) else floatArrayOf(0f, 0.24f)
        pulsePower = FloatArray(pulses.size) { if (it == 0) 1f else 0.35f + 0.3f * random.nextFloat() }
        segments.clear()
        if (!hasBolt) aim(x, 0.15f + 0.7f * random.nextFloat(), distance)
        if (hasBolt) {
            val top = 0.62f + 0.3f * random.nextFloat()
            aim(x, top - 0.10f, distance)
            grow(x, top, x + (random.nextFloat() - 0.5f) * 0.5f, -0.40f, 1f, 0f, 1f, 0)
        }
    }

    /** Puts the light source inside the cloud, on the line of sight through the given screen point. */
    private fun aim(ndcX: Float, ndcY: Float, distance: Float) {
        val up = (ndcY + SkyCamera.HORIZON.toFloat()) * 0.94f
        val z = distance / sqrt(1f + up * up)
        origin[0] = ndcX * 0.42f * z
        origin[1] = up * z + 0.15f
        origin[2] = z
    }

    private fun grow(
        x0: Float, y0: Float, x1: Float, y1: Float,
        width: Float, from: Float, to: Float, depth: Int,
    ) {
        val levels = if (depth == 0) 7 else 5
        var points = listOf(floatArrayOf(x0, y0), floatArrayOf(x1, y1))
        var spread = 0.17f
        repeat(levels) {
            val next = ArrayList<FloatArray>(points.size * 2)
            for (i in 0 until points.size - 1) {
                val a = points[i]
                val b = points[i + 1]
                val dx = (b[0] - a[0]) * ASPECT
                val dy = b[1] - a[1]
                val length = sqrt(dx * dx + dy * dy)
                val offset = (random.nextFloat() - 0.5f) * 2f * spread * length
                next.add(a)
                next.add(
                    floatArrayOf(
                        (a[0] + b[0]) / 2f + (-dy / length) * offset / ASPECT,
                        (a[1] + b[1]) / 2f + (dx / length) * offset,
                    ),
                )
            }
            next.add(points.last())
            points = next
            spread *= 0.93f
        }
        val n = points.size - 1
        for (i in 0 until n) {
            val a = points[i]
            val b = points[i + 1]
            val f = i.toFloat() / n
            val progress = from + (to - from) * f
            // The channel fades in as it leaves the cloud base.
            val emerge = if (depth == 0) (f * 7f).coerceAtMost(1f) else 1f
            val taper = (if (depth == 0) 1f - 0.25f * f else 1f - 0.85f * f) * emerge
            segments.add(floatArrayOf(a[0], a[1], b[0], b[1], width * taper, width * taper, progress))
            if (depth < 3 && f in 0.12f..0.85f && random.nextFloat() < (if (depth == 0) 0.060f else 0.055f)) {
                val length = (0.10f + 0.32f * random.nextFloat()) * (if (depth == 0) 1f else 0.5f)
                val side = if (random.nextBoolean()) 1f else -1f
                val slant = side * (0.35f + 0.8f * random.nextFloat())
                grow(
                    a[0], a[1], a[0] + slant * length / ASPECT, a[1] - length,
                    width * (0.30f + 0.25f * random.nextFloat()), progress, progress + length * 0.8f, depth + 1,
                )
            }
        }
    }

    fun write(out: FloatBuffer): Int {
        out.clear()
        val n = minOf(segments.size, MAX_SEGMENTS)
        for (i in 0 until n) out.put(segments[i])
        out.flip()
        return n
    }

    companion object {
        const val FLOATS = 7
        const val MAX_SEGMENTS = 1600
        private const val LEADER_SECONDS = 0.07f
        private const val ASPECT = 0.45f
    }
}
