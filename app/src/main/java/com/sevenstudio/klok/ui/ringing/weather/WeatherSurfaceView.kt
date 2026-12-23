package com.sevenstudio.klok.ui.ringing.weather

import android.content.Context
import android.view.SurfaceHolder
import android.view.SurfaceView

/**
 * Hosts [WeatherRenderer] on its own thread so a slow GPU can never delay the Snooze and Dismiss
 * controls drawn above it.
 */
internal class WeatherSurfaceView(
    context: Context,
    private val reducedMotion: Boolean,
    private val onUnavailable: () -> Unit,
) : SurfaceView(context), SurfaceHolder.Callback {

    private var loop: RenderLoop? = null
    private var scene: WeatherScene? = null

    init {
        holder.addCallback(this)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isClickable = false
    }

    fun setScene(next: WeatherScene) {
        if (scene == next) return
        scene = next
        loop?.setScene(next)
    }

    override fun surfaceCreated(holder: SurfaceHolder) = Unit

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        loop?.stop()
        loop = RenderLoop(resources, holder.surface, width, height, reducedMotion, Prepared.of(context)) { post(onUnavailable) }
            .also { started -> scene?.let(started::setScene) }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        loop?.stop()
        loop = null
    }
}
