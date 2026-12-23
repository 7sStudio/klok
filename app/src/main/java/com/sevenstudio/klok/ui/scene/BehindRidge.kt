package com.sevenstudio.klok.ui.scene

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import kotlin.math.roundToInt

/**
 * Draws letters that stand, or are just landing, in the landscape although they are not part of it:
 * the mountains cover them exactly as they will once the landscape draws them itself. So there is no
 * moment at which a number jumps from in front of a mountain to behind it.
 */
internal class BehindRidge {
    private val cut = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
    private val place = RectF()

    /**
     * @param ridge see [SceneStageState.ridge].
     * @param strength 1 fully behind the land, 0 in front of it.
     * @param room what [draw] covers at most.
     * @param width size of the picture on screen, whose upper edge is at [top].
     */
    fun draw(
        canvas: Canvas, ridge: Bitmap?, strength: Float, room: RectF, width: Float, height: Float, top: Float,
        draw: Canvas.() -> Unit,
    ) {
        if (ridge == null || strength <= 0.004f) return canvas.draw()
        val layer = canvas.saveLayer(room, null)
        canvas.draw()
        cut.alpha = (strength.coerceAtMost(1f) * 255).roundToInt()
        place.set(0f, top, width, top + height)
        canvas.drawBitmap(ridge, null, place, cut)
        canvas.restoreToCount(layer)
    }
}
