package com.sevenstudio.klok.ui.scene

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.sevenstudio.klok.R
import com.sevenstudio.klok.ui.common.FormattedTimeParts

/**
 * A time drawn as the letters that stand in the landscape: a mask the size of the scene, plus where
 * each part ended up so that it can be touched.
 */
internal class TitleArt private constructor(
    val mask: Bitmap,
    val hour: RectF,
    val minute: RectF,
    val meridiem: RectF?,
) {
    companion object {
        /** Where the letters stand, as a fraction of the scene's height: their feet in the range. */
        const val BASELINE = 0.632f

        /**
         * @param tall height of the letters, if not the usual share of the picture.
         * @param centre where their middle stands, as a fraction of the width.
         * @param feet where they stand, as a fraction of the height.
         */
        fun draw(
            context: Context,
            time: FormattedTimeParts,
            width: Int,
            height: Int,
            tall: Float = height * 0.27f,
            centre: Float = 0.5f,
            feet: Float = BASELINE,
        ): TitleArt {
            val meridiem = time.meridiem?.lowercase()
            val mask = Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                typeface = context.resources.getFont(R.font.google_sans_flex)
                fontVariationSettings = "'wght' 650, 'ROND' 100, 'opsz' 144"
                fontFeatureSettings = "tnum"
                letterSpacing = -0.01f
                textSize = tall
            }
            // One size for every time of day, so the figures do not breathe while they are dragged.
            val widest = paint.measureText("00:00") + if (meridiem != null) paint.textSize * 0.34f else 0f
            paint.textSize *= minOf(1f, width * 0.88f / widest)
            val (hourText, minuteText) = time.clockText.split(':').let { it[0] to it[1] }
            val small = Paint(paint).apply {
                textSize = paint.textSize * 0.2f
                fontVariationSettings = "'wght' 600, 'ROND' 100"
                letterSpacing = 0f
            }
            val colon = paint.measureText(":")
            val hourWidth = paint.measureText(hourText)
            val minuteWidth = paint.measureText(minuteText)
            val gap = small.textSize * 0.3f
            val meridiemWidth = meridiem?.let { small.measureText(it) + gap } ?: 0f
            val left = width * centre - (hourWidth + colon + minuteWidth + meridiemWidth) / 2f
            val baseline = height * feet
            val top = baseline - paint.textSize * 0.82f
            val minuteLeft = left + hourWidth + colon
            with(Canvas(mask)) {
                drawText(hourText, left, baseline, paint)
                // Lifted so the two dots sit centred on the figures.
                drawText(":", left + hourWidth, baseline - paint.textSize * 0.075f, paint)
                drawText(minuteText, minuteLeft, baseline, paint)
                meridiem?.let { drawText(it, minuteLeft + minuteWidth + gap, top + small.textSize * 1.02f, small) }
            }
            return TitleArt(
                mask = mask,
                hour = RectF(left, top, left + hourWidth, baseline),
                minute = RectF(minuteLeft, top, minuteLeft + minuteWidth, baseline),
                meridiem = meridiem?.let {
                    RectF(minuteLeft + minuteWidth + gap, top, minuteLeft + minuteWidth + meridiemWidth, top + small.textSize * 1.2f)
                },
            )
        }
    }
}
