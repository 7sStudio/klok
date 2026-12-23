package com.sevenstudio.klok.ui.ringing.weather

import android.annotation.SuppressLint
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES30
import android.opengl.GLUtils
import android.util.Half
import com.sevenstudio.klok.R
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * How long letters take to light up once they have come to rest, wherever that is: a wheel that
 * stops or the time landing in its valley.
 */
internal const val LETTERS_GLOW_MS = 55

/** How long one sky takes to give way to another. */
internal const val SKY_DISSOLVE_MS = 420

/**
 * Draws one [WeatherScene] with OpenGL ES 3. All calls must happen on the thread owning the
 * current EGL context.
 *
 * Frame graph: clouds (low resolution, temporally accumulated) -> light shafts -> HDR scene with
 * landscape, fog, lightning and precipitation -> water on glass -> bloom, exposure and
 * tone mapping at native resolution.
 */
internal class WeatherRenderer(
    resources: Resources,
    private val width: Int,
    private val height: Int,
    /** Taller than [height] to continue the picture downwards as a lake. */
    private val outputHeight: Int = height,
    /** Known from an earlier start; see [slowDown]. */
    startPace: Int = 0,
    private val prepared: Prepared? = null,
    /** Whether landscapes of this size will be needed again. */
    private val keepsTerrain: Boolean = false,
) {

    private val aspect = width.toFloat() / height
    private val camera = SkyCamera(width, height)
    private val tanX = camera.tanX.toFloat()
    private val tanY = camera.tanY.toFloat()

    private val noiseProgram = GlProgram(WeatherShaders.FULLSCREEN_VS, WeatherShaders.NOISE_FS, prepared)
    private val cloudProgram = GlProgram(WeatherShaders.FULLSCREEN_VS, WeatherShaders.CLOUD_FS, prepared)
    private val temporalProgram = GlProgram(WeatherShaders.FULLSCREEN_VS, WeatherShaders.TEMPORAL_FS, prepared)
    private val shaftsProgram = GlProgram(WeatherShaders.FULLSCREEN_VS, WeatherShaders.SHAFTS_FS, prepared)
    private val terrainProgram = GlProgram(WeatherShaders.FULLSCREEN_VS, WeatherShaders.TERRAIN_FS, prepared)
    private val sceneProgram = GlProgram(WeatherShaders.FULLSCREEN_VS, WeatherShaders.SCENE_FS, prepared)
    private val particleProgram = GlProgram(WeatherShaders.PARTICLE_VS, WeatherShaders.PARTICLE_FS, prepared)
    private val boltProgram = GlProgram(WeatherShaders.BOLT_VS, WeatherShaders.BOLT_FS, prepared)
    private val dropProgram = GlProgram(WeatherShaders.DROP_VS, WeatherShaders.DROP_FS, prepared)
    private val wipeProgram = GlProgram(WeatherShaders.DROP_VS, WeatherShaders.WIPE_FS, prepared)
    private val bloomProgram = GlProgram(WeatherShaders.FULLSCREEN_VS, WeatherShaders.BLOOM_FS, prepared)
    private val ridgeProgram = GlProgram(WeatherShaders.FULLSCREEN_VS, WeatherShaders.RIDGE_FS, prepared)
    private val finalProgram = GlProgram(WeatherShaders.SCREEN_VS, WeatherShaders.FINAL_FS, prepared)

    private val emptyVao = IntArray(1).also { GLES30.glGenVertexArrays(1, it, 0) }[0]
    private val newNoise = ArrayList<Triple<String, Int, Int>>()
    private val noise = bakeNoise(NOISE_SIZE, detail = false)
    private val detail = bakeNoise(DETAIL_SIZE, detail = true)
    private val moonMap = uploadMoon(resources)
    private val skyTexture = IntArray(1).also { GLES30.glGenTextures(1, it, 0) }[0]
    private val terrain = GlTarget(width, height, intArrayOf(GLES30.GL_RGBA16F, GLES30.GL_RGBA8))
    private var terrainRows = 0

    /** 0 is the fastest; see [slowDown]. */
    var pace = startPace.coerceIn(0, PACES.lastIndex)
        private set
    val sceneEvery: Int get() = PACES[pace].sceneEvery
    private lateinit var cloudRaw: GlTarget
    private lateinit var cloudHistory: Array<GlTarget>
    private lateinit var shafts: GlTarget
    private lateinit var hdr: GlTarget
    private val bloom = GlTarget(max(width / 10, 32), max(height / 10, 32), intArrayOf(GLES30.GL_RGBA16F))

    private val beads = GlTarget(width / 2, height / 2, intArrayOf(GLES30.GL_RGBA8))
    private val drops = GlTarget(width / 2, height / 2, intArrayOf(GLES30.GL_RGBA8))
    private val dropInstances = GlInstances(intArrayOf(4, 1), GlassRain.MAX_BEADS_PER_FRAME)
    private val boltInstances = GlInstances(intArrayOf(4, 3), Lightning.MAX_SEGMENTS)
    private val glass = GlassRain(height.toFloat() / width)
    private val lightning = Lightning()
    private val particles = Precipitation(tanX, tanY)
    private val particleInstances = GlInstances(intArrayOf(4, 4), Precipitation.MAX)

    private val meterFramebuffer = IntArray(1).also { GLES30.glGenFramebuffers(1, it, 0) }[0]
    private val meterPixel = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder())

    private lateinit var scene: WeatherScene
    /** The weather the drops and flakes in the air were made for. */
    private lateinit var falling: WeatherScene
    private lateinit var air: Atmosphere.Result
    private var ambient = FloatArray(3)
    private var cloudLight = FloatArray(3)
    private var groundLight = FloatArray(3)
    private var sunDir = doubleArrayOf(0.0, 1.0, 0.0)
    private var moonDir = doubleArrayOf(0.0, 1.0, 0.0)
    private var lightDir = sunDir
    private var frame = 0
    private var cloudFrame = 0
    private var cloudFramesInScene = 0
    private var idleSeconds = 0f
    // A different stretch of sky every time.
    private var windX = Random.nextFloat() * 60f
    private var windZ = Random.nextFloat() * 60f
    private var meanLuminance = 0f
    private var meterFrames = 0

    /** Which stretch of sky this is. Handing it on lets another renderer continue with the same clouds. */
    var sky: Pair<Float, Float>
        get() = windX to windZ
        set(value) {
            windX = value.first
            windZ = value.second
        }

    /** Colour of the lake where it is deep, as shown on screen. */
    var floor = floatArrayOf(0.04f, 0.08f, 0.14f)

    private var title = 0
    private var titleArea = 0f
    private var titleIsDark = false
    private var titleIsAway = false
    private var titleFade = 1f

    /** Another frame is needed for letters on their way in or out. */
    val isTitleFading: Boolean get() = title != 0 && titleFade != (if (titleIsAway) 0f else 1f)

    /** How much brighter or darker the scene measures without its letters; 0 until it is known. */
    private var awayGain = 0f

    init {
        allocateTargets()
        terrain.clear()
    }

    private var surfaceWidth = width
    private var surfaceHeight = outputHeight

    /** Size of the buffer the picture is shown in, should it differ from what this was made for. */
    fun setSurfaceSize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        surfaceWidth = width
        surfaceHeight = height
    }

    /** True once the landscape exists; until then [bakeTerrainStrip] must be called every frame. */
    val isReady: Boolean get() = terrainRows >= terrain.height

    private val terrainName = if (keepsTerrain) prepared?.name("terrain", WeatherShaders.TERRAIN_FS, width, height, tanX, tanY) else null

    /** The landscape from an earlier start. */
    fun loadTerrain(): Boolean {
        val texels = terrain.width * terrain.height
        val kept = terrainName?.let { prepared?.read(it, texels * 12) } ?: return false
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 4)
        for ((i, type) in intArrayOf(GLES30.GL_HALF_FLOAT, GLES30.GL_UNSIGNED_BYTE).withIndex()) {
            kept.position(if (i == 0) 0 else texels * 8)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, terrain.textures[i])
            GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, terrain.width, terrain.height, GLES30.GL_RGBA, type, kept)
        }
        terrainRows = terrain.height
        return true
    }

    private var terrainIsNew = false

    /**
     * Fetches from the GPU what had to be made this time, for the next start. That holds up the picture
     * for a moment, so only once it has been standing for a while. Does something only once per phone.
     */
    fun keepPrepared() {
        if (terrainIsNew) keepTerrain()
        terrainIsNew = false
        for ((name, texture, size) in newNoise) keepNoise(name, texture, size)
        newNoise.clear()
    }

    private fun keepNoise(name: String, texture: Int, size: Int) {
        val copy = ByteBuffer.allocateDirect(size * size * size * 4)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, meterFramebuffer)
        for (z in 0 until size) {
            GLES30.glFramebufferTextureLayer(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, texture, 0, z)
            copy.position(z * size * size * 4)
            GLES30.glReadPixels(0, 0, size, size, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, copy)
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        if (GLES30.glGetError() == GLES30.GL_NO_ERROR) prepared?.write(name) { copy.also { it.rewind() } }
    }

    @SuppressLint("HalfFloat") // Lint takes the buffer around the numbers for one of them.
    private fun keepTerrain() {
        val name = terrainName ?: return
        val texels = terrain.width * terrain.height
        val shape = ByteBuffer.allocateDirect(texels * 16).order(ByteOrder.nativeOrder())
        val material = ByteBuffer.allocateDirect(texels * 4).order(ByteOrder.nativeOrder())
        terrain.bind()
        GLES30.glPixelStorei(GLES30.GL_PACK_ALIGNMENT, 4)
        GLES30.glReadBuffer(GLES30.GL_COLOR_ATTACHMENT0)
        GLES30.glReadPixels(0, 0, terrain.width, terrain.height, GLES30.GL_RGBA, GLES30.GL_FLOAT, shape)
        GLES30.glReadBuffer(GLES30.GL_COLOR_ATTACHMENT1)
        GLES30.glReadPixels(0, 0, terrain.width, terrain.height, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, material)
        GLES30.glReadBuffer(GLES30.GL_COLOR_ATTACHMENT0)
        if (GLES30.glGetError() != GLES30.GL_NO_ERROR) return
        prepared?.write(name) {
            val out = ByteBuffer.allocateDirect(texels * 12).order(ByteOrder.nativeOrder())
            for (i in 0 until texels * 4) out.putShort(Half.toHalf(shape.getFloat(i * 4)))
            out.put(material)
            out.flip()
            out
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        prepared?.tidy()
    }

    /** Bakes the landscape in strips so no single GPU job is long enough to stall the display. */
    fun bakeTerrainStrip() {
        val rows = min(TERRAIN_STRIP_ROWS, terrain.height - terrainRows)
        GLES30.glBindVertexArray(emptyVao)
        GLES30.glDisable(GLES30.GL_BLEND)
        terrain.bind()
        GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
        GLES30.glScissor(0, terrainRows, terrain.width, rows)
        terrainProgram.use().f("uTan", tanX, tanY)
        fullscreen()
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glFlush()
        terrainRows += rows
        // Nothing but sky above the highest summit.
        if (terrainRows > terrain.height * 0.52f) terrainRows = terrain.height
        if (isReady) terrainIsNew = true
    }

    /** The outline of the land, fetched from the GPU. The rest of the work is in [Ridge.toMask]. */
    fun ridge(): Ridge {
        val target = GlTarget(terrain.width, terrain.height, intArrayOf(GLES30.GL_RGBA8))
        GLES30.glBindVertexArray(emptyVao)
        GLES30.glDisable(GLES30.GL_BLEND)
        target.bind()
        ridgeProgram.use().texture("uTerrain", 0, terrain.textures[0])
        fullscreen()
        val pixels = ByteBuffer.allocateDirect(target.width * target.height * 4)
        GLES30.glReadPixels(0, 0, target.width, target.height, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)
        target.release()
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        return Ridge(target.width, target.height, pixels)
    }

    class Ridge(private val width: Int, private val height: Int, private val rgba: ByteBuffer) {
        /** An opacity mask the size of the picture. For any thread. */
        fun toMask(): Bitmap {
            val source = ByteArray(width * height * 4).also { rgba.rewind(); rgba.get(it) }
            val mask = Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8)
            val rows = ByteArray(mask.rowBytes * height)
            for (y in 0 until height) {
                val to = (height - 1 - y) * mask.rowBytes
                val from = y * width * 4
                for (x in 0 until width) rows[to + x] = source[from + x * 4]
            }
            mask.copyPixelsFromBuffer(ByteBuffer.wrap(rows))
            return mask
        }
    }

    fun setScene(next: WeatherScene) {
        light(next)
        cloudFramesInScene = 0
        meanLuminance = 0f
        meterFrames = 0
        beads.clear()
        drops.clear()
        if (next.rain > 0f) glass.reset(next.rain)
        lightning.restart()
        startFalling(next)
    }

    private fun startFalling(next: WeatherScene) {
        falling = next
        particles.reset(next)
        repeat(90) { particles.step(1f / 30f) }
    }

    /**
     * Moves the current scene to another hour or weather without starting over: the clouds dissolve
     * into their new shape and light, so it can follow a finger.
     *
     * @param fresh nothing of the clouds before is kept; for use behind [holdPicture].
     */
    fun relight(next: WeatherScene, coarse: Boolean = false, fresh: Boolean = false) {
        val before = scene
        light(next, coarse)
        // The same sky in better light: its clouds are finished already.
        if (next == before) return
        if (fresh) cloudRows = 0
        cloudFramesInScene = if (fresh) 0 else min(cloudFramesInScene, RELIGHT_HISTORY_FRAMES)
        meterFrames = 0
        // A forecast that was refreshed by a hair must not make the rain start over.
        if (differs(falling.rain, next.rain, 0.03f)) {
            beads.clear()
            drops.clear()
            if (next.rain > 0f) glass.reset(next.rain)
        }
        if (before.thunder != next.thunder) lightning.restart()
        if (differs(falling.rain, next.rain, 0.03f) || differs(falling.snow, next.snow, 0.03f) ||
            differs(falling.hail, next.hail, 0.03f) || differs(falling.windMs, next.windMs, 0.8f)
        ) {
            startFalling(next)
        }
    }

    private fun differs(a: Float, b: Float, by: Float) = abs(a - b) > by || (a > 0f) != (b > 0f)

    // ------------------------------------------------------------------ from one picture to the next

    private val overlayProgram by lazy { GlProgram(WeatherShaders.FULLSCREEN_VS, WeatherShaders.OVERLAY_FS, prepared) }
    private var before: GlTarget? = null
    private var heldFrames = 0
    private var dissolved = 0f
    private var dissolveSpeed = 1f

    /** The next frame differs from this one even if nothing else changes. */
    val isDissolving: Boolean get() = before != null

    /** Still the old picture alone, while the new one takes shape behind it. */
    val isHolding: Boolean get() = before != null && heldFrames < HOLD_FRAMES

    /**
     * Keeps showing the picture as it is now. Whatever is changed after this (weather, hour, letters)
     * is built out of sight, with its clouds and its exposure, and then dissolves into view as a whole.
     */
    fun holdPicture(time: Float) {
        if (!isHolding) {
            val old = before
            val now = GlTarget(surfaceWidth, surfaceHeight, intArrayOf(GLES30.GL_RGBA8))
            GLES30.glBindVertexArray(emptyVao)
            GLES30.glDisable(GLES30.GL_BLEND)
            now.bind()
            drawFinal(time, 1f, now)
            drawBefore(now)
            old?.release()
            before = now
        }
        heldFrames = 0
        dissolved = 0f
        dissolveSpeed = 1f
        meterFrames = 0
    }

    private fun drawBefore(target: GlTarget?) {
        val picture = before ?: return
        if (target != null) target.bind() else {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
        }
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        overlayProgram.use().apply {
            texture("uPictureBefore", 0, picture.textures[0])
            f("uAlpha", 1f - smooth(0f, 1f, dissolved))
        }
        fullscreen()
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun dissolve(dt: Float) {
        if (before == null) return
        drawBefore(null)
        if (isHolding) heldFrames++ else dissolved += dt * 1000f / SKY_DISSOLVE_MS * dissolveSpeed
        if (dissolved >= 1f || dt <= 0f) {
            before?.release()
            before = null
        }
    }

    /**
     * Stands [mask] (white on nothing, same aspect as the frame) in the valley, behind the ridges
     * and in front of the sky. Null takes it away.
     *
     * @param away it will be back: the light stays as it is with the letters there.
     */
    fun setTitle(mask: Bitmap?, dark: Boolean, away: Boolean = false) {
        titleIsDark = dark
        if (away != titleIsAway) awayGain = 0f
        // Taken away by hand, they must not linger in the picture that is on its way out.
        if (away) {
            heldFrames = HOLD_FRAMES
            dissolveSpeed = 5f
        }
        // Going away they fade where they stand, and fade in again on return.
        if (!away && !titleIsAway) titleFade = 1f
        titleIsAway = away
        if (away) return
        if (mask == null) {
            if (title != 0) GLES30.glDeleteTextures(1, intArrayOf(title), 0)
            title = 0
            return
        }
        if (title == 0) title = IntArray(1).also { GLES30.glGenTextures(1, it, 0) }[0]
        val pixels = ByteBuffer.allocateDirect(mask.byteCount)
        mask.copyPixelsToBuffer(pixels)
        pixels.flip()
        var sum = 0L
        for (i in 0 until pixels.limit() step 64) sum += pixels.get(i).toInt() and 0xFF
        titleArea = sum / 255f / (pixels.limit() / 64f)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, title)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ROW_LENGTH, mask.rowBytes)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R8, mask.width, mask.height, 0,
            GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, pixels,
        )
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ROW_LENGTH, 0)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 4)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        textureParameters(GLES30.GL_TEXTURE_2D, GLES30.GL_LINEAR_MIPMAP_LINEAR, GLES30.GL_CLAMP_TO_EDGE)
    }

    /** Brightness that comes out of the tone curve as paper white (or ink) whatever the hour. */
    private fun titleLuminance(): Float = (if (titleIsDark) TITLE_DARK else TITLE_LIGHT * (1f - 0.45f * night)) / exposure()

    private fun light(next: WeatherScene, coarse: Boolean = false) {
        scene = next
        sunDir = camera.direction(next.sunX, next.visualSunElevationDeg)
        moonDir = camera.direction(next.moonX, next.moonElevationDeg)
        lightDir = if (next.sunIsKeyLight) sunDir else moonDir
        air = Atmosphere.bake(camera, next, coarse)
        // Under a closed deck, sunlight and skylight mix into a neutral grey.
        val luminance = air.ambient[0] * 0.2126f + air.ambient[1] * 0.7152f + air.ambient[2] * 0.0722f
        val neutral = 0.94f * overcast
        val lightLuminance = air.lightAtClouds[0] * 0.2126f + air.lightAtClouds[1] * 0.7152f + air.lightAtClouds[2] * 0.0722f
        cloudLight = FloatArray(3) { lerp(air.lightAtClouds[it], lightLuminance * NEUTRAL_GREY[it], neutral) }
        // Light that has skimmed the whole atmosphere arrives mixed with skylight: ember, not pure red.
        val ember = if (next.sunIsKeyLight) 0.62f * (1f - smooth(-0.5f, 4f, next.sunElevationDeg)) else 0f
        cloudLight = FloatArray(3) { lerp(cloudLight[it], lightLuminance * EMBER[it], ember) }
        val groundLuminance = air.lightAtGround[0] * 0.2126f + air.lightAtGround[1] * 0.7152f + air.lightAtGround[2] * 0.0722f
        groundLight = FloatArray(3) { lerp(air.lightAtGround[it], groundLuminance * EMBER[it], ember) }
        // Fog is white; only clear air is blue.
        val grey = FloatArray(3) { lerp(NEUTRAL_GREY[it], FOG_GREY[it], next.fog.coerceIn(0f, 1f)) }
        // Shade is lit by the blue sky, never by the sun: most visible while the sun is low.
        val cool = max(0.80f * dusk, 0.60f * lowSun)
        ambient = FloatArray(3) { lerp(lerp(air.ambient[it], luminance * BLUE_HOUR[it], cool), luminance * grey[it], neutral) }
        clearSunriseSky()
        val buffer = floatBuffer(air.pixels.size).apply { put(air.pixels).flip() }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, skyTexture)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA16F, air.width, air.height, 0,
            GLES30.GL_RGBA, GLES30.GL_FLOAT, buffer,
        )
        textureParameters(GLES30.GL_TEXTURE_2D, GLES30.GL_LINEAR, GLES30.GL_CLAMP_TO_EDGE)
    }

    /**
     * For a phone that cannot keep up. The picture stays exactly as good; only what changes too slowly
     * for anyone to follow, clouds a few kilometres away, is spread over more frames.
     */
    fun slowDown(): Boolean {
        if (pace >= PACES.lastIndex) return false
        pace++
        return true
    }

    fun freezeLightning() = lightning.freezeAfterStrike()

    /**
     * Renders to the default framebuffer.
     * @param dt seconds since the previous frame; 0 refines a still image.
     * @param fade overall opacity against black.
     * @param whole false to move only what is quick: water, light in the lens, rain. The sky keeps its
     * last picture, which nobody can tell from one frame to the next.
     * @param swift clouds are finished in this very frame. Otherwise they are drawn in parts, see [PACES],
     * which leaves time for many more pixels.
     */
    fun draw(time: Float, dt: Float, fade: Float, whole: Boolean = true, swift: Boolean = true) {
        GLES30.glBindVertexArray(emptyVao)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        if (dt > 0f) lightning.update(dt, scene.thunder)
        titleFade = when {
            dt <= 0f -> if (titleIsAway) 0f else 1f
            titleIsAway -> (titleFade - dt / TITLE_OUT_SECONDS).coerceAtLeast(0f)
            else -> (titleFade + dt / TITLE_IN_SECONDS).coerceAtMost(1f)
        }
        idleSeconds += dt
        val busy = scene.rain > 0f || scene.snow > 0f || scene.hail > 0f || scene.thunder > 0f
        if (whole) {
            cloudSeconds += idleSeconds
            if (cloudRows == 0) {
            // Wind a kilometre up is about twice the wind measured at ten metres. It comes in long, uneven
            // swells and veers a little, so clouds never slide by like a conveyor belt.
            val swell = 1f + 0.30f * sin(time * 0.061f) + 0.18f * sin(time * 0.147f + 1.7f)
            val windStepX = (0.0012f + scene.windMs * 0.0019f) * swell * cloudSeconds
            val windStepZ = -windStepX * (0.35f + 0.16f * sin(time * 0.043f + 0.6f))
            windX += windStepX
            windZ += windStepZ
            cloudStepX = windStepX
            cloudStepZ = windStepZ
            cloudSeconds = 0f
            cloudFrame++
            }
            drawClouds(if (swift) cloudRaw.height else cloudRaw.height / PACES[pace].cloudParts + 1)
        }
        if (whole || busy) {
            drawScene(time, if (dt > 0f && !busy) idleSeconds else dt)
            drawBloom()
        }
        if (scene.rain > 0f) drawGlass(dt)
        if (whole) meterExposure(if (dt > 0f) idleSeconds else 0f)
        drawFinal(time, fade)
        dissolve(dt)
        if (whole) idleSeconds = 0f
        frame++
    }

    private fun drawBloom() {
        GLES30.glDisable(GLES30.GL_BLEND)
        bloom.bind()
        bloomProgram.use().texture("uScene", 0, hdr.textures[0])
        fullscreen()
    }

    /** Rows of the current cloud picture that are done, and how far the wind has moved it since the last. */
    private var cloudRows = 0
    private var cloudStepX = 0f
    private var cloudStepZ = 0f
    private var cloudSeconds = 0f
    private var latestClouds = 0

    private fun drawClouds(rows: Int) {
        GLES30.glDisable(GLES30.GL_BLEND)
        cloudRaw.bind()
        GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
        GLES30.glScissor(0, cloudRows, cloudRaw.width, rows)
        cloudProgram.use().apply {
            f("uTan", tanX, tanY)
            texture("uNoise", 0, noise, GLES30.GL_TEXTURE_3D)
            texture("uDetail", 1, detail, GLES30.GL_TEXTURE_3D)
            texture("uSky", 2, skyTexture)
            texture("uTerrain", 3, terrain.textures[0])
            f("uLightDir", lightDir)
            f("uLightCol", cloudLight)
            // At twilight clouds are lit from the glowing horizon as much as from overhead.
            f("uAmbient", FloatArray(3) { lerp(ambient[it], ambient[it] * 0.85f + air.horizon[it] * 0.22f, twilight) })
            f("uTwilight", twilight)
            f("uNight", night)
            f("uGroundLight", FloatArray(3) { lerp(groundLight[it], cloudLight[it], overcast) * max(lightDir[1], 0.0).toFloat() * (0.08f + 0.35f * scene.snowCover) })
            f("uBolt", lightning.origin)
            f("uClosed", overcast)
            f("uCoverage", scene.coverage)
            f("uDensity", scene.cloudDensity)
            f("uStratus", scene.stratus)
            f("uBase", scene.cloudBaseKm)
            f("uTop", scene.cloudTopKm)
            f("uCirrus", scene.cirrus)
            f("uRolls", ((scene.thunder + 0.35f * scene.rain * (1f - scene.thunder)) * overcast + 0.7f * twilight * smooth(0.46f, 0.54f, scene.coverage)).coerceAtMost(1f))
            f("uHaze", 0.012f + 0.014f * scene.airHaze)
            f("uWind", windX, windZ)
            f("uJitter", (cloudFrame % 64) * 0.61803399f % 1f)
            f("uSubpixel", (halton(cloudFrame % 16 + 1, 2) - 0.5f) / cloudRaw.width, (halton(cloudFrame % 16 + 1, 3) - 0.5f) / cloudRaw.height)
            i("uSteps", CLOUD_STEPS)
        }
        fullscreen()
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        cloudRows += rows
        if (cloudRows < cloudRaw.height) return
        cloudRows = 0

        val history = clouds
        latestClouds = 1 - latestClouds
        val target = clouds
        target.bind()
        temporalProgram.use().apply {
            f("uTan", tanX, tanY)
            texture("uCurrent", 0, cloudRaw.textures[0])
            texture("uCurrentAux", 1, cloudRaw.textures[1])
            texture("uHistory", 2, history.textures[0])
            texture("uHistoryAux", 3, history.textures[1])
            f("uWindStep", cloudStepX, cloudStepZ)
            f("uBlend", max(1f / (cloudFramesInScene + 1), 0.07f))
        }
        fullscreen()
        cloudFramesInScene++
        drawShafts()
    }

    private val clouds: GlTarget get() = cloudHistory[latestClouds]

    private fun lightUv(): FloatArray = camera.project(lightDir).also {
        it[0] = it[0] * 0.5f + 0.5f
        it[1] = it[1] * 0.5f + 0.5f
    }

    private fun drawShafts() {
        shafts.bind()
        val uv = lightUv()
        shaftsProgram.use().apply {
            texture("uClouds", 0, clouds.textures[0])
            texture("uTerrain", 1, terrain.textures[0])
            f("uLightUv", uv[0], uv[1])
            f("uAspect", aspect)
            f("uJitter", (frame % 64) * 0.61803399f % 1f)
        }
        fullscreen()
    }

    private val overcast: Float get() = max(smooth(0.50f, 0.75f, scene.coverage), smooth(0f, 0.6f, scene.fog))
    private val twilight: Float
        get() = smooth(-16f, -6f, scene.sunElevationDeg) * (1f - smooth(0f, 8f, scene.sunElevationDeg)) * (1f - overcast)

    /** Thin valley mist on calm, clear mornings while the sun is low. */
    private val morningMist: Float
        get() = (1f - overcast) * (1f - smooth(9f, 24f, scene.sunElevationDeg)) * smooth(-10f, 0f, scene.sunElevationDeg) *
            (1f - smooth(3f, 8f, scene.windMs))
    /** How damp the air among the mountains is, 0..1. In thick fog nothing of it could be seen. */
    private val lowClouds: Float
        get() = (smooth(0.12f, 0.75f, scene.coverage) * 0.85f + 0.35f * morningMist).coerceAtMost(1f) * (1f - smooth(0.3f, 0.8f, scene.fog))
    /** Blue hour: the sun is down, the sky above still bright. */
    private val dusk: Float
        get() = smooth(-14f, -7f, scene.sunElevationDeg) * (1f - smooth(-3f, 1f, scene.sunElevationDeg)) * (1f - overcast)
    /** 1 while the sun touches the horizon, 0 once it is well up or gone. */
    private val lowSun: Float
        get() = if (scene.sunIsKeyLight) 1f - smooth(3f, 14f, scene.sunElevationDeg) else 0f

    /** Around sunrise and sunset the sky far from the sun stays blue; single scattering alone turns it grey-mauve. */
    private fun clearSunriseSky() {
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
    private val night: Float get() = 1f - smooth(-12f, -2f, scene.sunElevationDeg)

    private fun GlProgram.lighting(flash: Float) {
        f("uTan", tanX, tanY)
        f("uLightDir", lightDir)
        f("uLightCol", cloudLight)
        f("uGroundLightCol", groundLight)
        f("uAmbient", ambient)
        f("uHorizon", air.horizon)
        f("uFlashCol", FLASH_COLOR, flashGain())
        f("uFlash", flash)
        f("uOvercast", overcast)
        f("uFog", scene.fog)
        f("uGroundHaze", scene.groundHaze)
        f("uSnowCover", scene.snowCover)
    }

    /** Lightning is far brighter than a night sky but only a few times brighter than daylight. */
    private fun flashGain(): Float = max(meanLuminance, 0.0015f) * (5f + 9f * night)

    private fun drawScene(time: Float, dt: Float) {
        val flash = if (scene.thunder > 0f) lightning.flash * (0.6f + 0.4f * scene.thunder) else 0f
        hdr.bind()
        GLES30.glDisable(GLES30.GL_BLEND)
        sceneProgram.use().apply {
            lighting(flash)
            texture("uSky", 0, skyTexture)
            texture("uClouds", 1, clouds.textures[0])
            texture("uAux", 2, clouds.textures[1])
            texture("uTerrain", 3, terrain.textures[0])
            texture("uShafts", 4, shafts.textures[0])
            texture("uNoise", 5, noise, GLES30.GL_TEXTURE_3D)
            texture("uMaterial", 6, terrain.textures[1])
            texture("uMoonMap", 7, moonMap)
            f("uRain", scene.rain)
            f("uRainWind", particles.windX)
            f("uWindMs", scene.windMs)
            f("uMist", morningMist)
            f("uSunDir", sunDir)
            f("uMoonDir", moonDir)
            lightUv().let { f("uLightUv", it[0], it[1]) }
            f("uCloudTexel", 1f / clouds.width, 1f / clouds.height)
            f("uStars", 0.16f * (1f - smooth(-14f, -5f, scene.sunElevationDeg)))
            f("uMoon", if (scene.moonElevationDeg > 0f) 0.15f * night else 0f)
            scene.moon.let {
                // The Sun as seen from the Moon, in the frame of the lunar disc: x to its east, y to its north, z to us.
                val limb = Math.toRadians((it.brightLimbDeg - it.axisDeg).toDouble())
                val away = Math.toRadians(it.elongationDeg.toDouble())
                f("uMoonSun", floatArrayOf((-sin(limb) * sin(away)).toFloat(), (cos(limb) * sin(away)).toFloat(), -cos(away).toFloat()))
                val axis = Math.toRadians(it.axisDeg.toDouble())
                f("uMoonAxis", cos(axis).toFloat(), sin(axis).toFloat())
            }
            f("uSun", if (scene.sunElevationDeg > -1.2f) 1f else 0f)
            f("uTime", time)
            f("uShaftGain", (if (scene.sunIsKeyLight) 0.017f else 0.0050f) * (1f + 0.5f * scene.airHaze) * (1f - 0.8f * overcast) *
                (0.15f + 0.85f * smooth(0.18f, 0.42f, scene.coverage)))
            f("uLowClouds", lowClouds)
            f("uLowSun", lowSun)
            f("uThunder", scene.thunder)
            // Snow keeps the little light there is: on a winter night the ground is brighter than the sky.
            f("uSnowNight", 5f * night * smooth(0.5f, 1f, scene.snowCover))
            f("uFogWarm", smooth(0.3f, 0.7f, scene.fog) * lowSun * smooth(-4f, 0f, scene.sunElevationDeg))
            f("uDusk", dusk)
            f("uHazeDim", 1f - 0.24f * max(smooth(0.30f, 0.52f, scene.coverage), 1f - smooth(2f, 9f, scene.sunElevationDeg)) * (1f - smooth(0f, 0.6f, scene.fog)) * (1f - 0.75f * smooth(0.6f, 1f, scene.snowCover)))
            f("uTitleOn", if (title != 0) titleFade else 0f)
            if (title != 0) {
                texture("uTitle", 8, title)
                val ink = titleLuminance()
                f("uTitleInk", if (titleIsDark) floatArrayOf(ink * 0.55f, ink * 0.8f, ink * 1.5f) else floatArrayOf(ink * 1.03f, ink, ink * 0.93f))
                f("uTitleShade", if (titleIsDark) 0f else 0.34f)
            }
        }
        fullscreen()

        GLES30.glEnable(GLES30.GL_BLEND)
        if (scene.thunder > 0f && lightning.hasBolt && lightning.channel > 0.004f) {
            boltProgram.use().apply {
                f("uReveal", lightning.reveal)
                f("uAspect", aspect)
                f("uColor", FLASH_COLOR)
                f("uGain", lightning.channel * max(meanLuminance, 0.0015f) * (45f + 160f * night))
            }
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
            boltInstances.draw(lightning.write(boltInstances.data))
            GLES30.glBindVertexArray(emptyVao)
        }

        if (particles.count > 0) {
            if (dt > 0f) particles.step(dt * PRECIPITATION_TIME_SCALE)
            val lum = max(meanLuminance, 0.0004f)
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            particleProgram.use().apply {
                f("uTan", tanX, tanY)
                f("uPixel", 2f * tanY / hdr.height)
                f("uShutter", SHUTTER_SECONDS)
                tint("uRain", 2.9f * lum, flash)
                tint("uSnow", 4.0f * lum, flash)
            }
            particleInstances.draw(particles.write(particleInstances.data))
            GLES30.glBindVertexArray(emptyVao)
        }
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, hdr.textures[0])
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
    }

    private fun GlProgram.tint(name: String, luminance: Float, flash: Float) {
        val lit = luminance * (1f + 2.2f * flash)
        f(name, floatArrayOf(lit * 0.95f, lit, lit * 1.06f))
    }

    private fun drawGlass(dt: Float) {
        if (dt > 0f) glass.step(min(dt, 1f / 30f), scene.rain)
        beads.bind()
        GLES30.glEnable(GLES30.GL_BLEND)
        // Running drops wipe the pane, then fresh beads settle on it.
        GLES30.glBlendFunc(GLES30.GL_ZERO, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        wipeProgram.use().f("uPaneAspect", height.toFloat() / width)
        dropInstances.draw(glass.writeWipes(dropInstances.data))
        GLES30.glBlendFuncSeparate(
            GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA, GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA,
        )
        dropProgram.use().f("uPaneAspect", height.toFloat() / width)
        dropInstances.draw(glass.writeBeads(dropInstances.data))

        drops.clear()
        dropInstances.draw(glass.writeDrops(dropInstances.data))
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glBindVertexArray(emptyVao)
    }

    /** Eye adaptation: reads the average scene colour from the smallest mip level. */
    private fun meterExposure(dt: Float) {
        // Half-drawn letters are no measure of anything.
        if (isTitleFading) return
        val settling = meterFrames++ < 6
        if (!settling && (cloudFrame % 6 != 0 || lightning.flash > 0.02f && scene.thunder > 0f)) return
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, meterFramebuffer)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, hdr.textures[0], hdr.levels - 1,
        )
        meterPixel.clear()
        GLES30.glReadPixels(0, 0, 1, 1, GLES30.GL_RGBA, GLES30.GL_FLOAT, meterPixel)
        val measured = meterPixel.getFloat(0) * 0.2126f + meterPixel.getFloat(4) * 0.7152f + meterPixel.getFloat(8) * 0.0722f
        // The eye adapts to the landscape, not to the letters standing in it.
        var lum = if (titleIsAway) {
            if (awayGain == 0f) awayGain = if (meanLuminance > 0f && measured > 0f) (meanLuminance / measured).coerceIn(0.4f, 2.5f) else 1f
            measured * awayGain
        } else if (title == 0 || meanLuminance == 0f) measured else {
            max((measured - titleArea * titleLuminance()) / (1f - titleArea), measured * 0.3f)
        }
        if (lum.isNaN() || lum <= 0f) return
        // One lit wisp beside the moon is not a reason to darken the whole night.
        lum = lerp(lum, min(lum, NIGHT_LUMINANCE), 0.8f * night * (1f - overcast))
        meanLuminance = if (settling || meanLuminance == 0f) lum else meanLuminance + (lum - meanLuminance) * (1f - exp(-dt * 12f * 0.8f))
    }

    private fun exposure(): Float {
        val e = scene.sunElevationDeg
        val key = when {
            e >= 6f -> 0.36f
            e >= -4f -> lerp(0.21f, 0.36f, ((e + 4f) / 8f).coerceAtMost(1f))
            else -> lerp(0.115f, 0.19f, ((e + 12f) / 8f).coerceIn(0f, 1f))
        }
        val mood = 1f - 0.62f * scene.thunder - 0.16f * scene.rain * (1f - scene.thunder) + (0.22f * scene.snow + 0.34f * overcast * (1f - scene.thunder)) * (1f - night) + 0.45f * night * smooth(0.5f, 1f, scene.snowCover) + 0.80f * scene.fog + 0.22f * dusk + 0.20f * lowSun * (1f - dusk) * (1f - overcast)
        // Partial adaptation: brighter scenes still look brighter.
        val lum = max(meanLuminance, 0.0006f)
        return key * mood / lum.pow(0.92f) * if (e < -4f) 0.86f + 0.20f * overcast else 1f
    }

    private fun drawFinal(time: Float, fade: Float, target: GlTarget? = null) {
        if (target != null) target.bind() else {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
        }
        val uv = lightUv()
        finalProgram.use().apply {
            f("uTan", tanX, tanY)
            texture("uScene", 0, hdr.textures[0])
            texture("uBeads", 1, beads.textures[0])
            texture("uDrops", 2, drops.textures[0])
            texture("uClouds", 3, clouds.textures[0])
            texture("uBloomMap", 6, bloom.textures[0])
            texture("uNoise", 4, noise, GLES30.GL_TEXTURE_3D)
            texture("uTerrain", 5, terrain.textures[0])
            f("uPicture", if (outputHeight > height) height.toFloat() / outputHeight else 0f)
            f("uShore", SHORE)
            f("uMistCol", FloatArray(3) { lerp(air.horizon[it] * 0.18f + ambient[it] * 0.62f, ambient[it] * lerp(0.80f, 1.10f, scene.fog), overcast) })
            f("uShoreMist", (0.26f * morningMist + 0.40f * scene.fog).coerceAtMost(0.50f) * (1f - 0.6f * smooth(6f, 14f, scene.windMs)))
            f("uRippleWind", scene.windMs)
            f("uRainfall", scene.rain)
            f("uFloor", floor)
            f("uTitleBlocks", if (title != 0 && titleIsDark) 0.88f * titleFade else 0f)
            if (title != 0) texture("uTitle", 8, title)
            f("uRes", width.toFloat(), height.toFloat())
            f("uLightUv", uv[0], uv[1])
            f("uLightCol", cloudLight)
            f("uGlass", if (scene.rain > 0f) 0.45f + 0.55f * scene.rain else 0f)
            f("uExposure", exposure())
            f("uMoonlit", 1f - overcast)
            f("uBloom", 0.10f + 0.10f * scene.fog + 0.06f * night)
            f("uBeams", (0.06f + 0.94f * smooth(0.24f, 0.48f, scene.coverage) + 0.25f * morningMist * smooth(2f, 8f, scene.sunElevationDeg)).coerceAtMost(1f))
            f("uFlare", if (scene.sunIsKeyLight && scene.sunElevationDeg > 0f) 1f - overcast else 0f)
            f("uFade", fade)
            f("uTime", time)
            f("uScrim", 1f - 0.55f * night)
            f("uNight", night)
            f("uDaylight", smooth(3f, 14f, scene.sunElevationDeg) + 1.6f * smooth(-14f, -7f, scene.sunElevationDeg) * (1f - smooth(-2f, 2f, scene.sunElevationDeg)))
            f("uPunch", 0.22f * (1f - 0.75f * overcast) * (1f - 0.8f * night))
        }
        fullscreen()
    }

    // ------------------------------------------------------------------ a small blurred copy

    private val copy by lazy { GlTarget(max(width / 4, 32), max(outputHeight / 4, 32), intArrayOf(GLES30.GL_RGBA8), mipmapped = true) }
    private val copyLevel get() = min(2, copy.levels - 1)
    private val copyReader = IntArray(1)
    private val copyBuffer = IntArray(1)
    private var copyRequested = false

    /** Size of what [collectCopy] returns. */
    val copyWidth get() = max(copy.width shr copyLevel, 1)
    val copyHeight get() = max(copy.height shr copyLevel, 1)

    /** Call right after [draw]. Shrinks the frame and starts fetching it, without waiting for the GPU. */
    fun requestCopy() {
        copy.bind()
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, 0)
        GLES30.glBlitFramebuffer(0, 0, surfaceWidth, surfaceHeight, 0, 0, copy.width, copy.height, GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_LINEAR)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, copy.textures[0])
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        if (copyReader[0] == 0) {
            GLES30.glGenFramebuffers(1, copyReader, 0)
            GLES30.glGenBuffers(1, copyBuffer, 0)
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, copyBuffer[0])
            GLES30.glBufferData(GLES30.GL_PIXEL_PACK_BUFFER, copyWidth * copyHeight * 4, null, GLES30.GL_STREAM_READ)
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, copyReader[0])
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, copy.textures[0], copyLevel)
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, copyBuffer[0])
        GLES30.glReadPixels(0, 0, copyWidth, copyHeight, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, 0)
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        copyRequested = true
    }

    /** What [requestCopy] asked for some frames ago: RGBA rows from the bottom up. Null if nothing is on its way. */
    fun collectCopy(): ByteArray? {
        if (!copyRequested) return null
        copyRequested = false
        val size = copyWidth * copyHeight * 4
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, copyBuffer[0])
        val mapped = GLES30.glMapBufferRange(GLES30.GL_PIXEL_PACK_BUFFER, 0, size, GLES30.GL_MAP_READ_BIT) as? ByteBuffer
        val pixels = mapped?.let { ByteArray(size).also(it::get) }
        GLES30.glUnmapBuffer(GLES30.GL_PIXEL_PACK_BUFFER)
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)
        return pixels
    }

    /** The frame just drawn, at [scale] of its size. Waits for the GPU. */
    fun snapshot(scale: Float): Bitmap {
        val target = GlTarget((width * scale).toInt(), (outputHeight * scale).toInt(), intArrayOf(GLES30.GL_RGBA8))
        target.bind()
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, 0)
        GLES30.glBlitFramebuffer(0, 0, surfaceWidth, surfaceHeight, 0, target.height, target.width, 0, GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_LINEAR)
        target.bind()
        val pixels = ByteBuffer.allocateDirect(target.width * target.height * 4).order(ByteOrder.nativeOrder())
        GLES30.glReadPixels(0, 0, target.width, target.height, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)
        val picture = Bitmap.createBitmap(target.width, target.height, Bitmap.Config.ARGB_8888).apply {
            copyPixelsFromBuffer(pixels)
            setHasAlpha(false)
        }
        target.release()
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        return picture
    }

    private fun fullscreen() = GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)

    private fun allocateTargets() {
        val cw = (width * CLOUD_SCALE).toInt()
        val ch = (height * CLOUD_SCALE).toInt()
        val formats = intArrayOf(GLES30.GL_RGBA16F, GLES30.GL_RGBA16F)
        cloudRaw = GlTarget(cw, ch, formats)
        cloudHistory = Array(2) { GlTarget(cw, ch, formats).also { target -> target.clear() } }
        shafts = GlTarget(width / 5, height / 5, intArrayOf(GLES30.GL_RGBA16F))
        hdr = GlTarget((width * sceneScale).toInt(), (height * sceneScale).toInt(), intArrayOf(GLES30.GL_RGBA16F), mipmapped = true)
    }

    /** Where letters stand in the scene it has to be as sharp as the picture itself. */
    private val sceneScale: Float get() = if (outputHeight > height) 1f else 0.80f

    private fun bakeNoise(size: Int, detail: Boolean): Int {
        val texture = IntArray(1)
        val framebuffer = IntArray(1)
        GLES30.glGenTextures(1, texture, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, texture[0])
        GLES30.glTexStorage3D(GLES30.GL_TEXTURE_3D, 1, GLES30.GL_RGBA8, size, size, size)
        textureParameters(GLES30.GL_TEXTURE_3D, GLES30.GL_LINEAR, GLES30.GL_REPEAT)
        val name = prepared?.name("noise", WeatherShaders.NOISE_FS, size, detail)
        name?.let { prepared?.read(it, size * size * size * 4) }?.let {
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 4)
            GLES30.glTexSubImage3D(GLES30.GL_TEXTURE_3D, 0, 0, 0, 0, size, size, size, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, it)
            return texture[0]
        }
        GLES30.glGenFramebuffers(1, framebuffer, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer[0])
        GLES30.glViewport(0, 0, size, size)
        GLES30.glBindVertexArray(emptyVao)
        GLES30.glDisable(GLES30.GL_BLEND)
        noiseProgram.use().f("uDetail", if (detail) 1f else 0f)
        for (z in 0 until size) {
            GLES30.glFramebufferTextureLayer(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, texture[0], 0, z)
            noiseProgram.f("uSlice", (z + 0.5f) / size)
            fullscreen()
        }
        if (name != null) newNoise += Triple(name, texture[0], size)
        GLES30.glDeleteFramebuffers(1, framebuffer, 0)
        return texture[0]
    }

    private fun uploadMoon(resources: Resources): Int {
        val texture = IntArray(1)
        val options = BitmapFactory.Options().apply { inScaled = false }
        val bitmap = BitmapFactory.decodeResource(resources, R.drawable.moon_near_side, options)
        GLES30.glGenTextures(1, texture, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture[0])
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        textureParameters(GLES30.GL_TEXTURE_2D, GLES30.GL_LINEAR_MIPMAP_LINEAR, GLES30.GL_CLAMP_TO_EDGE)
        bitmap.recycle()
        return texture[0]
    }

    /**
     * @param cloudParts frames over which one picture of the clouds is spread.
     * @param sceneEvery how often, in frames, the sky and the land are drawn; water and rain always are.
     */
    class Pace(val cloudParts: Int, val sceneEvery: Int)

    private companion object {
        /** At least two voxels for the smallest cell of each, or single voxels would show as blocks. */
        const val NOISE_SIZE = 128
        const val DETAIL_SIZE = 96
        const val TERRAIN_STRIP_ROWS = 40

        /** Height of the shoreline within the picture, measured from its lower edge. */
        const val SHORE = 0.215f
        /** Fewer would dissolve sooner, but show the grain of single unfinished frames. */
        const val RELIGHT_HISTORY_FRAMES = 9
        /** Until new clouds have lost their grain and the exposure has settled. */
        const val HOLD_FRAMES = 10

        /** Of a clear sky with a full moon. */
        const val NIGHT_LUMINANCE = 0.0100f
        const val TITLE_OUT_SECONDS = 0.07f
        const val TITLE_IN_SECONDS = LETTERS_GLOW_MS / 1000f
        const val TITLE_LIGHT = 2.6f
        const val TITLE_DARK = 0.010f

        /** Slightly slower than life, so the eye can follow single drops being pushed around. */
        const val PRECIPITATION_TIME_SCALE = 0.72f
        const val SHUTTER_SECONDS = 1f / 95f
        val NEUTRAL_GREY = floatArrayOf(0.935f, 1.0f, 1.055f)
        val FOG_GREY = floatArrayOf(0.99f, 1.0f, 0.99f)
        val BLUE_HOUR = floatArrayOf(0.62f, 0.94f, 1.50f)
        val MORNING_BLUE = floatArrayOf(0.74f, 1.00f, 1.62f)
        val EMBER = floatArrayOf(1.75f, 0.84f, 0.42f)
        val FLASH_COLOR = floatArrayOf(0.74f, 0.82f, 1.0f)
        val PACES = arrayOf(Pace(2, 2), Pace(3, 2), Pace(4, 3), Pace(6, 3), Pace(8, 4))

        /** Share of the picture's size, and steps through the deck. There is only the best: see [slowDown]. */
        const val CLOUD_SCALE = 0.50f
        const val CLOUD_STEPS = 44

        fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
        fun smooth(a: Float, b: Float, x: Float): Float {
            val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        fun halton(index: Int, base: Int): Float {
            var f = 1f
            var r = 0f
            var i = index
            while (i > 0) {
                f /= base
                r += f * (i % base)
                i /= base
            }
            return r
        }
    }
}
