package com.sevenstudio.klok.ui.ringing.weather

import java.util.stream.IntStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Physically based sky: Rayleigh + Mie scattering with ozone absorption, integrated through a
 * spherical atmosphere. Distances are kilometres. Runs once per scene on the processor and is
 * uploaded as a small HDR texture, so the GPU never pays for it per frame.
 */
internal object Atmosphere {
    private const val GROUND = 6360.0
    private const val TOP = 6460.0
    private const val SUN_E = 20.0
    private val RAYLEIGH = doubleArrayOf(5.802e-3, 13.558e-3, 33.1e-3)
    private val OZONE = doubleArrayOf(0.650e-3, 1.881e-3, 0.085e-3)
    private const val MIE_SCATTER = 3.996e-3
    private const val MIE_EXTINCTION = 4.40e-3
    private const val VIEW_STEPS = 20
    private const val LIGHT_STEPS = 6

    /** Transmittance from altitude [altitudeKm] towards a light at sine-elevation [mu]. */
    fun transmittance(altitudeKm: Double, mu: Double, haze: Double, out: DoubleArray) {
        val r = GROUND + max(altitudeKm, 0.0)
        val ground = r * r * (mu * mu - 1.0) + GROUND * GROUND
        if (mu < 0 && ground > 0) {
            // Soft shadow edge: the sun has a finite size and air refracts it above the horizon.
            out.fill(0.0)
            return
        }
        val length = -r * mu + sqrt(max(r * r * (mu * mu - 1.0) + TOP * TOP, 0.0))
        var rayleigh = 0.0
        var mie = 0.0
        var ozone = 0.0
        var previous = 0.0
        for (i in 1..LIGHT_STEPS) {
            // Quadratic spacing: most of the air is near the start of the path.
            val end = length * (i.toDouble() / LIGHT_STEPS).pow(2.0)
            val t = (previous + end) * 0.5
            val dt = end - previous
            previous = end
            val h = sqrt(r * r + t * t + 2 * r * t * mu) - GROUND
            rayleigh += exp(-h / 8.0) * dt
            mie += exp(-h / 1.2) * dt
            ozone += max(0.0, 1.0 - abs(h - 25.0) / 15.0) * dt
        }
        for (c in 0..2) {
            out[c] = exp(-(RAYLEIGH[c] * rayleigh + MIE_EXTINCTION * haze * mie + OZONE[c] * ozone))
        }
    }

    /**
     * [transmittance] looked up instead of integrated: a picture asks for it a hundred thousand times, with
     * always the same few answers. Heights are spaced finely near the ground, directions near the horizon,
     * where it changes fastest.
     */
    class Table(haze: Double) {
        private val values = FloatArray(HEIGHTS * DIRECTIONS * 3)

        init {
            IntStream.range(0, HEIGHTS).parallel().forEach { i ->
                val out = DoubleArray(3)
                val h = SPACE * (i / (HEIGHTS - 1.0)).pow(2.0)
                val lowest = horizon(h)
                for (j in 0 until DIRECTIONS) {
                    // A hair above the horizon, or the ground would be in the way.
                    val mu = lowest + (1.0 - lowest) * (j / (DIRECTIONS - 1.0)).pow(2.0) + 1e-7
                    transmittance(h, mu, haze, out)
                    for (c in 0..2) values[(i * DIRECTIONS + j) * 3 + c] = out[c].toFloat()
                }
            }
        }

        /** Sine of the angle at which the ground begins. */
        private fun horizon(h: Double): Double {
            val k = GROUND / (GROUND + h)
            return -sqrt(1.0 - k * k)
        }

        fun lookUp(altitudeKm: Double, mu: Double, out: DoubleArray) {
            val h = altitudeKm.coerceIn(0.0, SPACE)
            val lowest = horizon(h)
            if (mu < lowest) {
                out.fill(0.0)
                return
            }
            val x = sqrt(h / SPACE) * (HEIGHTS - 1)
            val y = sqrt(((mu - lowest) / (1.0 - lowest)).coerceIn(0.0, 1.0)) * (DIRECTIONS - 1)
            val i = x.toInt().coerceAtMost(HEIGHTS - 2)
            val j = y.toInt().coerceAtMost(DIRECTIONS - 2)
            val fx = x - i
            val fy = y - j
            val at = (i * DIRECTIONS + j) * 3
            val above = at + DIRECTIONS * 3
            for (c in 0..2) {
                out[c] = (values[at + c] * (1 - fy) + values[at + 3 + c] * fy) * (1 - fx) +
                    (values[above + c] * (1 - fy) + values[above + 3 + c] * fy) * fx
            }
        }

