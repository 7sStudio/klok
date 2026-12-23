package com.sevenstudio.klok.ui.ringing.weather

import android.content.res.Resources
import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.min

/**
 * Drives [WeatherRenderer] on its own thread.
 *
 * By default scenes fade through black, as the ringing screen wants. A [Stage] never goes dark:
 * new scenes dissolve into the current one, letters can stand in the landscape, and the GPU rests
 * when nobody has touched it for a while.
 */
internal class RenderLoop(
    private val resources: Resources,
    private val surface: Surface,
    private val width: Int,
    private val height: Int,
    private val reducedMotion: Boolean,
    private val stage: Stage? = null,
    private val onFailure: () -> Unit,
) : Choreographer.FrameCallback {

    private val thread = HandlerThread("KlokWeather", android.os.Process.THREAD_PRIORITY_DISPLAY).apply { start() }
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

    private var framesMeasured = 0
    private var measureStart = 0L

    /** @param pictureHeight the rest of the surface below it becomes water. */
    class Stage(val pictureHeight: Int, val onReady: () -> Unit)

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
                // Weather is slow; 60 Hz looks fluid and keeps the phone cool on a 120 Hz panel.
                runCatching { surface.setFrameRate(60f, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT) }
                renderer = WeatherRenderer(resources, width, stage?.pictureHeight ?: height, height)
                if (stage != null) {
                    wake()
                } else {
                    pending?.let(::applyScene)
                    Choreographer.getInstance().postFrameCallback(this)
                }
            }
        }
    }

    fun setScene(scene: WeatherScene) {
        handler.post {
            pending = scene
            if (stage != null) {
                wake()
                return@post
            }
            if (reducedMotion && renderer != null) {
                guarded { applyScene(scene) }
                Choreographer.getInstance().removeFrameCallback(this)
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    /** See [WeatherRenderer.setTitle]. */
    fun setTitle(mask: Bitmap?, dark: Boolean) {
        handler.post {
            pendingTitle = { it.setTitle(mask, dark) }
            wake()
        }
    }

    /** See [WeatherRenderer.floor]. */
    fun setFloor(color: FloatArray) {
        handler.post {
            floor = color
            wake()
        }
    }

    fun setPaused(value: Boolean) {
        handler.post {
            paused = value
            if (!value) wake()
        }
    }

    private var floor: FloatArray? = null
    private var pendingTitle: ((WeatherRenderer) -> Unit)? = null

    /** Stage only: keep drawing for a while, and smoothly at first. */
    private fun wake() {
        val now = System.nanoTime()
        livelyUntil = now + LIVELY_NANOS
        restAt = now + REST_AFTER_NANOS
        if (!ticking && !paused && !stopped && renderer != null) {
            lastFrameNanos = 0L
            stillFrames = min(stillFrames, SETTLE_FRAMES)
            requestStageFrame()
        }
    }

    private fun requestStageFrame() {
        ticking = true
        Choreographer.getInstance().postFrameCallback(this)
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
            if (lastFrameNanos != 0L && elapsed < MIN_FRAME_NANOS && !reducedMotion) {
                Choreographer.getInstance().postFrameCallback(this)
                return@guarded
            }
            val gl = renderer
            if (gl != null && !gl.isReady) {
                gl.bakeTerrainStrip()
                Choreographer.getInstance().postFrameCallback(this)
                return@guarded
            }
            val dt = if (lastFrameNanos == 0L) 1f / 60f else min(elapsed / 1e9f, 0.05f)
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
            renderer?.draw(time, dt, fade * fade * (3f - 2f * fade))
            EGL14.eglSwapBuffers(display, eglSurface)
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
        val lively = now < livelyUntil
        val elapsed = frameTimeNanos - lastFrameNanos
        if (lastFrameNanos != 0L && elapsed < (if (lively) MIN_FRAME_NANOS else CALM_FRAME_NANOS)) {
            return requestStageFrame()
        }
        if (!gl.isReady) {
            gl.bakeTerrainStrip()
            return requestStageFrame()
        }
        floor?.let { gl.floor = it }
        pendingTitle?.invoke(gl)
        pendingTitle = null
        val next = pending
        pending = null
        if (next != null && next != current) {
            if (current == null) {
                gl.setScene(next)
                stillFrames = 0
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
        val dt = if (lastFrameNanos == 0L) 1f / 60f else min(elapsed / 1e9f, 0.05f)
        lastFrameNanos = frameTimeNanos
        if (!reducedMotion) time += dt
        gl.draw(time, if (reducedMotion) 0f else dt, 1f)
        EGL14.eglSwapBuffers(display, eglSurface)
        stillFrames++
        if (!ready && stillFrames > SETTLE_FRAMES * 2) {
            ready = true
            stage?.onReady?.invoke()
        }
        if (!lively) watchFrameRate(CALM_SLOW_FRAME_MS) else framesMeasured = 0
        val resting = if (reducedMotion) stillFrames > STILL_FRAME_COUNT && refineAt == 0L else now > restAt
        if (!resting) requestStageFrame()
    }

    private fun watchFrameRate(slowFrameMs: Double = SLOW_FRAME_MS) {
        val now = System.nanoTime()
        if (framesMeasured == 0) measureStart = now
        framesMeasured++
        if (framesMeasured < 90) return
        val averageMs = (now - measureStart) / 1e6 / (framesMeasured - 1)
        framesMeasured = 0
        Log.d(TAG, "Average frame ${"%.1f".format(averageMs)} ms")
        if (averageMs > slowFrameMs && renderer?.reduceQuality() == true) {
            Log.i(TAG, "Lowering weather quality (average frame ${"%.1f".format(averageMs)} ms)")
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
        eglContext = EGL14.eglCreateContext(
            display, configs[0], EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0,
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
        const val MIN_FRAME_NANOS = 14_000_000L
        const val SETTLE_FRAMES = 5
        const val STILL_FRAME_COUNT = 40
        const val FADE_IN_SECONDS = 0.8f
        const val FADE_OUT_SECONDS = 0.3f
        const val SLOW_FRAME_MS = 24.0

        const val CALM_FRAME_NANOS = 30_000_000L
        const val CALM_SLOW_FRAME_MS = 45.0
        const val LIVELY_NANOS = 1_500_000_000L
        const val REFINE_AFTER_NANOS = 160_000_000L
        const val REST_AFTER_NANOS = 90_000_000_000L
    }
}
