package com.sevenstudio.klok.ui.ringing.weather

import android.content.Context
import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.os.Handler
import android.os.HandlerThread
import android.os.PerformanceHintManager
import android.os.Process
import android.os.WorkDuration
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/**
 * Drives [WeatherRenderer] on its own thread, with a frame for every refresh of the display.
 *
 * Each frame does the small, constant job of showing the present moment, plus a strip of work on the
 * next keyframe. How thin the strips are depends on what this phone's GPU has time for ([Pace]), so a
 * slow one never shows in the motion.
 */
internal class RenderLoop(
    private val context: Context,
    private val surface: Surface,
    private val width: Int,
    private val height: Int,
    /** Refreshes per second to ask of the display. */
    private val refreshRate: Float,
    private val reducedMotion: Boolean,
    private val prepared: Prepared? = null,
    private val stage: Stage? = null,
    private val onFailure: () -> Unit,
) : Choreographer.VsyncCallback {

    private val thread = HandlerThread("KlokWeather", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val handler = Handler(thread.looper)

    @Volatile
    private var stopped = false

    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var renderer: WeatherRenderer? = null

    private val createdAt = System.nanoTime()

    /** For a landscape inside the app, with letters in it. The ringing screen has none, and fades in from black. */
    class Stage(
        /** The rest of the surface below it becomes water. */
        val pictureHeight: Int,
        val onReady: () -> Unit,
        /** A tiny blurred picture of the whole surface, now and then, for glass to show. */
        val onBackdrop: (Bitmap) -> Unit,
        /** Once, before [onReady]: see [WeatherRenderer.ridge]. */
        val onRidge: (Bitmap) -> Unit = {},
        /** The letters in the picture on screen have gone, begin to show, or stand there. */
        val onLetters: (LettersIn) -> Unit = {},
        val memory: StageMemory? = null,
        /** Whether another sky dissolves into view as a whole, rather than growing out of the present one. */
        val dissolves: Boolean = false,
    )

    /**
     * @param cycle frames over which a keyframe is made.
     * @param hurry the same for a sky that somebody waits for.
     * @param every how many refreshes of the display each frame stays. Always the same number, for one
     * that is now shorter, now longer is what the eye calls choppy.
     */
    private class Pace(val cycle: Int, val hurry: Int, val every: Int)

    init {
        handler.post {
            guarded {
                createEgl()
                runCatching { surface.setFrameRate(refreshRate, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT, Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS) }
                pace = (stage?.memory?.pace() ?: START_PACE).coerceIn(0, PACES.lastIndex)
                renderer = WeatherRenderer(context.resources, width, stage?.pictureHeight ?: height, height, prepared, keepsTerrain = true)
                    .also { if (it.loadTerrain()) shareRidge(it) }
                floor?.let { makeWeather() }
                tick()
            }
        }
    }

    // ------------------------------------------------------------------ what to show

    private var scene: WeatherScene? = null
    private var floor: FloatArray? = null
    private var weatherWanted = 0
    private var askedAt = 0L
    private var latest: Weather? = null

    /** Another sky, over a lake of this colour. The processor's part of it is done elsewhere, so nothing waits for that. */
    fun setScene(next: WeatherScene, ground: FloatArray = DARK_WATER) {
        handler.post {
            if (next == scene && ground.contentEquals(floor)) return@post
            scene = next
            floor = ground
            if (renderer != null) makeWeather()
            wake()
        }
    }

    private fun makeWeather() {
        val gl = renderer ?: return
        val next = scene ?: return
        val ground = floor ?: return
        val order = ++weatherWanted
        askedAt = System.nanoTime()
        val like = latest
        workshop.execute {
            val weather = Weather(next, gl.camera, (stage?.pictureHeight ?: height).toFloat() / width, ground, hasLetters = stage?.dissolves == true, like = like)
            handler.post {
                if (order != weatherWanted || stopped) return@post
                val before = latest
                latest = weather
                if (gl.weather == null) stage?.memory?.sky()?.let { gl.sky = it }
                Log.d(TAG, "Weather worked out in ${(System.nanoTime() - askedAt) / 1_000_000} ms")
                gl.show(weather, fresh = before == null || (stage?.dissolves != false && !next.resembles(before.scene)))
                restedAt = System.nanoTime() + REST_AFTER_NANOS
                stillDirty = true
                tick()
            }
        }
    }

    /** See [Letters.set]. */
    fun setTitle(art: (() -> Bitmap)?, dark: Boolean) {
        val key = art to dark
        // Until the new ones are drawn, letters that are out stay out: nobody wants to see the old ones once more.
        handler.post { lettersComing++ }
        lettering.execute {
            val mask = art?.invoke()
            handler.post {
                lettersComing--
                guarded { renderer?.apply { letters.set(mask, dark, vao) } ?: run { waitingTitle = mask to dark } }
                titleKey = key
                stillDirty = true
                wake()
            }
        }
    }

    private var waitingTitle: Pair<Bitmap?, Boolean>? = null
    private var titleKey: Any? = null
    private var lettersAway = false
    private var lettersLandGently = false
    private var lettersComing = 0

    private fun placeLetters(letters: Letters) {
        val waits = lettersComing > 0 && letters.isGone
        letters.setAway(lettersAway || waits, if (lettersLandGently) LETTERS_LAND_MS / 1000f else Letters.IN_SECONDS)
    }

    /**
     * Takes the letters out of the landscape, or puts them back; [Stage.onLetters] tells when that can be seen.
     *
     * @param gently they light up slowly, while someone else lets go of the same light.
     */
    fun setLettersAway(away: Boolean, gently: Boolean = false) {
        handler.post {
            lettersAway = away
            lettersLandGently = gently
            renderer?.letters?.let(::placeLetters)
            stillDirty = true
            wake()
        }
    }

    /** Rows at the lower end of the surface that nobody can see, being outside of the window. */
    @Volatile
    var hiddenRows = 0

    fun setPaused(value: Boolean) {
        handler.post {
            paused = value
            if (!value) wake()
        }
    }

    /** Someone is here: the landscape must be alive. */
    fun wake() {
        val now = System.nanoTime()
        if (now - wokenAt < 100_000_000L) return
        wokenAt = now
        handler.post {
            restedAt = System.nanoTime() + REST_AFTER_NANOS
            tick()
        }
    }

    @Volatile
    private var wokenAt = 0L
    private var paused = false
    private var restedAt = System.nanoTime() + REST_AFTER_NANOS

    // ------------------------------------------------------------------ the clock

    private var ticking = false
    private var lastFrameNanos = 0L
    private var periodNanos = (1e9f / refreshRate).toLong()
    private var frames = 0
    private var fade = 0f

    /** How fast time passes, 0..1: the landscape comes to rest and gets going again as gently as wind does. */
    private var flow = 1f
    private var ready = false
    private var lettersShown: LettersIn? = null
    private var stillDirty = true
    private var remembered: Any? = null
    private var isRemembering = false

    private fun tick() {
        if (ticking || paused || stopped || renderer == null) return
        ticking = true
        Choreographer.getInstance().postVsyncCallback(this)
    }

    override fun onVsync(data: Choreographer.FrameData) {
        ticking = false
        if (stopped || paused) {
            lastFrameNanos = 0L
            return
        }
        guarded { frame(data.frameTimeNanos) }
    }

    private fun frame(frameTimeNanos: Long) {
        val gl = renderer ?: return
        if (!gl.isReady) {
            // Strip by strip, so that the page gets the GPU in between, but as many as fit in a frame.
            val start = System.nanoTime()
            do {
                gl.bakeTerrainStrip()
                GLES30.glFinish()
            } while (!gl.isReady && System.nanoTime() - start < BAKE_NANOS)
            if (gl.isReady) shareRidge(gl)
            return tick()
        }
        waitingTitle?.let { (mask, dark) ->
            gl.letters.set(mask, dark, gl.vao)
            waitingTitle = null
        }
        placeLetters(gl.letters)
        val weather = latest ?: return
        if (reducedMotion) return drawStill(gl, weather)

        val pace = PACES[pace]
        val elapsed = frameTimeNanos - lastFrameNanos
        if (lastFrameNanos != 0L && elapsed < pace.every * periodNanos - periodNanos / 2) return tick()
        val dt = if (lastFrameNanos == 0L) 1f / refreshRate else (elapsed / 1e9f).coerceIn(0f, LONGEST_STEP)
        if (lastFrameNanos != 0L) watchTheDisplay(elapsed)
        lastFrameNanos = frameTimeNanos
        frames++
        val watched = frames % MEASURE_EVERY == 0 && !gl.isUrgent && !gl.isDissolving && !isRemembering
        if (watched) GLES30.glFinish()
        val start = System.nanoTime()

        val tired = stage != null && start > restedAt
        flow = (flow + (if (tired) -dt else dt) / REST_SECONDS).coerceIn(0f, 1f)
        gl.step(if (flow >= 1f) dt else dt * smooth(0f, 1f, flow))

        if (!gl.hasPicture) {
            // Nothing to be considerate of yet: the sooner the landscape stands, the better.
            gl.work(1f, 0f)
            if (!gl.hasPicture) return tick()
        }
        val hurries = gl.isUrgent
        // Every other frame may leave the sky as it was; the work goes there, so that all cost about the same.
        val alternates = pace.every == 1 && this.pace > 0
        val isLight = alternates && frames % 2 == 1
        if (hurries) gl.work(1f / pace.hurry, pace.seconds()) else if (!alternates || isLight) gl.work((if (alternates) 2f else 1f) / pace.cycle, pace.seconds())
        if (hurries && !gl.isUrgent) Log.d(TAG, "New sky begins to show after ${(System.nanoTime() - askedAt) / 1_000_000} ms")
        if (frames % METER_EVERY == 0) gl.checkBrightness()
        if (stage == null) fade = (fade + dt / FADE_IN_SECONDS).coerceAtMost(1f)
        // A buffer handed out before the window changed may still have another size; the picture fills it all the same.
        EGL14.eglQuerySurface(display, eglSurface, EGL14.EGL_WIDTH, surfaceSize, 0)
        EGL14.eglQuerySurface(display, eglSurface, EGL14.EGL_HEIGHT, surfaceSize, 1)
        gl.setSurfaceSize(surfaceSize[0], surfaceSize[1])
        gl.draw(if (stage == null) smooth(0f, 1f, fade) else 1f, hiddenRows.coerceIn(0, height / 2), saves = isLight)
        if (stage != null) offerCopies(gl)
        present(start, watched)
        announce(gl)
        if (stage == null || flow > 0f || gl.isUrgent || gl.isDissolving) tick() else lastFrameNanos = 0L
    }

    /** What the display really does may differ from what was asked of it, as when saving power. */
    private fun watchTheDisplay(elapsed: Long) {
        if (elapsed > (PACES[pace].every + 0.5f) * periodNanos) missed++
        val every = PACES[pace].every
        val period = elapsed / every
        if (period in 3_000_000L..25_000_000L) quickest = minOf(quickest, period)
        if (frames % 120 == 0) {
            if (quickest != Long.MAX_VALUE) periodNanos = quickest
            quickest = Long.MAX_VALUE
            Log.d(TAG, "Of 120 frames %d late; %.1f ms on the processor, %.1f on the GPU, of %.1f; pace %d".format(missed, cpuMs, spentMs, PACES[pace].every * periodNanos / 1e6f, pace))
            missed = 0
        }
    }

    private var quickest = Long.MAX_VALUE
    private var missed = 0
    private var cpuMs = 0f
    private val surfaceSize = IntArray(2)

    private fun announce(gl: WeatherRenderer) {
        if (!ready) {
            ready = true
            Log.d(TAG, "Landscape stands ${(System.nanoTime() - createdAt) / 1_000_000} ms after its surface")
            stage?.onReady?.invoke()
        }
        val now = when {
            gl.letters.isStanding -> LettersIn.PLACE
            gl.letters.isLit -> LettersIn.COMING
            gl.letters.isGone -> LettersIn.NOWHERE
            else -> lettersShown
        }
        if (now != null && now != lettersShown) {
            lettersShown = now
            stage?.onLetters?.invoke(now)
        }
    }

    private fun offerCopies(gl: WeatherRenderer) {
        gl.collectCopy()?.let { stage?.onBackdrop?.invoke(it) }
        // Behind frosted glass nothing can be seen to move, but a new sky has to arrive there as well.
        // It is far out of focus: a third of the frames are as good as all.
        if ((gl.isDissolving && frames % 3 == 0) || frames % COPY_EVERY == 0 || !ready) gl.requestCopy()

        // Once a scene has settled, keep it for the next start.
        val memory = stage?.memory ?: return
        gl.collectSnapshot()?.let {
            isRemembering = false
            memory.keep(it, gl.sky)
            gl.keepPrepared()
        }
        val subject = latest to titleKey
        if (ready && remembered != subject && gl.refinement >= SETTLED && !gl.isDissolving && gl.letters.isStanding && gl.letters.share >= 1f) {
            remembered = subject
            isRemembering = true
            gl.requestSnapshot(StageMemory.SCALE)
        }
    }

    /** Animations are switched off: one picture, as good as can be, until something else is to be shown. */
    private fun drawStill(gl: WeatherRenderer, weather: Weather) {
        if (!stillDirty) return
        stillDirty = false
        if (gl.weather !== weather) gl.complete(weather)
        gl.step(0f)
        gl.freezeLightning()
        gl.draw()
        if (stage != null) {
            gl.requestCopy()
            GLES30.glFinish()
            gl.collectCopy()?.let { stage.onBackdrop(it) }
        }
        EGL14.eglSwapBuffers(display, eglSurface)
        announce(gl)
    }

    private fun shareRidge(gl: WeatherRenderer) {
        val on = stage ?: return
        gl.ridge().let { ridge -> thread(name = "KlokRidge") { on.onRidge(ridge.toMask()) } }
    }

    // ------------------------------------------------------------------ keeping up

    /** How long a keyframe takes. */
    private fun Pace.seconds() = cycle * every * periodNanos / 1e9f

    private var pace = START_PACE
    private var strained = 0
    private var relaxed = 0
    private var timesEased = 0
    private var spentMs = 0f
    private var hints: PerformanceHintManager.Session? = null

    /**
     * Shows the frame. Now and then it is watched from beginning to end, with nothing else on the GPU, to
     * learn what it costs: the time until a frame is on screen says little, as several are on their way at once.
     */
    private fun present(start: Long, watched: Boolean) {
        val cpu = System.nanoTime() - start
        cpuMs += (cpu / 1e6f - cpuMs) * 0.05f
        if (watched) {
            GLES30.glFinish()
            // Processor and GPU work side by side, each on its own frame: what counts is who takes longer.
            val gpu = (System.nanoTime() - start - cpu) / 1e6f
            val cost = maxOf(gpu, cpu / 1e6f)
            spentMs = if (spentMs == 0f) cost else spentMs + (cost - spentMs) * 0.25f
            adjustPace(cost)
        }
        EGL14.eglSwapBuffers(display, eglSurface)
        hint(start, cpu)
    }

    private fun adjustPace(cost: Float) {
        val time = PACES[pace].every * periodNanos / 1e6f
        strained = if (cost > time * 0.85f) strained + 1 else 0
        relaxed = if (cost < time * 0.40f) relaxed + 1 else 0
        if (strained >= 4 && pace < PACES.lastIndex) changePace(pace + 1)
        // Perhaps it was only busy with something else; but not back and forth for ever.
        if (relaxed >= 40 && pace > 0 && timesEased < 3) {
            timesEased++
            changePace(pace - 1)
        }
    }

    private fun changePace(to: Int) {
        Log.i(TAG, "Pace $pace to $to (frame %.1f ms)".format(spentMs))
        pace = to
        strained = 0
        relaxed = 0
        spentMs = 0f
        stage?.memory?.keepPace(to)
    }

    /** Tells Android how much of its time a frame takes, so that processor and GPU run fast enough for it, and no faster. */
    private fun hint(start: Long, cpu: Long) {
        val session = hints ?: return
        runCatching {
            val gpu = (spentMs * 1e6f).toLong()
            session.reportActualWorkDuration(
                WorkDuration().apply {
                    setWorkPeriodStartTimestampNanos(start)
                    setActualCpuDurationNanos(cpu.coerceAtLeast(1L))
                    setActualGpuDurationNanos(gpu)
                    setActualTotalDurationNanos((cpu + gpu).coerceAtLeast(1L))
                },
            )
        }.onFailure { hints = null }
    }

    private fun openHints() {
        hints = runCatching {
            context.getSystemService(PerformanceHintManager::class.java)?.createHintSession(intArrayOf(Process.myTid()), periodNanos)
        }.getOrNull()
    }

    // ------------------------------------------------------------------ surface

    /** Blocks until the thread has let go of the surface, as SurfaceHolder requires. */
    fun stop() {
        stopped = true
        val done = CountDownLatch(1)
        handler.postAtFrontOfQueue {
            runCatching { Choreographer.getInstance().removeVsyncCallback(this) }
            destroyEgl()
            done.countDown()
        }
        done.await(2, TimeUnit.SECONDS)
        thread.quitSafely()
    }

    private inline fun guarded(block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            // The alarm must keep working on any GPU: fall back to the static sky.
            Log.e(TAG, "Weather renderer unavailable", t)
            stopped = true
            destroyEgl()
            onFailure()
        }
    }

    private fun createEgl() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize failed" }
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val attributes = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, 0x40, // EGL_OPENGL_ES3_BIT_KHR
            EGL14.EGL_NONE,
        )
        check(EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) && count[0] > 0) { "No ES3 config" }
        eglContext = EGL14.eglCreateContext(
            display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0,
        )
        check(eglContext != EGL14.EGL_NO_CONTEXT) { "eglCreateContext failed" }
        eglSurface = EGL14.eglCreateWindowSurface(display, configs[0], surface, intArrayOf(EGL14.EGL_NONE), 0)
        check(eglSurface != EGL14.EGL_NO_SURFACE) { "eglCreateWindowSurface failed" }
        check(EGL14.eglMakeCurrent(display, eglSurface, eglSurface, eglContext)) { "eglMakeCurrent failed" }
        openHints()
    }

    /** Destroying the context frees every texture, buffer and program it owns. */
    private fun destroyEgl() {
        renderer = null
        runCatching { hints?.close() }
        hints = null
        if (display == EGL14.EGL_NO_DISPLAY) return
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, eglSurface)
        if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, eglContext)
        EGL14.eglReleaseThread()
        display = EGL14.EGL_NO_DISPLAY
        eglSurface = EGL14.EGL_NO_SURFACE
        eglContext = EGL14.EGL_NO_CONTEXT
    }

    private companion object {
        const val TAG = "KlokWeather"
        const val BAKE_NANOS = 9_000_000L
        const val LONGEST_STEP = 0.05f
        const val FADE_IN_SECONDS = 0.8f
        const val MEASURE_EVERY = 31

        /** Frames between two looks at how bright the picture is, and between two copies for frosted glass. */
        const val METER_EVERY = 45
        const val COPY_EVERY = 30

        /** Pictures of the clouds after which nothing gets any finer. */
        const val SETTLED = 10
        const val REST_AFTER_NANOS = 180_000_000_000L
        const val REST_SECONDS = 2.5f
        val DARK_WATER = floatArrayOf(0.04f, 0.08f, 0.14f)

        /** From the quickest to one for a GPU that can hardly keep up. Never below 60 frames a second on a display with 120. */
        val PACES = listOf(
            Pace(cycle = 16, hurry = 3, every = 1), Pace(cycle = 28, hurry = 4, every = 1), Pace(cycle = 48, hurry = 5, every = 1),
            Pace(cycle = 80, hurry = 7, every = 1), Pace(cycle = 48, hurry = 4, every = 2), Pace(cycle = 120, hurry = 8, every = 2),
        )
        const val START_PACE = 2

        /** Letters are drawn here: they must not have to wait for a sky. */
        val lettering = Executors.newSingleThreadExecutor { Thread(it, "KlokLetters") }

        /** Skies are worked out here, one after the other. */
        val workshop = Executors.newSingleThreadExecutor { Thread(it, "KlokWorkshop") }
    }
}

/** How far the letters are in the picture on screen. */
internal enum class LettersIn { NOWHERE, COMING, PLACE }

/** The same sky to the eye, a few minutes or a refreshed forecast apart: it can change without anyone noticing. */
internal fun WeatherScene.resembles(other: WeatherScene): Boolean {
    fun near(a: Float, b: Float, by: Float) = kotlin.math.abs(a - b) <= by
    return near(sunElevationDeg, other.sunElevationDeg, 1.5f) && (moonElevationDeg > 0f) == (other.moonElevationDeg > 0f) &&
        near(coverage, other.coverage, 0.03f) && near(fog, other.fog, 0.05f) && near(rain, other.rain, 0.05f) &&
        near(snow, other.snow, 0.05f) && near(hail, other.hail, 0.05f) && near(thunder, other.thunder, 0.05f) &&
        near(snowCover, other.snowCover, 0.05f) && near(stratus, other.stratus, 0.05f)
}
