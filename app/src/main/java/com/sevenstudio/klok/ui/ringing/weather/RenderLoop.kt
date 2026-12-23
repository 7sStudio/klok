package com.sevenstudio.klok.ui.ringing.weather

import android.content.res.Resources
import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.max
import kotlin.math.min

/**
 * Drives [WeatherRenderer] on its own thread.
 *
 * By default scenes fade through black, as the ringing screen wants. A [Stage] never goes dark:
 * new scenes dissolve into the current one and letters can stand in the landscape.
 *
 * A stage shares the GPU with the page in front of it, and the page comes first. It runs at low
 * priority, spends at most a third of the time drawing whatever the GPU, and holds still while a
 * finger moves things ([hold]) or another window is in front ([setPaused]).
 */
internal class RenderLoop(
    private val resources: Resources,
    private val surface: Surface,
    private val width: Int,
    private val height: Int,
    private val reducedMotion: Boolean,
    private val prepared: Prepared? = null,
    private val stage: Stage? = null,
    private val onFailure: () -> Unit,
) : Choreographer.FrameCallback {

    private val thread = HandlerThread(
        "KlokWeather",
        if (stage == null) android.os.Process.THREAD_PRIORITY_DISPLAY else android.os.Process.THREAD_PRIORITY_DEFAULT,
    ).apply { start() }
    private val handler = Handler(thread.looper)

    @Volatile
    private var stopped = false

    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var renderer: WeatherRenderer? = null

    private var current: WeatherScene? = null
    private var pending: WeatherScene? = null
    private var lastFrameNanos = 0L
    private var time = START_TIME
    private var fade = 0f
    private var stillFrames = 0

    private val createdAt = System.nanoTime()
    private var framesMeasured = 0
    private var measureStart = 0L

    /**
     * @param pictureHeight the rest of the surface below it becomes water.
     * @param onBackdrop a tiny blurred picture of the whole surface, now and then, for glass to show.
     */
    class Stage(
        val pictureHeight: Int,
        val onReady: () -> Unit,
        val onBackdrop: (Bitmap) -> Unit,
        /** Once, before [onReady]: see [WeatherRenderer.ridge]. */
        val onRidge: (Bitmap) -> Unit = {},
        val memory: StageMemory? = null,
        /** Whether a new scene dissolves into view as a whole, rather than following every small step at once. */
        val dissolves: Boolean = false,
        /** The new picture is complete and begins to show. */
        val onDissolve: () -> Unit = {},
        /** Called on the render thread right before a frame is drawn. */
        val onBeforeFrame: () -> Unit = {},
    )

    private val surfaceSize = IntArray(2)
    private var paused = false
    private var ticking = false
    private var ready = false
    private var refineAt = 0L
    private var livelyUntil = 0L
    private var restAt = 0L

    init {
        handler.post {
            guarded {
                createEgl()
                // No Surface.setFrameRate here, however tempting: Android takes a request for 60 Hz as one for
                // the whole display, and everything a finger moves on the page would run at half its rate.
                renderer = WeatherRenderer(resources, width, stage?.pictureHeight ?: height, height, stage?.memory?.pace() ?: 0, prepared, keepsTerrain = true)
                    .also { if (it.loadTerrain()) stage?.let { on -> it.ridge().let { ridge -> thread(name = "KlokRidge") { on.onRidge(ridge.toMask()) } } } }
                if (stage != null) {
                    wake()
                } else {
                    pending?.let(::applyScene)
                    Choreographer.getInstance().postFrameCallback(this)
                }
            }
        }
    }

    /** What is set inside [block] shows in one and the same frame. */
    fun together(block: () -> Unit) {
        handler.post(block)
    }

    private inline fun onThread(crossinline block: () -> Unit) {
        if (Looper.myLooper() === thread.looper) block() else handler.post { block() }
    }

    fun setScene(scene: WeatherScene) = onThread {
        pending = scene
        if (stage != null) {
            changed = true
            wake()
        } else {
            if (reducedMotion && renderer != null) {
                guarded { applyScene(scene) }
                Choreographer.getInstance().removeFrameCallback(this)
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    /** See [WeatherRenderer.setTitle]. */
    fun setTitle(mask: Bitmap?, dark: Boolean, away: Boolean = false) {
        onThread {
            // Letters taken out by hand and put back are no new picture.
            if (mask !== titleKey && !away && !titleIsAway) titleIsNew = true
            pendingTitle = { it.setTitle(mask, dark, away) }
            titleKey = mask
            titleIsAway = away
            changed = true
            wake(atOnce = true)
        }
    }

    /** See [WeatherRenderer.floor]. */
    fun setFloor(color: FloatArray) = onThread {
        floor = color
        changed = true
        wake()
    }

    /** Someone is scrolling or touching the page: nothing moves here until shortly after they stop. */
    fun hold() {
        heldUntil = System.nanoTime() + HOLD_NANOS
    }

    @Volatile
    private var heldUntil = 0L

    fun setPaused(value: Boolean) {
        handler.post {
            paused = value
            if (!value) wake()
        }
    }

    private var floor: FloatArray? = null

    /** Something new has to be shown, even while [hold]ing. */
    private var changed = false
    private var ticks = 0
    private var titleKey: Any? = null
    private var titleIsNew = false
    private var titleIsAway = false
    private var remembered: Any? = null
    private var spentMs = 6f
    private var slowTicks = 0
    private var pendingTitle: ((WeatherRenderer) -> Unit)? = null

    /** Stage only: keep drawing for a while, and smoothly at first. */
    private fun wake(atOnce: Boolean = false) {
        val now = System.nanoTime()
        livelyUntil = now + LIVELY_NANOS
        restAt = now + REST_AFTER_NANOS
        if (ticking && (atOnce || now < heldUntil)) {
            // The next frame was put off, for the page or until the finger is gone, but this cannot wait.
            Choreographer.getInstance().removeFrameCallback(this)
            ticking = false
        }
        if (!ticking && !paused && !stopped && renderer != null) {
            lastFrameNanos = 0L
            stillFrames = min(stillFrames, SETTLE_FRAMES)
            requestStageFrame()
        }
    }

    private fun requestStageFrame(afterMs: Long = 0L) {
        ticking = true
        Choreographer.getInstance().postFrameCallbackDelayed(this, afterMs)
    }

    /** Blocks until the thread has let go of the surface, as SurfaceHolder requires. */
    fun stop() {
        stopped = true
        val done = CountDownLatch(1)
        handler.postAtFrontOfQueue {
            runCatching { Choreographer.getInstance().removeFrameCallback(this) }
            destroyEgl()
            done.countDown()
        }
        done.await(2, TimeUnit.SECONDS)
        thread.quitSafely()
    }

    private fun applyScene(scene: WeatherScene) {
        renderer?.setScene(scene)
        if (reducedMotion) renderer?.freezeLightning()
        current = scene
        pending = null
        stillFrames = 0
        fade = 0f
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (stopped) return
        if (stage != null) {
            ticking = false
            if (!paused) guarded { drawStage(frameTimeNanos) }
            return
        }
        guarded {
            val elapsed = frameTimeNanos - lastFrameNanos
            // A finger on the slider gets most of the GPU; rain can be a little less fluid for a second.
            val touched = System.nanoTime() - Finger.lastSeenNanos < TOUCH_NANOS
            val interval = if (touched) TOUCHED_FRAME_NANOS else max(MIN_FRAME_NANOS, (spentMs * 1.6e6f).toLong())
            if (lastFrameNanos != 0L && elapsed < interval && !reducedMotion) {
                Choreographer.getInstance().postFrameCallback(this)
                return@guarded
            }
            val gl = renderer
            if (gl != null && !gl.isReady) {
                gl.bakeTerrainStrip()
                Choreographer.getInstance().postFrameCallback(this)
                return@guarded
            }
            val dt = if (lastFrameNanos == 0L) 1f / 60f else min(elapsed / 1e9f, 0.09f)
            lastFrameNanos = frameTimeNanos
            if (reducedMotion) drawStill() else drawMoving(dt)
        }
    }

    private fun drawMoving(dt: Float) {
        val next = pending
        if (next != null && fade <= 0f) applyScene(next)
        if (current != null) {
            time += dt
            // Let exposure and cloud accumulation settle for a few frames before fading in.
            stillFrames++
            fade = when {
                pending != null -> (fade - dt / FADE_OUT_SECONDS).coerceAtLeast(0f)
                stillFrames < SETTLE_FRAMES -> 0f
                else -> (fade + dt / FADE_IN_SECONDS).coerceAtMost(1f)
            }
            val start = System.nanoTime()
            renderer?.draw(time, dt, fade * fade * (3f - 2f * fade), swift = fade < 1f)
            if (stillFrames == KEEP_AFTER_FRAMES) renderer?.keepPrepared()
            swapAndMeasure(start, counts = stillFrames != KEEP_AFTER_FRAMES)
            watchFrameRate()
        }
        Choreographer.getInstance().postFrameCallback(this)
    }

    /** Animations disabled: refine one still image, then stop using the GPU. */
    private fun drawStill() {
        if (current == null) return
        stillFrames++
        renderer?.draw(time, 0f, if (stillFrames < SETTLE_FRAMES) 0f else 1f)
        EGL14.eglSwapBuffers(display, eglSurface)
        if (stillFrames < STILL_FRAME_COUNT) Choreographer.getInstance().postFrameCallback(this)
    }

    private fun drawStage(frameTimeNanos: Long) {
        val gl = renderer ?: return
        val now = System.nanoTime()
        if (!gl.isReady) {
            // Strip by strip, so that the page gets the GPU in between, but as many as fit in a frame.
            do {
                gl.bakeTerrainStrip()
                GLES30.glFinish()
            } while (!gl.isReady && System.nanoTime() - now < BAKE_NANOS)
            if (gl.isReady) gl.ridge().let { ridge -> thread(name = "KlokRidge") { stage?.onRidge?.invoke(ridge.toMask()) } }
            return requestStageFrame()
        }
        if (now < heldUntil && !changed && ready && refineAt == 0L) {
            lastFrameNanos = 0L
            return requestStageFrame((heldUntil - now) / 1_000_000L + 1L)
        }
        val lively = now < livelyUntil
        val next = pending
        pending = null
        val newScene = next != null && next != current
        // One calm change instead of clouds, light and letters each finding their way before everyone's eyes.
        val dissolves = ready && !reducedMotion && stage?.dissolves == true && current != null && (newScene || titleIsNew)
        if (dissolves) gl.holdPicture(time)
        titleIsNew = false
        floor?.let { gl.floor = it }
        pendingTitle?.invoke(gl)
        pendingTitle = null
        if (next != null && newScene) {
            if (current == null) {
                stage?.memory?.sky()?.let { gl.sky = it }
                gl.setScene(next)
                stillFrames = 0
            } else if (dissolves) {
                gl.relight(next, fresh = true)
                refineAt = 0L
            } else {
                gl.relight(next, coarse = true)
                refineAt = now + REFINE_AFTER_NANOS
                stillFrames = SETTLE_FRAMES
            }
            if (reducedMotion) gl.freezeLightning()
            current = next
        } else if (refineAt != 0L && now > refineAt) {
            refineAt = 0L
            current?.let { gl.relight(it) }
        }
        if (current == null) return
        val dt = if (lastFrameNanos == 0L) 1f / 30f else min((frameTimeNanos - lastFrameNanos) / 1e9f, 0.08f)
        lastFrameNanos = frameTimeNanos
        if (!reducedMotion) time += dt
        val whole = lively || changed || ticks % gl.sceneEvery == 0
        changed = false
        ticks++
        stage?.onBeforeFrame?.invoke()
        // A buffer handed out before that may still have another size; the picture fills it all the same.
        EGL14.eglQuerySurface(display, eglSurface, EGL14.EGL_WIDTH, surfaceSize, 0)
        EGL14.eglQuerySurface(display, eglSurface, EGL14.EGL_HEIGHT, surfaceSize, 1)
        gl.setSurfaceSize(surfaceSize[0], surfaceSize[1])
        // Out of sight there is no need to wait for the screen between frames.
        val held = gl.isHolding
        var hidden = 0
        while (!reducedMotion && hidden < HIDDEN_FRAMES && (if (ready) gl.isHolding else true)) {
            gl.draw(time, dt, 1f)
            stillFrames++
            hidden++
        }
        gl.draw(time, if (reducedMotion) 0f else dt, 1f, whole, swift = !ready || gl.isDissolving)
        if (held && !gl.isHolding) stage?.onDissolve?.invoke()
        if (gl.isTitleFading || gl.isDissolving) changed = true
        // Fetched a few frames after it was asked for, when the GPU has long finished with it.
        val backdropEvery = if (lively) 2 else 4
        if (ticks % backdropEvery == 0) {
            gl.collectCopy()?.let { stage?.onBackdrop?.invoke(Backdrop.soften(it, gl.copyWidth, gl.copyHeight)) }
            gl.requestCopy()
        }
        // Once a scene has settled, keep it for the next start.
        val keeps = ready && !lively && refineAt == 0L && remembered != current to titleKey
        if (keeps) {
            remembered = current to titleKey
            stage?.memory?.keep(gl)
            gl.keepPrepared()
        }
        // Taking the picture is not what a frame usually costs.
        val cost = swapAndMeasure(now, counts = !keeps)
        stillFrames++
        if (!ready && stillFrames > SETTLE_FRAMES * 3) {
            ready = true
            Log.d(TAG, "Landscape stands ${(System.nanoTime() - createdAt) / 1_000_000} ms after its surface")
            stage?.onReady?.invoke()
        }
        // Nothing to be considerate of yet: the sooner the landscape stands, the better.
        if (!ready || gl.isHolding) return requestStageFrame()
        if (!lively) watchCost(gl)
        val resting = if (reducedMotion) stillFrames > STILL_FRAME_COUNT && refineAt == 0L else now > restAt
        if (resting) return
        val interval = max(if (lively) LIVELY_FRAME_MS else CALM_FRAME_MS, cost * (if (lively) 1.6f else 3f))
        requestStageFrame((interval - cost - 4f).toLong().coerceAtLeast(0L))
    }

    /** Shows the frame and waits for the GPU: this thread has nothing else to do, and so learns the real cost. */
    private fun swapAndMeasure(startNanos: Long, counts: Boolean = true): Float {
        val fence = GLES30.glFenceSync(GLES30.GL_SYNC_GPU_COMMANDS_COMPLETE, 0)
        EGL14.eglSwapBuffers(display, eglSurface)
        GLES30.glClientWaitSync(fence, GLES30.GL_SYNC_FLUSH_COMMANDS_BIT, 100_000_000L)
        GLES30.glDeleteSync(fence)
        val cost = (System.nanoTime() - startNanos) / 1e6f
        if (counts) spentMs += (cost - spentMs) * 0.1f
        return cost
    }

    /** Clouds that take more frames rather than a page that stutters; never a lesser picture. */
    private fun watchCost(gl: WeatherRenderer) {
        slowTicks = if (spentMs > COSTLY_MS) slowTicks + 1 else 0
        if (ticks % 300 == 0) Log.d(TAG, "Stage frame ${"%.1f".format(spentMs)} ms")
        if (slowTicks < 40) return
        slowTicks = 0
        if (gl.slowDown()) {
            Log.i(TAG, "Slowing the clouds down to pace ${gl.pace} (frame ${"%.1f".format(spentMs)} ms)")
            stage?.memory?.keepPace(gl.pace)
            changed = true
        }
    }

    private fun watchFrameRate(slowFrameMs: Double = SLOW_FRAME_MS) {
        val now = System.nanoTime()
        if (framesMeasured == 0) measureStart = now
        framesMeasured++
        if (framesMeasured < 90) return
        val averageMs = (now - measureStart) / 1e6 / (framesMeasured - 1)
        framesMeasured = 0
        Log.d(TAG, "Average frame ${"%.1f".format(averageMs)} ms")
        if (averageMs > slowFrameMs && renderer?.slowDown() == true) {
            Log.i(TAG, "Slowing the clouds down (average frame ${"%.1f".format(averageMs)} ms)")
        }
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
        val priorities = EGL14.eglQueryString(display, EGL14.EGL_EXTENSIONS).orEmpty().contains("EGL_IMG_context_priority")
        eglContext = EGL14.eglCreateContext(
            display, configs[0], EGL14.EGL_NO_CONTEXT,
            if (priorities) {
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL_CONTEXT_PRIORITY_LEVEL_IMG, EGL_CONTEXT_PRIORITY_LOW_IMG, EGL14.EGL_NONE)
            } else {
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
            },
            0,
        )
        check(eglContext != EGL14.EGL_NO_CONTEXT) { "eglCreateContext failed" }
        eglSurface = EGL14.eglCreateWindowSurface(display, configs[0], surface, intArrayOf(EGL14.EGL_NONE), 0)
        check(eglSurface != EGL14.EGL_NO_SURFACE) { "eglCreateWindowSurface failed" }
        check(EGL14.eglMakeCurrent(display, eglSurface, eglSurface, eglContext)) { "eglMakeCurrent failed" }
    }

    /** Destroying the context frees every texture, buffer and program it owns. */
    private fun destroyEgl() {
        renderer = null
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
        const val START_TIME = 40f
        const val BAKE_NANOS = 9_000_000L
        const val HIDDEN_FRAMES = 3

        /** Some seconds into ringing. */
        const val KEEP_AFTER_FRAMES = 200
        const val MIN_FRAME_NANOS = 14_000_000L
        const val SETTLE_FRAMES = 5
        const val STILL_FRAME_COUNT = 40
        const val FADE_IN_SECONDS = 0.8f
        const val FADE_OUT_SECONDS = 0.3f
        const val SLOW_FRAME_MS = 24.0

        const val EGL_CONTEXT_PRIORITY_LEVEL_IMG = 0x3100
        const val EGL_CONTEXT_PRIORITY_LOW_IMG = 0x3103

        const val CALM_FRAME_MS = 33.3f
        const val LIVELY_FRAME_MS = 16.6f

        /** More than this and the stage takes too much from the page it stands behind. */
        const val COSTLY_MS = 11f
        const val HOLD_NANOS = 220_000_000L
        const val TOUCH_NANOS = 250_000_000L
        const val TOUCHED_FRAME_NANOS = 60_000_000L
        const val LIVELY_NANOS = 1_500_000_000L
        const val REFINE_AFTER_NANOS = 160_000_000L
        const val REST_AFTER_NANOS = 180_000_000_000L
    }
}
