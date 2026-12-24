package com.sevenstudio.klok.ui.ringing.weather

import java.util.concurrent.CompletableFuture
import kotlin.math.max
import kotlin.math.pow

/**
 * A [WeatherScene] worked out as far as the processor has a part in it: the light, and the drops and
 * flakes in the air and on the pane. That takes a few frames' time, so make it on a thread nobody waits for.
 */
internal class Weather(
    val scene: WeatherScene,
    camera: SkyCamera,
    paneAspect: Float,
    /** Colour of the lake where it is deep, as shown on screen. */
    val floor: FloatArray,
    /** Whether letters stand in it. */
    private val hasLetters: Boolean = false,
    /** What falls goes on falling if the new weather has the same. */
    like: Weather? = null,
) {
    // Three things that have nothing to do with each other, side by side.
    private val sky = CompletableFuture.supplyAsync { Atmosphere.bake(camera, scene) }
    private val pane = CompletableFuture.supplyAsync {
        if (scene.rain <= 0f) null else like?.glass?.takeIf { !differs(like.scene.rain, scene.rain, 0.03f) }
            ?: GlassRain(paneAspect).apply { reset(scene.rain) }
    }
    private val drops = CompletableFuture.supplyAsync {
        val falls = scene.rain > 0f || scene.snow > 0f || scene.hail > 0f
        if (!falls) null else like?.falling?.takeIf { like.scene.fallsLike(scene) }
            ?: Precipitation(camera.tanX.toFloat(), camera.tanY.toFloat()).apply {
                reset(scene)
                // They start out everywhere at their own speed; the wind only has to get hold of them.
                repeat(12) { step(1f / 30f) }
            }
    }

    val sunDir = camera.direction(scene.sunX, scene.visualSunElevationDeg)
    val moonDir = camera.direction(scene.moonX, scene.moonElevationDeg)
    val lightDir = if (scene.sunIsKeyLight) sunDir else moonDir
    val lightUv = camera.project(lightDir).also {
        it[0] = it[0] * 0.5f + 0.5f
        it[1] = it[1] * 0.5f + 0.5f
    }
    val air = sky.join()

    val overcast = max(smooth(0.50f, 0.75f, scene.coverage), smooth(0f, 0.6f, scene.fog))
    val night = 1f - smooth(-12f, -2f, scene.sunElevationDeg)
    val twilight = smooth(-16f, -6f, scene.sunElevationDeg) * (1f - smooth(0f, 8f, scene.sunElevationDeg)) * (1f - overcast)

    /** Thin valley mist on calm, clear mornings while the sun is low. */
    val morningMist = (1f - overcast) * (1f - smooth(9f, 24f, scene.sunElevationDeg)) * smooth(-10f, 0f, scene.sunElevationDeg) *
        (1f - smooth(3f, 8f, scene.windMs))

    /** How damp the air among the mountains is, 0..1. In thick fog nothing of it could be seen. */
    val lowClouds = (smooth(0.12f, 0.75f, scene.coverage) * 0.85f + 0.35f * morningMist).coerceAtMost(1f) * (1f - smooth(0.3f, 0.8f, scene.fog))

    /** Blue hour: the sun is down, the sky above still bright. */
    val dusk = smooth(-14f, -7f, scene.sunElevationDeg) * (1f - smooth(-3f, 1f, scene.sunElevationDeg)) * (1f - overcast)

    /** 1 while the sun touches the horizon, 0 once it is well up or gone. */
    val lowSun = if (scene.sunIsKeyLight) 1f - smooth(3f, 14f, scene.sunElevationDeg) else 0f

    val cloudLight: FloatArray
    val groundLight: FloatArray
    val ambient: FloatArray

    /** Air so thick that nothing can be seen through it, without the glow of a low sun. */
    val murk: FloatArray

    val falling: Precipitation?
    val glass: GlassRain?

    init {
        // Under a closed deck, sunlight and skylight mix into a neutral grey.
        val luminance = luminance(air.ambient)
        val neutral = 0.94f * overcast
        val lightLuminance = luminance(air.lightAtClouds)
        // Light that has skimmed the whole atmosphere arrives mixed with skylight: ember, not pure red.
        val ember = if (scene.sunIsKeyLight) 0.62f * (1f - smooth(-0.5f, 4f, scene.sunElevationDeg)) else 0f
        cloudLight = FloatArray(3) { lerp(lerp(air.lightAtClouds[it], lightLuminance * NEUTRAL_GREY[it], neutral), lightLuminance * EMBER[it], ember) }
        val groundLuminance = luminance(air.lightAtGround)
        groundLight = FloatArray(3) { lerp(air.lightAtGround[it], groundLuminance * EMBER[it], ember) }
        // Fog is white; only clear air is blue.
        val grey = FloatArray(3) { lerp(NEUTRAL_GREY[it], FOG_GREY[it], scene.fog.coerceIn(0f, 1f)) }
        // Shade is lit by the blue sky, never by the sun: most visible while the sun is low.
        val cool = max(0.80f * dusk, 0.60f * lowSun)
        ambient = FloatArray(3) { lerp(lerp(air.ambient[it], luminance * BLUE_HOUR[it], cool), luminance * grey[it], neutral) }
        murk = FloatArray(3) { lerp(air.horizon[it], ambient[it] * lerp(0.80f, 1.36f, scene.fog), overcast) }
        clearSunriseSky(camera)

        falling = drops.join()
        glass = pane.join()
    }

    /** Average brightness of the picture without letters, as measured; 0 until it is known. */
    @Volatile
    var brightness = 0f

    /** One lit wisp beside the moon is not a reason to darken the whole night. */
    fun adaptTo(measured: Float) = lerp(measured, minOf(measured, NIGHT_LUMINANCE), 0.8f * night * (1f - overcast))

    /** How far the eye opens. */
    val exposure: Float
        get() {
            val e = scene.sunElevationDeg
            val key = when {
                e >= 6f -> 0.36f
                e >= -4f -> lerp(0.21f, 0.36f, ((e + 4f) / 8f).coerceAtMost(1f))
                else -> lerp(0.115f, 0.19f, ((e + 12f) / 8f).coerceIn(0f, 1f))
            }
            val mood = 1f - 0.62f * scene.thunder - 0.16f * scene.rain * (1f - scene.thunder) +
                (0.22f * scene.snow + 0.34f * overcast * (1f - scene.thunder)) * (1f - night) +
                0.45f * night * smooth(0.5f, 1f, scene.snowCover) + 0.80f * scene.fog + 0.22f * dusk +
                0.20f * lowSun * (1f - dusk) * (1f - overcast)
            // Light letters make the eye narrow a little, dark ones let it open.
            val dazzle = if (hasLetters) lerp(0.80f, 1.03f, smooth(4f, 7f, e)) else 1f
            // Partial adaptation: brighter scenes still look brighter.
            return dazzle * key * mood / max(brightness, 0.0006f).pow(0.92f) * if (e < -4f) 0.86f + 0.20f * overcast else 1f
        }

    /** Lightning is far brighter than a night sky but only a few times brighter than daylight. */
    val flashGain: Float get() = max(brightness, 0.0015f) * (5f + 9f * night)

    /** Around sunrise and sunset the sky far from the sun stays blue; single scattering alone turns it grey-mauve. */
    private fun clearSunriseSky(camera: SkyCamera) {
        val strength = 0.80f * lowSun * smooth(-9f, -3f, scene.sunElevationDeg)
        if (strength <= 0f) return
        val p = air.pixels
        for (y in 0 until air.height) for (x in 0 until air.width) {
            val d = camera.ray((x + 0.5) / air.width * 2 - 1, (y + 0.5) / air.height * 2 - 1)
            val towards = (d[0] * lightDir[0] + d[1] * lightDir[1] + d[2] * lightDir[2]).toFloat()
            val k = strength * smooth(0.10f, 0.62f, d[1].toFloat()) * (1f - smooth(0.45f, 1f, towards))
            val i = (y * air.width + x) * 4
            val l = (p[i] * 0.2126f + p[i + 1] * 0.7152f + p[i + 2] * 0.0722f) * (1f + 1.1f * k)
            for (c in 0..2) p[i + c] = lerp(p[i + c], l * MORNING_BLUE[c], k)
        }
    }

    /**
     * What [WeatherShaders.FINAL_FS] makes of the finished light, as numbers that can be anywhere between
     * those of one weather and another.
     */
    fun finish(): Finish {
        val s = scene
        val e = exposure
        return Finish(
            floatArrayOf(
                *FloatArray(3) { lerp(air.horizon[it] * 0.18f + ambient[it] * 0.62f, ambient[it] * lerp(0.80f, 1.10f, s.fog), overcast) * e },
                (0.26f * morningMist + 0.40f * s.fog).coerceAtMost(0.50f) * (1f - 0.6f * smooth(6f, 14f, s.windMs)),
                s.windMs,
                s.rain,
                *floor,
                if (s.rain > 0f) 0.45f + 0.55f * s.rain else 0f,
                1f - overcast,
                0.10f + 0.10f * s.fog + 0.06f * night,
                night,
                smooth(3f, 14f, s.sunElevationDeg) + 1.6f * smooth(-14f, -7f, s.sunElevationDeg) * (1f - smooth(-2f, 2f, s.sunElevationDeg)),
                0.22f * (1f - 0.75f * overcast) * (1f - 0.8f * night),
                s.thunder,
                *FloatArray(3) { murk[it] * 1.12f * e },
            ),
        )
    }

    /** See [Weather.finish]. */
    class Finish(private val v: FloatArray) {
        val mist get() = v.copyOfRange(0, 3)
        val shoreMist get() = v[3]
        val windMs get() = v[4]
        val rain get() = v[5]
        val floor get() = v.copyOfRange(6, 9)
        val glass get() = v[9]
        val moonlit get() = v[10]
        val bloom get() = v[11]
        val night get() = v[12]
        val daylight get() = v[13]
        val punch get() = v[14]
        val thunder get() = v[15]
        val veil get() = v.copyOfRange(16, 19)

        fun towards(other: Finish, share: Float): Finish = when {
            share <= 0f -> this
            share >= 1f -> other
            else -> Finish(FloatArray(v.size) { lerp(v[it], other.v[it], share) })
        }
    }

    companion object {
        /** Of a clear sky with a full moon. */
        private const val NIGHT_LUMINANCE = 0.0100f
        private val NEUTRAL_GREY = floatArrayOf(0.935f, 1.0f, 1.055f)
        private val FOG_GREY = floatArrayOf(0.99f, 1.0f, 0.99f)
        private val BLUE_HOUR = floatArrayOf(0.62f, 0.94f, 1.50f)
        private val MORNING_BLUE = floatArrayOf(0.74f, 1.00f, 1.62f)
        private val EMBER = floatArrayOf(1.75f, 0.84f, 0.42f)

        fun luminance(c: FloatArray) = c[0] * 0.2126f + c[1] * 0.7152f + c[2] * 0.0722f

        private fun differs(a: Float, b: Float, by: Float) = kotlin.math.abs(a - b) > by || (a > 0f) != (b > 0f)

        /** A forecast that was refreshed by a hair must not make the rain start over. */
        private fun WeatherScene.fallsLike(o: WeatherScene) =
            !differs(rain, o.rain, 0.03f) && !differs(snow, o.snow, 0.03f) && !differs(hail, o.hail, 0.03f) && !differs(windMs, o.windMs, 0.8f)
    }
}

internal fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

internal fun smooth(a: Float, b: Float, x: Float): Float {
    val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
