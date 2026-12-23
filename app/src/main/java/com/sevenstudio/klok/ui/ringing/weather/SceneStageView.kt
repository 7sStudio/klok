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
    private val onBackdrop: (Bitmap) -> Unit,
    private val onUnavailable: () -> Unit,
    private val memory: StageMemory? = null,
    private val onRidge: (Bitmap) -> Unit = {},
) : TextureView(context), TextureView.SurfaceTextureListener {

    private var loop: RenderLoop? = null
    private var surface: Surface? = null
    private var scene: WeatherScene? = null
    private var title: Bitmap? = null
    private var titleIsDark = false
    private var titleIsAway = false
    private var paused = false
    private var floor: FloatArray? = null

    init {
        surfaceTextureListener = this
        isOpaque = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isClickable = false
        // How often the landscape changes says nothing about how smoothly the page has to move.
        requestedFrameRate = REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE
    }

    fun setScene(next: WeatherScene) {
        if (scene == next) return
        scene = next
        loop?.setScene(next)
    }

    /** @param away the letters are only out for a while; see [WeatherRenderer.setTitle]. */
    fun setTitle(mask: Bitmap?, dark: Boolean, away: Boolean = false) {
        val shown = mask.takeUnless { away }
        if (title === shown && titleIsDark == dark && titleIsAway == away) return
        title = shown
        titleIsDark = dark
        titleIsAway = away
        loop?.setTitle(shown, dark, away)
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
        applyPause()
    }

    /** The notification shade or another app is in front, and needs the GPU more. */
    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        applyPause()
    }

    private fun applyPause() {
        loop?.setPaused(paused || !hasWindowFocus())
    }

    /** See [RenderLoop.hold]. */
    fun hold() {
        loop?.hold()
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        // The scene is drawn a little smaller inside anyway; scaling it up is free while it is composed.
        val scaledWidth = (width * RESOLUTION).toInt()
        val scaledHeight = (height * RESOLUTION).toInt()
        texture.setDefaultBufferSize(scaledWidth, scaledHeight)
        val target = Surface(texture).also { surface = it }
        loop = RenderLoop(
            resources, target, scaledWidth, scaledHeight, reducedMotion,
            stage = RenderLoop.Stage(
                pictureHeight = ((pictureHeight ?: height) * RESOLUTION).toInt(),
                onReady = { post(onReady) },
                onBackdrop = { post { onBackdrop(it) } },
                onRidge = { post { onRidge(it) } },
                memory = memory,
                // Whenever the window comes back, TextureView resets this to its own size.
                onBeforeFrame = { runCatching { texture.setDefaultBufferSize(scaledWidth, scaledHeight) } },
            ),
        ) { post(onUnavailable) }.also { started ->
            started.setPaused(paused)
            floor?.let(started::setFloor)
            started.setTitle(title, titleIsDark, titleIsAway)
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

    private companion object {
        const val RESOLUTION = 0.8f
    }
}
