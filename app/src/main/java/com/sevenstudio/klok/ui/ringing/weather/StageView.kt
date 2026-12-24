package com.sevenstudio.klok.ui.ringing.weather

import android.content.Context
import android.graphics.Bitmap
import android.view.SurfaceHolder
import android.view.SurfaceView

/**
 * Hosts the weather renderer, behind the window it belongs to.
 *
 * A surface of its own is what lets landscape and page run at the full rate of the display side by
 * side: the page is not drawn again because a cloud has moved, nor does a cloud wait for the page.
 *
 * @param pictureHeight height of the picture itself in a view that shows it standing at a lake. Null
 * where it fills the view.
 */
internal class StageView(
    context: Context,
    private val reducedMotion: Boolean,
    private val pictureHeight: Int?,
    private val callbacks: Callbacks?,
    private val memory: StageMemory? = null,
    private val onUnavailable: () -> Unit,
) : SurfaceView(context), SurfaceHolder.Callback {

    interface Callbacks {
        fun onReady() = Unit
        fun onBackdrop(picture: Bitmap) = Unit
        fun onRidge(mask: Bitmap) = Unit
        fun onLetters(now: LettersIn) = Unit
    }

    private var loop: RenderLoop? = null
    private var scene: WeatherScene? = null
    private var floor: FloatArray? = null
    private var title: (() -> Bitmap)? = null
    private var titleKey: Any? = null
    private var titleIsDark = false
    private var lettersAway = false
    private var paused = false
    private var hiddenPixels = 0f

    /** On the stage the picture is drawn a little smaller than the screen, which enlarges it for free. */
    private val resolution = if (pictureHeight != null) 0.8f else 1f

    init {
        holder.addCallback(this)
        // Coming back from another app the landscape is simply still there.
        setSurfaceLifecycle(SURFACE_LIFECYCLE_FOLLOWS_ATTACHMENT)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isClickable = false
    }

    /** @param ground colour of the lake where it is deep. */
    fun setScene(next: WeatherScene, ground: FloatArray? = null) {
        if (scene == next && floor.contentEquals(ground)) return
        scene = next
        floor = ground
        if (ground == null) loop?.setScene(next) else loop?.setScene(next, ground)
    }

    /** @param art draws the letters, white on nothing; called on another thread. The same [key] means the same letters. */
    fun setTitle(key: Any?, dark: Boolean, art: (() -> Bitmap)?) {
        if (titleKey == key && titleIsDark == dark) return
        titleKey = key
        titleIsDark = dark
        title = art
        loop?.setTitle(art, dark)
    }

    /** See [RenderLoop.setLettersAway]. */
    fun setLettersAway(away: Boolean, gently: Boolean = false) {
        if (lettersAway == away) return
        lettersAway = away
        loop?.setLettersAway(away, gently)
    }

    fun setPaused(value: Boolean) {
        if (paused == value) return
        paused = value
        loop?.setPaused(value || windowVisibility != VISIBLE)
    }

    /** Pixels at the lower end that are outside of the window. */
    fun setHidden(pixels: Float) {
        hiddenPixels = pixels
        loop?.hiddenRows = (pixels * resolution).toInt()
    }

    fun wake() {
        loop?.wake()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        loop?.setPaused(paused || visibility != VISIBLE)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        if (resolution < 1f && width > 0) holder.setFixedSize((width * resolution).toInt(), (height * resolution).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (resolution < 1f) holder.setFixedSize((w * resolution).toInt(), (h * resolution).toInt())
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        // Announced once more in its final size.
        if (resolution < 1f && width != (this.width * resolution).toInt()) return
        loop?.stop()
        val calls = callbacks
        loop = RenderLoop(
            context, holder.surface, width, height,
            refreshRate = display?.supportedRefreshRates?.maxOrNull() ?: 60f,
            reducedMotion, Prepared.of(context),
            stage = if (calls == null) null else RenderLoop.Stage(
                pictureHeight = ((pictureHeight ?: this.height) * resolution).toInt(),
                onReady = { post { calls.onReady() } },
                onBackdrop = { post { calls.onBackdrop(it) } },
                onRidge = { post { calls.onRidge(it) } },
                onLetters = { post { calls.onLetters(it) } },
                memory = memory,
                dissolves = pictureHeight != null,
            ),
        ) { post(onUnavailable) }.also { started ->
            started.setPaused(paused || windowVisibility != VISIBLE)
            started.hiddenRows = (hiddenPixels * resolution).toInt()
            started.setLettersAway(lettersAway)
            title?.let { started.setTitle(it, titleIsDark) }
            val ground = floor
            scene?.let { if (ground == null) started.setScene(it) else started.setScene(it, ground) }
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        loop?.stop()
        loop = null
    }
}
