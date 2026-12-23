package com.sevenstudio.klok.ui.ringing.weather

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView

/** Hosts the weather renderer inside a scrolling page, with letters standing in the landscape. */
internal class SceneStageView(
    context: Context,
    private val reducedMotion: Boolean,
    /** Height of the picture itself; a taller view shows it standing at a lake. */
    private val pictureHeight: Int?,
    private val onReady: () -> Unit,
    private val onUnavailable: () -> Unit,
) : TextureView(context), TextureView.SurfaceTextureListener {

    private var loop: RenderLoop? = null
    private var surface: Surface? = null
    private var scene: WeatherScene? = null
    private var title: Bitmap? = null
    private var titleIsDark = false
    private var paused = false
    private var floor: FloatArray? = null

    init {
        surfaceTextureListener = this
        isOpaque = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isClickable = false
    }

    fun setScene(next: WeatherScene) {
        if (scene == next) return
        scene = next
        loop?.setScene(next)
    }

    fun setTitle(mask: Bitmap?, dark: Boolean) {
        if (title === mask && titleIsDark == dark) return
        title = mask
        titleIsDark = dark
        loop?.setTitle(mask, dark)
    }

    fun setFloor(red: Float, green: Float, blue: Float) {
        val next = floatArrayOf(red, green, blue)
        if (floor.contentEquals(next)) return
        floor = next
        loop?.setFloor(next)
    }

    fun setPaused(value: Boolean) {
        if (paused == value) return
        paused = value
        loop?.setPaused(value)
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        val target = Surface(texture).also { surface = it }
        loop = RenderLoop(
            resources, target, width, height, reducedMotion,
            stage = RenderLoop.Stage(pictureHeight ?: height) { post(onReady) },
        ) { post(onUnavailable) }.also { started ->
            started.setPaused(paused)
            floor?.let(started::setFloor)
            started.setTitle(title, titleIsDark)
            scene?.let(started::setScene)
        }
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
        release()
        onSurfaceTextureAvailable(texture, width, height)
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        release()
        return true
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

    private fun release() {
        loop?.stop()
        loop = null
        surface?.release()
        surface = null
    }
}
