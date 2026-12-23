package com.sevenstudio.klok.ui.ringing.weather

import android.content.Context
import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES30
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** One still of the landscape, drawn without a window: for places that cannot run the renderer. */
internal object ScenePicture {

    /** Blocks for about as long as the ringing screen takes to open. Null where OpenGL is unavailable. */
    @Synchronized
    fun draw(
        context: Context,
        scene: WeatherScene,
        width: Int,
        height: Int,
        title: Bitmap?,
        titleIsDark: Boolean,
    ): Bitmap? = try {
        offScreen(width, height) {
            val renderer = WeatherRenderer(context.resources, width, height, prepared = Prepared.of(context))
            while (!renderer.isReady) renderer.bakeTerrainStrip()
            renderer.setScene(scene)
            renderer.freezeLightning()
            // Clouds gather and the exposure settles on the landscape before the letters outshine it.
            repeat(FRAMES) {
                if (it == TITLE_FROM) renderer.setTitle(title, titleIsDark)
                renderer.draw(START_TIME + it * STEP, STEP, 1f)
            }
            read(width, height).also { renderer.keepPrepared() }
        }
    } catch (t: Throwable) {
        Log.w("KlokWeather", "No off-screen landscape", t)
        null
    }

    private fun read(width: Int, height: Int): Bitmap {
        val pixels = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder())
        GLES30.glPixelStorei(GLES30.GL_PACK_ALIGNMENT, 4)
        GLES30.glReadPixels(0, 0, width, height, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)
        check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "glReadPixels failed" }
        // OpenGL counts rows from the bottom.
        val row = width * 4
        val flipped = ByteBuffer.allocateDirect(row * height)
        val line = ByteArray(row)
        for (y in height - 1 downTo 0) {
            pixels.position(y * row)
            pixels.get(line)
            for (x in 3 until row step 4) line[x] = -1
            flipped.put(line)
        }
        flipped.rewind()
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(flipped) }
    }

    private inline fun <T> offScreen(width: Int, height: Int, block: () -> T): T {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize failed" }
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val attributes = intArrayOf(
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, 0x40, // EGL_OPENGL_ES3_BIT_KHR
            EGL14.EGL_NONE,
        )
        check(EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) && count[0] > 0) { "No ES3 config" }
        val glContext = EGL14.eglCreateContext(
            display, configs[0], EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0,
        )
        check(glContext != EGL14.EGL_NO_CONTEXT) { "eglCreateContext failed" }
        val surface = EGL14.eglCreatePbufferSurface(
            display, configs[0], intArrayOf(EGL14.EGL_WIDTH, width, EGL14.EGL_HEIGHT, height, EGL14.EGL_NONE), 0,
        )
        try {
            check(surface != EGL14.EGL_NO_SURFACE) { "eglCreatePbufferSurface failed" }
            check(EGL14.eglMakeCurrent(display, surface, surface, glContext)) { "eglMakeCurrent failed" }
            return block()
        } finally {
            // Destroying the context frees every texture, buffer and program it owns.
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
            EGL14.eglDestroyContext(display, glContext)
            EGL14.eglReleaseThread()
        }
    }

    private const val FRAMES = 40
    private const val TITLE_FROM = 26
    private const val STEP = 1f / 30f
    private const val START_TIME = 40f
}