        private companion object {
            const val HEIGHTS = 40
            const val DIRECTIONS = 72
            const val SPACE = TOP - GROUND
        }
    }

    /** There are only a handful of kinds of air, one for each kind of weather. */
    private val tables = java.util.concurrent.ConcurrentHashMap<Double, Table>()

    /**
     * Adds the radiance seen along ([dx],[dy],[dz]) to [out]. ([lx],[ly],[lz]) is where the light
     * is drawn; [sinElevation] is its true height, which decides how much air it shines through.
     */
    private fun addSky(
        dx: Double, dy: Double, dz: Double,
        lx: Double, ly: Double, lz: Double,
        sinElevation: Double,
        haze: Double, table: Table, scale: DoubleArray, out: DoubleArray, trans: DoubleArray,
    ) {
        val r0 = GROUND + 0.2
        val mu = max(dy, 0.002)
        val length = -r0 * mu + sqrt(r0 * r0 * (mu * mu - 1.0) + TOP * TOP)
        val nu = dx * lx + dy * ly + dz * lz
        val phaseR = 3.0 / (16.0 * PI) * (1 + nu * nu)
        val g = 0.78
        val phaseM = 3.0 / (8.0 * PI) * ((1 - g * g) * (1 + nu * nu)) /
            ((2 + g * g) * (1 + g * g - 2 * g * nu).pow(1.5))
        var odR = 0.0
        var odM = 0.0
        var odO = 0.0
        var previous = 0.0
        for (i in 1..VIEW_STEPS) {
            val end = length * (i.toDouble() / VIEW_STEPS).pow(2.0)
            val t = (previous + end) * 0.5
            val dt = end - previous
            previous = end
            val r = sqrt(r0 * r0 + t * t + 2 * r0 * t * mu)
            val h = r - GROUND
            val densR = exp(-h / 8.0)
            val densM = exp(-h / 1.2) * haze
            val densO = max(0.0, 1.0 - abs(h - 25.0) / 15.0)
            odR += densR * dt * 0.5
            odM += densM * dt * 0.5
            odO += densO * dt * 0.5
            val muLight = (r0 * sinElevation + t * nu) / r
            table.lookUp(h, muLight, trans)
            // Multiple scattering: light bounced within the air column fills shadowed regions.
            val twilight = ((muLight + 0.12) / 0.32).coerceIn(0.0, 1.0)
            for (c in 0..2) {
                val viewT = exp(-(RAYLEIGH[c] * odR + MIE_EXTINCTION * odM + OZONE[c] * odO))
                val multi = 0.045 * twilight * twilight
                val single = trans[c] * (RAYLEIGH[c] * densR * phaseR + MIE_SCATTER * densM * phaseM)
                val bounced = multi * (RAYLEIGH[c] * densR + MIE_SCATTER * densM)
                out[c] += SUN_E * scale[c] * viewT * (single + bounced) * dt
            }
            odR += densR * dt * 0.5
            odM += densM * dt * 0.5
            odO += densO * dt * 0.5
        }
    }

    class Result(
        val width: Int,
        val height: Int,
        /** RGBA float rows, bottom row first, laid out in screen space. */
        val pixels: FloatArray,
        /** Radiance of the key light (sun or moon) at cloud height. */
        val lightAtClouds: FloatArray,
        val lightAtGround: FloatArray,
        /** Mean sky radiance over the upper part of the frame. */
        val ambient: FloatArray,
        val horizon: FloatArray,
    )

