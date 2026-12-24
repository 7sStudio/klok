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
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** How long letters take to light up once they have come to rest, wherever that is. */
internal const val LETTERS_GLOW_MS = 55

/**
 * How long they take after a flight. The page's own light goes down meanwhile, and the longer that takes,
 * the less it matters that one of them is a few frames behind the other.
 */
internal const val LETTERS_LAND_MS = 260

/** How long one sky takes to give way to another. */
internal const val SKY_DISSOLVE_MS = 380

/**
 * Draws [Weather] with OpenGL ES 3. All calls must happen on the thread owning the current EGL context.
 *
 * What moves on screen must never wait for what is expensive to draw, so there are two kinds of work:
 *
 * - A **keyframe** is the costly part: volumetric clouds, light shafts, the lit land with its haze and
 *   fog, the stars. It is made strip by strip over many frames ([work]), however long that takes.
 * - A **frame** ([draw]) puts the last two keyframes together: clouds are carried on by the wind for
 *   each pixel, one keyframe fades into the next, and letters, rain, bloom, water and tone mapping are
 *   done afresh. It costs little and always the same.
 *
 * A slower phone gets fewer keyframes, never a lesser picture and never a slower one. A new sky is
 * nothing but a keyframe that differs more, and is made with priority.
 */
internal class WeatherRenderer(
    resources: Resources,
    private val width: Int,
    private val height: Int,
    /** Taller than [height] to continue the picture downwards as a lake. */
    private val outputHeight: Int = height,
    private val prepared: Prepared? = null,
    /** Whether landscapes of this size will be needed again. */
    private val keepsTerrain: Boolean = false,
) {

    private val aspect = width.toFloat() / height
    val camera = SkyCamera(width, height)
    private val tanX = camera.tanX.toFloat()
    private val tanY = camera.tanY.toFloat()

    private fun program(fragment: String, vertex: String = WeatherShaders.FULLSCREEN_VS) = GlProgram(vertex, fragment, prepared)
    private val noiseProgram = program(WeatherShaders.NOISE_FS)
    private val cloudProgram = program(WeatherShaders.CLOUD_FS)
    private val resolveProgram = program(WeatherShaders.RESOLVE_FS)
    private val shaftsProgram = program(WeatherShaders.SHAFTS_FS)
    private val terrainProgram = program(WeatherShaders.TERRAIN_FS)
    private val stillProgram = program(WeatherShaders.STILL_FS)
    private val frontProgram = program(WeatherShaders.FRONT_FS, WeatherShaders.FRONT_VS)
    private val landProgram = program(WeatherShaders.LAND_FS)
    private val shoreProgram = program(WeatherShaders.SHORE_FS)
    private val compositeProgram = program(WeatherShaders.COMPOSITE_FS)
    private val particleProgram = program(WeatherShaders.PARTICLE_FS, WeatherShaders.PARTICLE_VS)
    private val boltProgram = program(WeatherShaders.BOLT_FS, WeatherShaders.BOLT_VS)
    private val dropProgram = program(WeatherShaders.DROP_FS, WeatherShaders.DROP_VS)
    private val wipeProgram = program(WeatherShaders.WIPE_FS, WeatherShaders.DROP_VS)
    private val averageProgram = program(WeatherShaders.AVERAGE_FS)
    private val bloomProgram = program(WeatherShaders.BLOOM_FS)
    private val glareProgram = program(WeatherShaders.GLARE_FS, WeatherShaders.SCREEN_VS)
    private val ridgeProgram = program(WeatherShaders.RIDGE_FS)
    private val finalProgram = program(WeatherShaders.FINAL_FS, WeatherShaders.SCREEN_VS)
    private val lakeProgram = program(WeatherShaders.LAKE_FS, WeatherShaders.SCREEN_VS)
    private val blurProgram = program(WeatherShaders.BLUR_FS)

    /** For passes without vertices of their own. */
    val vao get() = emptyVao
    private val emptyVao = IntArray(1).also { GLES30.glGenVertexArrays(1, it, 0) }[0]
    private val newNoise = ArrayList<Triple<String, Int, Int>>()
    private val noise = bakeNoise(NOISE_SIZE, detail = false)
    private val detail = bakeNoise(DETAIL_SIZE, detail = true)
    private val moonMap = uploadMoon(resources)
    private val terrain = GlTarget(width, height, intArrayOf(GLES30.GL_RGBA16F, GLES30.GL_RGBA8)).also { it.clear() }
    private var terrainRows = 0
    private val land = GlTarget(width, height, intArrayOf(GLES30.GL_RG16F))
    private val shoreline = GlTarget(width, 1, intArrayOf(GLES30.GL_RG16F))
    private var landIsDrawn = false

    /** Where letters stand in the scene it has to be as sharp as the picture itself. */
    private val sceneScale = if (outputHeight > height) 1f else 0.80f
    private val sceneWidth = (width * sceneScale).toInt()
    private val sceneHeight = (height * sceneScale).toInt()
    private val cloudWidth = (width * CLOUD_SCALE * CLOUD_PAD).toInt()
    private val cloudHeight = (height * CLOUD_SCALE * CLOUD_PAD).toInt()

    private val cloudRaw = clouds()
    /** Takes turns with those of a keyframe when several pictures of the clouds go into it. */
    private var cloudSpare = clouds()
    private val hdr = GlTarget(sceneWidth, sceneHeight, intArrayOf(GLES30.GL_RGBA16F), mipmapped = true)
    /** Rain, snow and hail by themselves: they fall fast, while the sky behind them hardly changes. */
    private val inAir by lazy { GlTarget(sceneWidth, sceneHeight, intArrayOf(GLES30.GL_RGBA16F)) }
    private var airIsClear = true
    private val bloom = GlTarget(max(width / 10, 32), max(height / 10, 32), intArrayOf(GLES30.GL_RGBA16F))
    private val glare = GlTarget(max(width / 3, 32), max(height / 3, 32), intArrayOf(GLES30.GL_RGBA16F))
    private val probe = GlTarget(max(width / 4, 32), max(height / 4, 32), intArrayOf(GLES30.GL_RGBA16F), mipmapped = true)
    private val average = GlTarget(1, 1, intArrayOf(GLES30.GL_RGBA16F))
    private val meterFramebuffer = IntArray(1).also { GLES30.glGenFramebuffers(1, it, 0) }[0]
    private val meter = GlReader()

    private val beads = GlTarget(width / 2, height / 2, intArrayOf(GLES30.GL_RGBA8)).also { it.clear() }
    private val drops = GlTarget(width / 2, height / 2, intArrayOf(GLES30.GL_RGBA8)).also { it.clear() }
    private val boltInstances = GlInstances(intArrayOf(4, 3), Lightning.MAX_SEGMENTS)
    private val lightning = Lightning()

    val letters = Letters(prepared)

    private fun clouds() = GlTarget(cloudWidth, cloudHeight, intArrayOf(GLES30.GL_RGBA16F, GLES30.GL_RGBA16F)).also { it.clear() }

    // A different stretch of sky every time.
    private var windX = Random.nextFloat() * 60f
    private var windZ = Random.nextFloat() * 60f

    /** Which stretch of sky this is. Handing it on lets another renderer continue with the same clouds. */
    var sky: Pair<Float, Float>
        get() = windX to windZ
        set(value) {
            windX = value.first
            windZ = value.second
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

    // ------------------------------------------------------------------ keyframes

    /** The expensive part of the picture at one moment. */
    private inner class Keyframe {
        var clouds = clouds()
        val shafts = GlTarget(width / 5, height / 5, intArrayOf(GLES30.GL_RGBA16F))
        val front = GlTarget(sceneWidth, sceneHeight, intArrayOf(GLES30.GL_RGBA16F, GLES30.GL_RGBA8))
        val still = GlTarget(sceneWidth, sceneHeight, intArrayOf(GLES30.GL_RGBA16F))
        lateinit var weather: Weather
        var windX = 0f
        var windZ = 0f

        /** Pictures of the clouds that have gone into this one. */
        var samples = 0
    }

    /** A keyframe on its way. */
    private inner class Build(
        val key: Keyframe,
        /** What it continues, or null for a sky that has nothing to do with the last. */
        val from: Keyframe?,
        /** Pictures of the clouds to take. */
        val samples: Int,
    ) {
        val time = this@WeatherRenderer.time
        val jitter = keyframes % 64 * 0.61803399f % 1f
        var sample = 0
        var stage = 0
        var rows = 0f
        var isMeasured = false
        val isDone get() = stage > LAST_STAGE

        init {
            key.weather = wanted!!
            key.windX = windX
            key.windZ = windZ
            key.samples = 0
        }
    }

    private var keyframes = 0
    private val spares = ArrayList<Keyframe>()
    private var before: Keyframe? = null
    private var shown: Keyframe? = null
    private var build: Build? = null
    private var wanted: Weather? = null

    /** Whether [wanted] replaces what is shown as a whole, rather than growing out of it. */
    private var isFresh = false
    private var share = 1f
    private var shareSeconds = 1f

    /** The picture as it was when a new sky interrupted the arrival of the last one. */
    private var frozen: GlTarget? = null
    private var isFrozen = false
    private var frozenFinish: Weather.Finish? = null
    private var frozenLamp: Lamp? = null

    /** The weather that is on its way out. */
    private var leaving: Weather? = null

    private val skies = HashMap<Weather, Int>()

    private var time = 40f
    private var frame = 0

    /** Seconds the animation has been running, for everything that moves. */
    val clock get() = time

    /** One sky is giving way to another at this moment. */
    val isDissolving: Boolean get() = share < 1f && leaving != null

    /** Someone is waiting for a sky that is not there yet. */
    val isUrgent: Boolean get() = isFresh || shown == null

    val hasPicture: Boolean get() = shown != null

    /** How many pictures of the clouds are in the one that is shown: with few it is still a little rough. */
    val refinement: Int get() = shown?.samples ?: 0

    val weather: Weather? get() = shown?.weather

    /** @param fresh the new sky dissolves into view as a whole; otherwise it develops out of the present one. */
    fun show(next: Weather, fresh: Boolean) {
        val last = wanted
        if (last === next) return
        wanted = next
        if (next.brightness == 0f && !fresh) next.brightness = shown?.weather?.brightness ?: 0f
        isFresh = isFresh || fresh || shown == null
        if (next.scene.thunder > 0f && next.scene.thunder != last?.scene?.thunder) lightning.restart()
        // Whatever was being made shows a sky nobody wants any more.
        if (isFresh) {
            build?.let { spares += it.key }
            build = null
        }
    }

    /**
     * Does a part of the work on the next keyframe.
     *
     * @param part of a whole one.
     * @param seconds until the one after that can be there, for one to fade into the other just as slowly.
     */
    fun work(part: Float, seconds: Float) {
        val next = wanted ?: return
        prepareLand()
        val current = build ?: run {
            // As soon as a new sky has come in it is refined, all at once, for it had to be quick.
            val samples = if (shown == null) 4 else if (isFresh) FIRST_SAMPLES else if (shown!!.samples <= FIRST_SAMPLES) 5 else 1
            Build(spares.removeLastOrNull() ?: Keyframe(), if (isFresh) null else shown, samples).also {
                build = it
                keyframes++
                uploadSky(next)
            }
        }
        if (!current.isDone) advance(current, part * if (current.samples > 1 && !isFresh) 1.6f else 1f)
        if (!current.isDone) return
        val weather = current.key.weather
        if (weather.brightness == 0f && !current.isMeasured) {
            // It cannot be shown before it is known how bright it is.
            if (!meter.isBusy) measure(current.key)
            readMeter(weather, atOnce = true)
            current.isMeasured = weather.brightness > 0f
            if (!current.isMeasured) return
        }
        // Two keyframes of the same sky take turns; only a new sky may interrupt.
        if (!isFresh && share < 1f) return
        publish(current, seconds)
    }

    private fun publish(done: Build, seconds: Float) {
        val old = shown
        if (isFresh && old != null) {
            if (share < 1f) {
                freeze()
                // The lamp still looks through the clouds of the old one for a moment, so that goes to work last.
                spares.add(0, old)
                before?.let { spares += it }
                before = null
            } else {
                before?.let { spares += it }
                before = old
                isFrozen = false
            }
            leaving = old.weather
            shareSeconds = SKY_DISSOLVE_MS / 1000f
        } else {
            before?.let { spares += it }
            before = old
            isFrozen = false
            leaving = null
            shareSeconds = seconds
        }
        shown = done.key
        share = if (old == null) 1f else 0f
        build = null
        isFresh = isFresh && wanted !== done.key.weather
        skies.keys.filter { it !== wanted && it !== shown?.weather && it !== before?.weather }.forEach {
            GLES30.glDeleteTextures(1, intArrayOf(skies.remove(it)!!), 0)
        }
    }

    /** Fraction of a keyframe's work in each of its stages. */
    private fun advance(b: Build, part: Float) {
        var left = part
        while (left > 1e-4f && !b.isDone) {
            val effort = STAGE_EFFORT[b.stage]
            val from = b.rows
            val to = min(1f, from + left / effort)
            when (b.stage) {
                CLOUDS -> strip(cloudRaw, from, to, CLOUDLESS) { marchClouds(b) }
                RESOLVE -> resolve(b)
                FRONT -> strip(b.key.front, from, to) { drawFront(b) }
                STILL -> strip(b.key.still, from, to) { drawStill(b) }
            }
            left -= (to - from) * effort
            b.rows = to
            if (to >= 1f || b.stage == RESOLVE) {
                b.rows = 0f
                if (b.stage == RESOLVE && b.sample < b.samples) b.stage = CLOUDS else b.stage++
            }
        }
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
    }

    /** @param foot share of the rows, from below, that cost nothing and are done together with the first. */
    private inline fun strip(target: GlTarget, from: Float, to: Float, foot: Float = 0f, draw: () -> Unit) {
        val first = if (from <= 0f) 0 else ((foot + (1f - foot) * from) * target.height).toInt()
        val last = if (to >= 1f) target.height else ((foot + (1f - foot) * to) * target.height).toInt()
        if (last <= first) return
        GLES30.glBindVertexArray(emptyVao)
        GLES30.glDisable(GLES30.GL_BLEND)
        target.bind()
        GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
        GLES30.glScissor(0, first, target.width, last - first)
        draw()
    }

    private fun marchClouds(b: Build) {
        val w = b.key.weather
        val scene = w.scene
        val turn = cloudTurn + b.sample
        cloudProgram.use().apply {
            f("uTan", tanX, tanY)
            texture("uNoise", 0, noise, GLES30.GL_TEXTURE_3D)
            texture("uDetail", 1, detail, GLES30.GL_TEXTURE_3D)
            texture("uSky", 2, skies.getValue(w))
            texture("uTerrain", 3, terrain.textures[0])
            f("uLightDir", w.lightDir)
            f("uLightCol", w.cloudLight)
            // At twilight clouds are lit from the glowing horizon as much as from overhead.
            f("uAmbient", FloatArray(3) { lerp(w.ambient[it], w.ambient[it] * 0.85f + w.air.horizon[it] * 0.22f, w.twilight) })
            f("uTwilight", w.twilight)
            f("uNight", w.night)
            f("uGroundLight", FloatArray(3) { lerp(w.groundLight[it], w.cloudLight[it], w.overcast) * max(w.lightDir[1], 0.0).toFloat() * (0.08f + 0.35f * scene.snowCover) })
            f("uBolt", lightning.origin)
            f("uClosed", w.overcast)
            f("uCoverage", scene.coverage)
            f("uDensity", scene.cloudDensity)
            f("uStratus", scene.stratus)
            f("uBase", scene.cloudBaseKm)
            f("uTop", scene.cloudTopKm)
            f("uCirrus", scene.cirrus)
            f("uRolls", ((scene.thunder + 0.35f * scene.rain * (1f - scene.thunder)) * w.overcast + 0.7f * w.twilight * smooth(0.46f, 0.54f, scene.coverage)).coerceAtMost(1f))
            f("uHaze", 0.012f + 0.014f * scene.airHaze)
            f("uWind", b.key.windX, b.key.windZ)
            f("uJitter", (turn % 64) * 0.61803399f % 1f)
            f("uSubpixel", (halton(turn % 16 + 1, 2) - 0.5f) / cloudWidth, (halton(turn % 16 + 1, 3) - 0.5f) / cloudHeight)
            i("uSteps", CLOUD_STEPS)
        }
        fullscreen()
    }

    private var cloudTurn = 0

    /** Joins the new picture of the clouds with those before it, and finds the light shafts between them. */
    private fun resolve(b: Build) {
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glBindVertexArray(emptyVao)
        val key = b.key
        val isFirst = b.sample == 0
        val history = if (isFirst) b.from?.clouds else key.clouds
        // The light has changed a little: what was seen in the old one counts for less.
        val taken = if (isFirst) b.from?.let { if (it.weather === key.weather) it.samples else min(it.samples, RELIGHT_HISTORY) } ?: 0 else key.samples
        val target = if (isFirst) key.clouds else cloudSpare
        target.bind()
        resolveProgram.use().apply {
            f("uTan", tanX, tanY)
            texture("uCurrent", 0, cloudRaw.textures[0])
            texture("uCurrentAux", 1, cloudRaw.textures[1])
            texture("uHistory", 2, (history ?: cloudRaw).textures[0])
            texture("uHistoryAux", 3, (history ?: cloudRaw).textures[1])
            if (isFirst && b.from != null) f("uWindStep", key.windX - b.from.windX, key.windZ - b.from.windZ) else f("uWindStep", 0f, 0f)
            f("uBlend", if (history == null) 1f else max(1f / (taken + 1), 0.07f))
        }
        fullscreen()
        if (!isFirst) cloudSpare = key.clouds.also { key.clouds = target }
        key.samples = taken + 1
        b.sample++
        cloudTurn++
        if (b.sample < b.samples) return

        key.shafts.bind()
        shaftsProgram.use().apply {
            texture("uClouds", 0, key.clouds.textures[0])
            texture("uTerrain", 1, terrain.textures[0])
            f("uLightUv", key.weather.lightUv[0], key.weather.lightUv[1])
            f("uAspect", aspect)
            f("uJitter", b.jitter)
        }
        fullscreen()
    }

    private fun drawFront(b: Build) {
        val w = b.key.weather
        val scene = w.scene
        frontProgram.use().apply {
            f("uTan", tanX, tanY)
            texture("uSky", 0, skies.getValue(w))
            texture("uClouds", 1, b.key.clouds.textures[0])
            texture("uTerrain", 2, terrain.textures[0])
            texture("uMaterial", 3, terrain.textures[1])
            texture("uNoise", 4, noise, GLES30.GL_TEXTURE_3D)
            val isGrainy = scene.fog > 0f || w.morningMist > 0f
            texture("uBefore", 5, (b.from ?: b.key).front.textures[0].takeIf { b.from != null } ?: moonMap)
            f("uKeep", if (b.from != null && isGrainy) (1f - 1f / (b.from.samples + 1)).coerceAtMost(0.75f) else 0f)
            f("uJitter", b.jitter)
            f("uLightUv", w.lightUv[0], w.lightUv[1])
            f("uLightDir", w.lightDir)
            f("uLightCol", w.cloudLight)
            f("uGroundLightCol", w.groundLight)
            f("uAmbient", w.ambient)
            f("uHorizon", w.air.horizon)
            f("uOvercast", w.overcast)
            f("uFog", scene.fog)
            f("uGroundHaze", scene.groundHaze)
            f("uSnowCover", scene.snowCover)
            f("uWindMs", scene.windMs)
            f("uMist", w.morningMist)
            f("uTime", b.time)
            f("uLowClouds", w.lowClouds)
            f("uLowSun", w.lowSun)
            f("uThunder", scene.thunder)
            // Snow keeps the little light there is: on a winter night the ground is brighter than the sky.
            f("uSnowNight", 5f * w.night * smooth(0.5f, 1f, scene.snowCover))
            f("uFogWarm", smooth(0.3f, 0.7f, scene.fog) * w.lowSun * smooth(-4f, 0f, scene.sunElevationDeg))
            f("uDusk", w.dusk)
            f("uHazeDim", 1f - 0.24f * max(smooth(0.30f, 0.52f, scene.coverage), 1f - smooth(2f, 9f, scene.sunElevationDeg)) * (1f - smooth(0f, 0.6f, scene.fog)) * (1f - 0.75f * smooth(0.6f, 1f, scene.snowCover)))
        }
        fullscreen()
    }

    private fun drawStill(b: Build) {
        val w = b.key.weather
        val scene = w.scene
        stillProgram.use().apply {
            f("uTan", tanX, tanY)
            texture("uSky", 0, skies.getValue(w))
            texture("uMoonMap", 1, moonMap)
            texture("uNoise", 2, noise, GLES30.GL_TEXTURE_3D)
            f("uAmbient", w.ambient)
            f("uOvercast", w.overcast)
            f("uMoonDir", w.moonDir)
            f("uStars", 0.16f * (1f - smooth(-14f, -5f, scene.sunElevationDeg)))
            f("uMoon", if (scene.moonElevationDeg > 0f) 0.15f * w.night else 0f)
            scene.moon.let {
                // The Sun as seen from the Moon, in the frame of the lunar disc: x to its east, y to its north, z to us.
                val limb = Math.toRadians((it.brightLimbDeg - it.axisDeg).toDouble())
                val away = Math.toRadians(it.elongationDeg.toDouble())
                f("uMoonSun", floatArrayOf((-sin(limb) * sin(away)).toFloat(), (cos(limb) * sin(away)).toFloat(), -cos(away).toFloat()))
                val axis = Math.toRadians(it.axisDeg.toDouble())
                f("uMoonAxis", cos(axis).toFloat(), sin(axis).toFloat())
            }
            f("uTime", b.time)
        }
        fullscreen()
    }

    private fun uploadSky(w: Weather) {
        if (w in skies) return
        val texture = IntArray(1).also { GLES30.glGenTextures(1, it, 0) }[0]
        val air = w.air
        val buffer = floatBuffer(air.pixels.size).apply { put(air.pixels).flip() }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA16F, air.width, air.height, 0, GLES30.GL_RGBA, GLES30.GL_FLOAT, buffer)
        textureParameters(GLES30.GL_TEXTURE_2D, GLES30.GL_LINEAR, GLES30.GL_CLAMP_TO_EDGE)
        skies[w] = texture
    }

    /** What never changes about the land, once it is there. */
    private fun prepareLand() {
        if (landIsDrawn) return
        landIsDrawn = true
        GLES30.glBindVertexArray(emptyVao)
        GLES30.glDisable(GLES30.GL_BLEND)
        land.bind()
        landProgram.use().texture("uTerrain", 0, terrain.textures[0])
        fullscreen()
        shoreline.bind()
        shoreProgram.use().texture("uNoise", 0, noise, GLES30.GL_TEXTURE_3D)
        fullscreen()
    }

    // ------------------------------------------------------------------ eye adaptation

    private var metered: Weather? = null
    private var brightnessGoal = 0f

    /** Starts to find out how bright [key] is on average, without letters, which are no part of the landscape. */
    private fun measure(key: Keyframe) {
        GLES30.glBindVertexArray(emptyVao)
        GLES30.glDisable(GLES30.GL_BLEND)
        probe.bind()
        composite(null, key, 1f, exposed = false, lettered = false)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, probe.textures[0])
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        average.bind()
        averageProgram.use().texture("uScene", 0, probe.textures[0])
        fullscreen()
        meter.request(1, 1, GLES30.GL_FLOAT)
        metered = key.weather
    }

    private fun readMeter(of: Weather, atOnce: Boolean, wait: Boolean = false) {
        val pixel = meter.collect(wait) ?: return
        if (metered !== of) return
        val measured = pixel.getFloat(0) * 0.2126f + pixel.getFloat(4) * 0.7152f + pixel.getFloat(8) * 0.0722f
        if (measured.isNaN() || measured <= 0f) return
        brightnessGoal = of.adaptTo(measured)
        if (atOnce) of.brightness = brightnessGoal
    }

    // ------------------------------------------------------------------ frames

    /** For measurements only: told after each pass. */
    var onPass: ((String) -> Unit)? = null

    fun freezeLightning() = lightning.freezeAfterStrike()

    /** Puts everything on by [dt] seconds. 0 stands still, with all that was on its way arrived. */
    fun step(dt: Float) {
        time += dt
        val now = shown ?: return
        val eased = ease()
        val from = leaving?.scene ?: now.weather.scene
        // Wind a kilometre up is about twice the wind measured at ten metres. It comes in long, uneven
        // swells and veers a little, so clouds never slide by like a conveyor belt.
        val swell = 1f + 0.30f * sin(time * 0.061f) + 0.18f * sin(time * 0.147f + 1.7f)
        val step = (0.0012f + lerp(from.windMs, now.weather.scene.windMs, eased) * 0.0019f) * swell * dt
        windX += step
        windZ -= step * (0.35f + 0.16f * sin(time * 0.043f + 0.6f))

        share = if (dt <= 0f) 1f else (share + dt / shareSeconds).coerceAtMost(1f)
        if (share >= 1f && leaving != null) {
            leaving = null
            if (isFrozen) isFrozen = false
        }
        letters.step(dt, now.weather.night)
        val thunder = max(now.weather.scene.thunder, leaving?.scene?.thunder ?: 0f)
        if (dt > 0f && thunder > 0f) lightning.update(dt, thunder)

        if (build?.isDone != true) readMeter(now.weather, atOnce = now.weather.brightness == 0f)
        if (metered === now.weather && brightnessGoal > 0f && lightning.flash < 0.02f) {
            now.weather.brightness += (brightnessGoal - now.weather.brightness) * (1f - exp(-dt * 3f))
        }
        moveFalling(dt)
    }

    /** Asks how bright it is by now; the answer comes with one of the next frames. */
    fun checkBrightness() {
        val key = shown ?: return
        if (build?.isDone == true || meter.isBusy) return
        measure(key)
    }

    private fun ease() = if (leaving != null) smooth(0f, 1f, share) else share

    private fun flash(w: Weather) = if (w.scene.thunder > 0f) lightning.flash * (0.6f + 0.4f * w.scene.thunder) else 0f

    /**
     * Renders to the default framebuffer.
     *
     * @param fade overall opacity against black.
     * @param from first row, from below, that can be seen on screen.
     * @param saves may leave the sky as it was in the last frame while nothing quick happens in it. Clouds
     * drift by a twentieth of a pixel per frame, which nobody can see; water and beams of light go on.
     */
    fun draw(fade: Float = 1f, from: Int = 0, saves: Boolean = false) {
        val now = shown ?: return
        GLES30.glBindVertexArray(emptyVao)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glDisable(GLES30.GL_BLEND)
        val eased = ease()
        if (isLively() || !saves) drawPicture(now, eased)
        drawInTheAir(eased)
        val finish = finish(eased)
        val lamp = lamp(eased)
        // It sways and fades so slowly that a few times a second it is as good as always.
        if (lamp.strength > 0f && (frame++ % GLARE_EVERY == 0 || isDissolving)) {
            glare.bind()
            glareProgram.use().apply {
                seen(lamp)
                texture("uNoise", 0, noise, GLES30.GL_TEXTURE_3D)
                f("uTime", time)
            }
            fullscreen()
        }
        onPass?.invoke("glare")
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glClearColor(finish.floor[0] * fade, finish.floor[1] * fade, finish.floor[2] * fade, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        drawFinal(finish, lamp, fade, surfaceWidth, surfaceHeight, from)
        onPass?.invoke("land")
    }

    private fun drawPicture(now: Keyframe, eased: Float) {
        hdr.bind()
        composite(before, now, eased, exposed = true, lettered = true)
        onPass?.invoke("composite")
        drawBolt(eased)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, hdr.textures[0])
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        GLES30.glDisable(GLES30.GL_BLEND)
        bloom.bind()
        bloomProgram.use().texture("uScene", 0, hdr.textures[0])
        fullscreen()
        onPass?.invoke("mips+bloom")
    }

    private var wasLively = true

    /** Whether something in the picture changes too fast to leave out a frame, or did a moment ago. */
    private fun isLively(): Boolean {
        val last = wasLively
        wasLively = leaving != null || !letters.isStill || lightning.flash > 0f && shown!!.weather.scene.thunder > 0f
        return wasLively || last
    }

    private fun finish(eased: Float): Weather.Finish {
        val now = shown!!.weather
        if (leaving == null) return now.finish()
        return (frozenFinish.takeIf { isFrozen } ?: leaving!!.finish()).towards(now.finish(), eased)
    }

    /** Keeps the picture of this moment, half of one sky and half of another, for a third to dissolve out of. */
    private fun freeze() {
        val target = frozen ?: GlTarget(sceneWidth, sceneHeight, intArrayOf(GLES30.GL_RGBA16F)).also { frozen = it }
        val eased = ease()
        val finish = finish(eased)
        // It may be made of the last such picture.
        val into = if (isFrozen) GlTarget(sceneWidth, sceneHeight, intArrayOf(GLES30.GL_RGBA16F)) else target
        GLES30.glBindVertexArray(emptyVao)
        GLES30.glDisable(GLES30.GL_BLEND)
        into.bind()
        composite(before, shown!!, eased, exposed = true, lettered = false)
        if (into !== target) {
            target.release()
            frozen = into
        }
        frozenFinish = finish
        frozenLamp = lamp(eased)
        isFrozen = true
    }

    private fun composite(old: Keyframe?, now: Keyframe, eased: Float, exposed: Boolean, lettered: Boolean) {
        val fromFrozen = isFrozen && exposed && leaving != null
        val share = if (old == null && !fromFrozen) 1f else eased
        val other = old ?: now
        compositeProgram.use().apply {
            f("uTan", tanX, tanY)
            for ((i, key) in arrayOf(other, now).withIndex()) {
                val w = key.weather
                val e = if (exposed) w.exposure else 1f
                texture(STILL_NAMES[i], i, key.still.textures[0])
                texture(CLOUD_NAMES[i], 2 + i, key.clouds.textures[0])
                texture(AUX_NAMES[i], 4 + i, key.clouds.textures[1])
                texture(FRONT_NAMES[i], 6 + i, if (i == 0 && fromFrozen) frozen!!.textures[0] else key.front.textures[0])
                texture(SHAFT_NAMES[i], 8 + i, key.shafts.textures[0])
                texture(FLASH_NAMES[i], 10 + i, key.front.textures[1])
                f(DRIFT_NAMES[i], windX - key.windX, windZ - key.windZ)
                val sun = w.sunDir
                f(SUN_NAMES[i], floatArrayOf((sun[0] / sun[2]).toFloat(), (sun[1] / sun[2]).toFloat(), if (w.scene.sunElevationDeg > -1.2f) (1f - w.overcast) * sunShare(i, share, exposed) else 0f))
                GLES30.glUniform4f(at(LIGHT_NAMES[i]), w.cloudLight[0] * e, w.cloudLight[1] * e, w.cloudLight[2] * e, e)
                f(
                    SHAFT_GAIN_NAMES[i],
                    (if (w.scene.sunIsKeyLight) 0.017f else 0.0050f) * (1f + 0.5f * w.scene.airHaze) * (1f - 0.8f * w.overcast) *
                        (0.15f + 0.85f * smooth(0.18f, 0.42f, w.scene.coverage)),
                )
            }
            texture("uLand", 12, land.textures[0])
            texture("uNoise", 13, noise, GLES30.GL_TEXTURE_3D)
            f("uCloudTexel", 1f / cloudWidth, 1f / cloudHeight)
            f("uMix", share)
            f("uFrozen", if (fromFrozen) 1f else 0f)
            f("uDissolves", if (exposed && leaving != null) 1f else 0f)
            f("uTime", time)
            val end = if (exposed) finish(eased) else now.weather.finish()
            f("uWindMs", end.windMs)
            f("uRain", end.rain)
            f("uThunder", end.thunder)
            f("uRainWind", now.weather.falling?.windX ?: 0f)
            f("uVeil", end.veil, if (exposed) 1f else 1f / now.weather.exposure)
            val w = now.weather
            val flash = if (exposed) flash(w) * w.flashGain * w.exposure * share else 0f
            f("uFlashCol", FLASH_COLOR, flash)
            val stands = lettered && letters.texture != 0 && letters.strength > 0f
            texture("uTitle", 14, if (stands) letters.texture else moonMap)
            texture("uTitleBefore", 15, if (stands && letters.textureBefore != 0) letters.textureBefore else moonMap)
            f("uTitleInk", letters.ink)
            f("uTitleInkBefore", letters.inkBefore)
            f("uTitleShade", letters.shade)
            f("uTitleShadeBefore", letters.shadeBefore)
            GLES30.glUniform4f(
                at("uTitlePlace"), TITLE_FROM, TITLE_TO, if (stands) letters.strength else 0f,
                if (letters.textureBefore == 0) 1f else smooth(0f, 1f, letters.share),
            )
        }
        fullscreen()
    }

    /** The sun is so much brighter than all else that a tenth of it is still a sun: it has to go sooner and come later. */
    private fun sunShare(i: Int, share: Float, exposed: Boolean): Float {
        if (leaving == null || !exposed) return 1f
        val own = if (i == 0) 1f - share else share
        return own * own * own * own * own
    }

    /** Lightning, in front of the landscape and the letters in it. */
    private fun drawBolt(eased: Float) {
        val now = shown!!.weather
        // Colour is laid over, the note about clouds in the fourth channel stays.
        if (now.scene.thunder > 0f && lightning.hasBolt && lightning.channel > 0.004f) {
            boltProgram.use().apply {
                f("uReveal", lightning.reveal)
                f("uAspect", aspect)
                f("uColor", FLASH_COLOR)
                f("uGain", lightning.channel * max(now.brightness, 0.0015f) * (45f + 160f * now.night) * now.exposure * eased)
            }
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFuncSeparate(GLES30.GL_ONE, GLES30.GL_ONE, GLES30.GL_ZERO, GLES30.GL_ONE)
            boltInstances.draw(lightning.write(boltInstances.data))
        }
        GLES30.glBindVertexArray(emptyVao)
    }

    /** What falls, in front of it all. */
    private fun drawInTheAir(eased: Float) {
        airIsClear = inTheAir.isEmpty()
        if (airIsClear) return
        val now = shown!!.weather
        inAir.clear()
        val old = leaving
        if (old?.falling != null && old.falling !== now.falling) drawFalling(old, 1f - eased)
        if (now.falling != null) drawFalling(now, if (old?.falling === now.falling) 1f else eased)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glBindVertexArray(emptyVao)
        onPass?.invoke("in the air")
    }

    /**
     * Drops and flakes are moved [FALL_STEP] at a time, on another thread, and fly straight on in between:
     * ten thousand of them would take up much of a frame's time.
     */
    private inner class Falling(val of: Precipitation) {
        val instances = GlInstances(intArrayOf(4, 4), Precipitation.MAX)

        /** Seconds they have flown since they were last moved. */
        var ahead = 0f
        private var hasDrops = false
        private var next = move(0f)

        /** Works out where they will be [dt] later, for the moment that has come. */
        private fun move(dt: Float): Future<Int> = physics.submit<Int> {
            if (dt > 0f) of.step(dt)
            of.write(instances.data)
        }

        fun fly(dt: Float) {
            if (!hasDrops) {
                hasDrops = true
                instances.upload(next.get())
                next = move(FALL_STEP)
            }
            ahead += dt
            if (ahead >= FALL_STEP && next.isDone) {
                ahead -= FALL_STEP
                instances.upload(next.get())
                next = move(FALL_STEP)
            }
        }

        /** Waits, for the buffers are about to be gone. */
        fun release() {
            runCatching { next.get() }
            instances.release()
        }
    }

    private val inTheAir = ArrayList<Falling>()

    private fun moveFalling(dt: Float) {
        val now = shown!!.weather
        val wantedNow = listOfNotNull(now.falling, leaving?.falling).distinct()
        inTheAir.removeAll { gone -> (gone.of !in wantedNow).also { if (it) gone.release() } }
        for (each in wantedNow) {
            val falling = inTheAir.find { it.of === each } ?: Falling(each).also { inTheAir += it }
            falling.fly(min(dt, 0.05f) * PRECIPITATION_TIME_SCALE)
        }
        val glass = now.glass ?: leaving?.glass
        if (pane?.of !== glass) {
            pane?.release()
            pane = glass?.let(::Pane)
            // Not a drop of the last rain.
            beads.clear()
            drops.clear()
        }
        pane?.run(dt, now.scene.rain)
    }

    private var pane: Pane? = null

    /** The water on the pane. It runs on a thread of its own as well, always one frame ahead. */
    private inner class Pane(val of: GlassRain) {
        private val wipes = GlInstances(intArrayOf(4, 1), GlassRain.MAX_DROPS)
        private val fresh = GlInstances(intArrayOf(4, 1), GlassRain.MAX_BEADS_PER_FRAME)
        private val running = GlInstances(intArrayOf(4, 1), GlassRain.MAX_DROPS)
        private var owed = 0f
        private var isWet = false
        private var next = move(0f, 0f)

        private fun move(dt: Float, rain: Float): Future<IntArray> = water.submit<IntArray> {
            if (dt > 0f) of.step(dt, rain)
            intArrayOf(of.writeWipes(wipes.data), of.writeBeads(fresh.data), of.writeDrops(running.data))
        }

        fun run(dt: Float, rain: Float) {
            owed = min(owed + dt, 1f / 30f)
            // The first is worth waiting for: it brings all the water that was there before anyone looked.
            if (isWet && dt > 0f && !next.isDone) return
            isWet = true
            val (wiped, settled, all) = next.get()
            wipes.upload(wiped)
            fresh.upload(settled)
            running.upload(all)
            next = move(owed, rain)
            owed = 0f
            draw()
        }

        private fun draw() {
            beads.bind()
            GLES30.glEnable(GLES30.GL_BLEND)
            // Running drops wipe the pane, then fresh beads settle on it.
            GLES30.glBlendFunc(GLES30.GL_ZERO, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            wipeProgram.use().f("uPaneAspect", height.toFloat() / width)
            wipes.draw()
            GLES30.glBlendFuncSeparate(
                GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA, GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA,
            )
            dropProgram.use().f("uPaneAspect", height.toFloat() / width)
            fresh.draw()

            drops.clear()
            running.draw()
            GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glBindVertexArray(emptyVao)
        }

        fun release() {
            runCatching { next.get() }
            for (each in listOf(wipes, fresh, running)) each.release()
        }
    }

    private fun drawFalling(w: Weather, alpha: Float) {
        val falling = inTheAir.find { it.of === w.falling } ?: return
        val light = max(w.brightness, 0.0004f) * w.exposure
        val flash = flash(w)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        particleProgram.use().apply {
            f("uTan", tanX, tanY)
            f("uPixel", 2f * tanY / hdr.height)
            f("uShutter", SHUTTER_SECONDS)
            f("uAhead", falling.ahead)
            f("uAlpha", alpha)
            tint("uRain", 2.9f * light, flash)
            tint("uSnow", 4.0f * light, flash)
        }
        falling.instances.draw()
    }

    private fun GlProgram.tint(name: String, luminance: Float, flash: Float) {
        val lit = luminance * (1f + 2.2f * flash)
        f(name, floatArrayOf(lit * 0.95f, lit, lit * 1.06f))
    }

    /** The sun or the moon as a lamp shining into the lens. There is one at a time: the old one goes out before the new one lights up. */
    private class Lamp(val weather: Weather, val strength: Float, val old: GlTarget, val new: GlTarget, val share: Float)

    private fun lamp(eased: Float): Lamp {
        val now = shown!!
        fun strength(w: Weather) = if (w.scene.sunIsKeyLight && w.scene.sunElevationDeg > 0f) 1f - w.overcast else 0f
        val last = before
        if (leaving == null) return Lamp(now.weather, strength(now.weather), (last ?: now).clouds, now.clouds, eased)
        val ice = frozenLamp
        if (eased < 0.5f && isFrozen && ice != null) return Lamp(ice.weather, ice.strength * (1f - 2f * eased), ice.old, ice.new, ice.share)
        if (eased < 0.5f && last != null) return Lamp(last.weather, strength(last.weather) * (1f - 2f * eased), last.clouds, last.clouds, 1f)
        return Lamp(now.weather, strength(now.weather) * (2f * eased - 1f).coerceAtLeast(0f), now.clouds, now.clouds, 1f)
    }

    private fun GlProgram.seen(lamp: Lamp) {
        texture("uClouds0", 10, lamp.old.textures[0])
        texture("uClouds1", 11, lamp.new.textures[0])
        texture("uLand", 12, land.textures[0])
        f("uRes", width.toFloat(), height.toFloat())
        f("uLightUv", lamp.weather.lightUv[0], lamp.weather.lightUv[1])
        f("uFlare", lamp.strength)
        f("uMix", lamp.share)
    }

    private fun drawFinal(finish: Weather.Finish, lamp: Lamp, fade: Float, toWidth: Int, toHeight: Int, from: Int) {
        GLES30.glViewport(0, 0, toWidth, toHeight)
        val picture = if (outputHeight > height) height.toFloat() / outputHeight else 0f
        // Above this row there is no water, and below it hardly anything else.
        val shore = if (picture > 0f) ((1f - picture + (SHORE + 0.03f) * picture) * toHeight).toInt() else 0
        GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
        if (from < shore) {
            GLES30.glScissor(0, from, toWidth, shore - from)
            finalProgramWith(lakeProgram, finish, lamp, fade, picture)
            onPass?.invoke("lake")
        }
        GLES30.glScissor(0, shore, toWidth, toHeight - shore)
        finalProgramWith(finalProgram, finish, lamp, fade, picture)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
    }

    private fun finalProgramWith(program: GlProgram, end: Weather.Finish, lamp: Lamp, fade: Float, picture: Float) {
        program.use().apply {
            seen(lamp)
            texture("uScene", 0, hdr.textures[0])
            texture("uBeads", 1, beads.textures[0])
            texture("uDrops", 2, drops.textures[0])
            texture("uBloomMap", 3, bloom.textures[0])
            texture("uNoise", 4, noise, GLES30.GL_TEXTURE_3D)
            texture("uGlare", 5, glare.textures[0])
            texture("uShoreline", 6, shoreline.textures[0])
            texture("uInAir", 7, if (airIsClear) moonMap else inAir.textures[0])
            f("uFalls", if (airIsClear) 0f else 1f)
            f("uPicture", picture)
            f("uShore", SHORE)
            f("uMistCol", end.mist)
            f("uShoreMist", end.shoreMist)
            f("uRippleWind", end.windMs)
            f("uRainfall", end.rain)
            f("uFloor", end.floor)
            val blocks = letters.texture != 0 && letters.isDark
            f("uTitleBlocks", if (blocks) 0.88f * letters.strength else 0f)
            texture("uTitle", 8, if (letters.texture != 0) letters.texture else moonMap)
            f("uLightCol", lamp.weather.cloudLight, lamp.weather.exposure)
            f("uGlass", end.glass)
            f("uMoonlit", end.moonlit)
            f("uBloom", end.bloom)
            val scene = lamp.weather.scene
            f("uBeams", (0.06f + 0.94f * smooth(0.24f, 0.48f, scene.coverage) + 0.25f * lamp.weather.morningMist * smooth(2f, 8f, scene.sunElevationDeg)).coerceAtMost(1f))
            f("uFade", fade)
            f("uTime", time)
            f("uScrim", 1f - 0.55f * end.night)
            f("uNight", end.night)
            f("uDaylight", end.daylight)
            f("uPunch", end.punch)
        }
        fullscreen()
    }

    // ------------------------------------------------------------------ a small blurred copy

    private val copySharp by lazy { GlTarget(COPY_WIDTH * 2, COPY_WIDTH * 2 * outputHeight / width, intArrayOf(GLES30.GL_RGBA8)) }
    private val copySoft by lazy { Array(2) { GlTarget(COPY_WIDTH, COPY_WIDTH * outputHeight / width, intArrayOf(GLES30.GL_RGBA8)) } }
    private val copyReader = GlReader()

    /**
     * What frosted glass shows: the whole frame, far out of focus. A picture of some fifty by a hundred
     * and fifty pixels holds everything that is left of it. Call right after [draw].
     */
    fun requestCopy() {
        if (shown == null || copyReader.isBusy) return
        val eased = ease()
        copySharp.bind()
        drawFinal(finish(eased), lamp(eased), 1f, copySharp.width, copySharp.height, 0)
        var source = copySharp
        blurProgram.use()
        repeat(BLUR_PASSES * 2) {
            val target = copySoft[it % 2]
            target.bind()
            blurProgram.texture("uPictureSharp", 0, source.textures[0])
            if (it % 2 == 0) blurProgram.f("uStep", 1f / target.width, 0f) else blurProgram.f("uStep", 0f, 1f / target.height)
            fullscreen()
            source = target
        }
        copyReader.request(source.width, source.height, GLES30.GL_UNSIGNED_BYTE)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    /** What [requestCopy] asked for, a frame or two later. Null if nothing has arrived. */
    fun collectCopy(): Bitmap? = copyReader.collect()?.let { upright(it, copySoft[0].width, copySoft[0].height) }

    private val snapshotReader = GlReader()
    private var snapshotSize = 0 to 0

    /** Asks for the whole frame at [scale] of its size, for [collectSnapshot] to fetch some frames later. */
    fun requestSnapshot(scale: Float) {
        if (shown == null || snapshotReader.isBusy) return
        val eased = ease()
        val target = GlTarget((width * scale).toInt(), (outputHeight * scale).toInt(), intArrayOf(GLES30.GL_RGBA8))
        target.bind()
        drawFinal(finish(eased), lamp(eased), 1f, target.width, target.height, 0)
        snapshotSize = target.width to target.height
        snapshotReader.request(target.width, target.height, GLES30.GL_UNSIGNED_BYTE)
        target.release()
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    /** The pixels, for [upright] to make a picture of on another thread. */
    fun collectSnapshot(wait: Boolean = false): (() -> Bitmap)? {
        val (width, height) = snapshotSize
        return snapshotReader.collect(wait)?.let { pixels -> { upright(pixels, width, height) } }
    }

    /** OpenGL counts rows from below. */
    private fun upright(rgba: ByteBuffer, width: Int, height: Int): Bitmap {
        val row = width * 4
        val from = rgba.array()
        val flipped = ByteArray(row * height)
        for (y in 0 until height) System.arraycopy(from, y * row, flipped, (height - 1 - y) * row, row)
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            copyPixelsFromBuffer(ByteBuffer.wrap(flipped))
            setHasAlpha(false)
        }
    }

    /** Works until [weather] is there in full, however long that takes: for a single picture. */
    fun complete(weather: Weather, samples: Int = 14) {
        show(weather, fresh = true)
        var last = 0
        while (shown?.weather !== weather || refinement < samples) {
            work(1f, 0f)
            readMeter(weather, atOnce = weather.brightness == 0f, wait = weather.brightness == 0f)
            share = 1f
            if (shown?.weather === weather && refinement != last) {
                last = refinement
                time += 1f / 30f
            }
        }
        leaving = null
        before?.let { spares += it }
        before = null
    }

    private fun fullscreen() = GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)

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

    private companion object {
        /** At least two voxels for the smallest cell of each, or single voxels would show as blocks. */
        const val NOISE_SIZE = 128
        const val DETAIL_SIZE = 96
        const val TERRAIN_STRIP_ROWS = 40

        /** Height of the shoreline within the picture, measured from its lower edge. */
        const val SHORE = 0.215f

        /** Share of the picture's size, and steps through the deck. There is only the best. */
        const val CLOUD_SCALE = 0.50f
        const val CLOUD_STEPS = 44

        /** PAD in the shaders. */
        const val CLOUD_PAD = 1.04f

        /** Rows of the clouds, from below, that are hidden by land in any case. */
        const val CLOUDLESS = 0.27f

        /** Pictures of the clouds in a sky that somebody waits for. */
        const val FIRST_SAMPLES = 1

        /** Fewer would follow the light sooner, but show the grain of single pictures. */
        const val RELIGHT_HISTORY = 5

        const val CLOUDS = 0
        const val RESOLVE = 1
        const val FRONT = 2
        const val STILL = 3
        const val LAST_STAGE = STILL
        val STAGE_EFFORT = floatArrayOf(0.60f, 0.04f, 0.28f, 0.08f)

        /** Rows letters can be in, as shares of the picture's height from below. */
        const val TITLE_FROM = 0.25f
        const val TITLE_TO = 0.80f

        /** Slightly slower than life, so the eye can follow single drops being pushed around. */
        const val PRECIPITATION_TIME_SCALE = 0.72f
        const val FALL_STEP = 1f / 60f
        val physics: ExecutorService = Executors.newSingleThreadExecutor { Thread(it, "KlokDrops") }
        val water: ExecutorService = Executors.newSingleThreadExecutor { Thread(it, "KlokWater") }
        const val SHUTTER_SECONDS = 1f / 95f
        const val GLARE_EVERY = 4
        const val COPY_WIDTH = 54
        const val BLUR_PASSES = 2
        val FLASH_COLOR = floatArrayOf(0.74f, 0.82f, 1.0f)

        val STILL_NAMES = arrayOf("uStill0", "uStill1")
        val CLOUD_NAMES = arrayOf("uClouds0", "uClouds1")
        val AUX_NAMES = arrayOf("uAux0", "uAux1")
        val FRONT_NAMES = arrayOf("uFront0", "uFront1")
        val SHAFT_NAMES = arrayOf("uShafts0", "uShafts1")
        val FLASH_NAMES = arrayOf("uFlash0", "uFlash1")
        val DRIFT_NAMES = arrayOf("uDrift0", "uDrift1")
        val SUN_NAMES = arrayOf("uSun0", "uSun1")
        val LIGHT_NAMES = arrayOf("uLight0", "uLight1")
        val SHAFT_GAIN_NAMES = arrayOf("uShaftGain0", "uShaftGain1")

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
