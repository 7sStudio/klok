package com.sevenstudio.klok.lab

import android.app.Activity
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES30
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.util.Log
import android.view.Choreographer
import android.view.SurfaceHolder
import android.view.SurfaceView

/**
 * How evenly this device shows frames that cost nothing: what no app can do better.
 * `adb shell am start -n com.sevenstudio.klok/.lab.FloorActivity`, then `adb logcat -s KlokBench`.
 */
class FloorActivity : Activity(), SurfaceHolder.Callback, Choreographer.FrameCallback {
    private val thread = HandlerThread("KlokFloor", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private var last = 0L
    private var frames = 0
    private var late = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // --ez like true: surfaces of the same number, size and place as those of the home screen, but nothing in them.
        val view = SurfaceView(this).also { it.holder.addCallback(this) }
        if (!intent.getBooleanExtra("like", false)) return setContentView(view)
        val screen = resources.displayMetrics
        val frame = android.widget.FrameLayout(this)
        frame.clipChildren = false
        frame.addView(view, android.widget.FrameLayout.LayoutParams(screen.widthPixels, (screen.heightPixels * 1.4f).toInt()))
        view.holder.setFixedSize((screen.widthPixels * 0.8f).toInt(), (screen.heightPixels * 1.12f).toInt())
        frame.addView(android.widget.TextView(this).apply { text = "Page"; textSize = 60f })
        setContentView(frame)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        Handler(thread.looper).post {
            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            EGL14.eglInitialize(display, IntArray(1), 0, IntArray(1), 0)
            val configs = arrayOfNulls<EGLConfig>(1)
            EGL14.eglChooseConfig(display, intArrayOf(EGL14.EGL_RENDERABLE_TYPE, 0x40, EGL14.EGL_RED_SIZE, 8, EGL14.EGL_NONE), 0, configs, 0, 1, IntArray(1), 0)
            val context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
            val surface = EGL14.eglCreateWindowSurface(display, configs[0], holder.surface, intArrayOf(EGL14.EGL_NONE), 0)
            EGL14.eglMakeCurrent(display, surface, surface, context)
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun doFrame(now: Long) {
        if (last != 0L && now - last > 12_500_000L) late++
        last = now
        GLES30.glClearColor(0.1f, 0.2f, (frames % 100) / 100f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        EGL14.eglSwapBuffers(EGL14.eglGetCurrentDisplay(), EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW))
        if (++frames % 240 == 0) {
            Log.i("KlokBench", "Of 240 empty frames $late late")
            late = 0
        }
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
    override fun surfaceDestroyed(holder: SurfaceHolder) {
        thread.quit()
    }
}