    fun bake(camera: SkyCamera, scene: WeatherScene): Result {
        val w = 48
        val h = 108
        val pixels = FloatArray(w * h * 4)
        val sun = camera.direction(scene.sunX, scene.visualSunElevationDeg)
        val moon = camera.direction(scene.moonX, scene.moonElevationDeg)
        val sunSine = kotlin.math.sin(scene.sunElevationDeg * PI / 180.0)
        val sunScale = doubleArrayOf(1.0, 1.0, 1.0)
        val moonScale = scene.moonLight.toDouble().let { doubleArrayOf(it * 0.80, it * 0.92, it * 1.12) }
        val haze = scene.airHaze.toDouble()
        val table = tables.getOrPut(haze) { Table(haze) }
        // Every row by itself, on as many cores as there are: a new sky should not keep anyone waiting.
        IntStream.range(0, h).parallel().forEach { y ->
            val rgb = DoubleArray(3)
            val trans = DoubleArray(3)
            for (x in 0 until w) {
                val d = camera.ray((x + 0.5) / w * 2 - 1, (y + 0.5) / h * 2 - 1)
                rgb.fill(0.0)
                addSky(d[0], d[1], d[2], sun[0], sun[1], sun[2], sunSine, haze, table, sunScale, rgb, trans)
                if (scene.moonLight > 0f) {
                    addSky(d[0], d[1], d[2], moon[0], moon[1], moon[2], moon[1], haze, table, moonScale, rgb, trans)
                }
                // Airglow and integrated starlight keep moonless nights from going pure black.
                val glow = 0.0016 + 0.0022 * exp(-max(d[1], 0.0) * 5.0)
                rgb[0] += glow * 0.55
                rgb[1] += glow * 0.78
                rgb[2] += glow * 1.35
                val i = (y * w + x) * 4
                for (c in 0..2) pixels[i + c] = rgb[c].toFloat()
                pixels[i + 3] = 1f
            }
        }
        val trans = DoubleArray(3)
        val ambient = DoubleArray(3)
        val horizon = DoubleArray(3)
        var ambientCount = 0
        var horizonCount = 0
        for (y in 0 until h) {
            for (x in 0 until w) {
                val up = camera.ray((x + 0.5) / w * 2 - 1, (y + 0.5) / h * 2 - 1)[1]
                val i = (y * w + x) * 4
                if (up > 0.25) {
                    for (c in 0..2) ambient[c] += pixels[i + c]
                    ambientCount++
                } else if (up in 0.01..0.12) {
                    for (c in 0..2) horizon[c] += pixels[i + c]
                    horizonCount++
                }
            }
        }
        val lightSine = if (scene.sunIsKeyLight) sunSine else moon[1]
        val lightScale = if (scene.sunIsKeyLight) sunScale else moonScale
        fun lit(altitude: Double): FloatArray {
            transmittance(altitude, lightSine, haze, trans)
            return FloatArray(3) { (trans[it] * SUN_E * lightScale[it]).toFloat() }
        }
        return Result(
            width = w,
            height = h,
            pixels = pixels,
            lightAtClouds = lit(2.0),
            lightAtGround = lit(0.05),
            ambient = FloatArray(3) { (ambient[it] / max(ambientCount, 1)).toFloat() },
            horizon = FloatArray(3) { (horizon[it] / max(horizonCount, 1)).toFloat() },
        )
    }
}

/**
 * Portrait camera with a vertically shifted lens: the horizon sits low in the frame while trees
 * and mountains stay upright, like an architectural photograph.
 */
internal class SkyCamera(width: Int, height: Int) {
    val tanY = 0.94
    val tanX = tanY * width / height

    fun ray(ndcX: Double, ndcY: Double): DoubleArray {
        val x = ndcX * tanX
        val y = (ndcY + HORIZON) * tanY
        val inv = 1.0 / sqrt(x * x + y * y + 1.0)
        return doubleArrayOf(x * inv, y * inv, inv)
    }

    /** Direction of a body at screen x [ndcX] and real elevation [elevationDeg]. */
    fun direction(ndcX: Float, elevationDeg: Float): DoubleArray {
        val e = elevationDeg * PI / 180.0
        val azimuth = kotlin.math.atan(ndcX * tanX)
        return doubleArrayOf(
            kotlin.math.cos(e) * kotlin.math.sin(azimuth),
            kotlin.math.sin(e),
            kotlin.math.cos(e) * kotlin.math.cos(azimuth),
        )
    }

    fun project(d: DoubleArray): FloatArray =
        floatArrayOf((d[0] / d[2] / tanX).toFloat(), (d[1] / d[2] / tanY - HORIZON).toFloat())

    companion object {
        const val HORIZON = 0.42
    }
}
