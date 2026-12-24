package com.sevenstudio.klok.ui.scene

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import com.sevenstudio.klok.R
import com.sevenstudio.klok.ui.common.FormattedTimeParts
import kotlin.math.roundToInt

/**
 * The letters that stand in the landscape, a time or a word: where each part of them is, so that it can
 * be touched or drawn by others, and [mask], a picture of them the size of the scene.
 */
internal class TitleArt private constructor(
    private val context: Context,
    /** Size of the scene. */
    val width: Int,
    val height: Int,
    /** What stands there, as one reads it. */
    val text: String,
    /** Left to right, without am or pm. */
    val pieces: List<Piece>,
    val hour: RectF,
    val minute: RectF,
    val meridiem: RectF?,
    private val suffixText: String?,
    /** Size of the lettering, for [figures]. */
    val textSize: Float,
) {
    /** [x] counts from the left edge of the first piece, [lift] upwards from the line they all stand on. */
    class Piece(val text: String, val x: Float, val lift: Float = 0f)

    /** Where the last piece ends, am and pm aside. */
    val right get() = if (minute.isEmpty) hour.right else minute.right

    /** Drawn when first asked for, which is better not done on the main thread. */
    val mask: Bitmap by lazy {
        Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8).also { mask ->
            val canvas = Canvas(mask)
            canvas.translate(hour.left, hour.bottom)
            canvas.drawPieces(pieces, figures(context, textSize))
            if (meridiem != null && suffixText != null) {
                val small = suffix(context, textSize)
                canvas.drawText(suffixText, meridiem.left - hour.left, meridiem.top + small.textSize * 1.02f - hour.bottom, small)
            }
        }
    }

    /**
     * The light around the letters, as a soft mask: three rings, one wider than the other, fitted to what
     * the landscape's own bloom makes of letters standing in it. So letters on their way there already
     * shine as they will on arrival. Small, as there is nothing sharp in it. Drawn [GLOW_SCALE] times
     * larger, it belongs [glowMargin] left of the letters and [GLOW_RISE] sizes above their feet.
     */
    val glow: Bitmap by lazy {
        val margin = glowMargin(textSize) / GLOW_SCALE
        val small = pieces.map { Piece(it.text, it.x / GLOW_SCALE, it.lift / GLOW_SCALE) }
        val pen = figures(context, textSize / GLOW_SCALE).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
        val wide = ((right - hour.left) / GLOW_SCALE + 2 * margin).toInt().coerceAtLeast(1)
        val tall = (pen.textSize * (GLOW_RISE + GLOW_FALL)).toInt().coerceAtLeast(1)
        Bitmap.createBitmap(wide, tall, Bitmap.Config.ALPHA_8).also { mask ->
            val canvas = Canvas(mask)
            canvas.translate(margin, pen.textSize * GLOW_RISE)
            for ((reach, share) in GLOW_RINGS) {
                // Android's blur radius for a given standard deviation.
                pen.maskFilter = BlurMaskFilter((pen.textSize * reach - 0.5f) / 0.57735f, BlurMaskFilter.Blur.NORMAL)
                pen.alpha = (255 * share).roundToInt()
                canvas.drawPieces(small, pen)
            }
        }
    }

    companion object {
        /** Where the letters stand, as a fraction of the scene's height: their feet in the range. */
        const val BASELINE = 0.632f

        /** Cutting a typeface out of the variable font takes about ten milliseconds, so each is made once. */
        @Volatile
        private var pens: Pair<Paint, Paint>? = null

        private fun pens(context: Context) = pens ?: synchronized(this) {
            pens ?: run {
                val font = context.applicationContext.resources.getFont(R.font.google_sans_flex)
                val large = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    typeface = font
                    fontVariationSettings = "'wght' 650, 'ROND' 100, 'opsz' 144"
                    fontFeatureSettings = "tnum"
                    letterSpacing = -0.01f
                }
                val small = Paint(large).apply {
                    fontVariationSettings = "'wght' 600, 'ROND' 100"
                    letterSpacing = 0f
                }
                (large to small).also { pens = it }
            }
        }

        /** Makes the pens before they are needed; for any thread. */
        fun prepare(context: Context) {
            pens(context).toList().forEach { Paint(it).apply { textSize = 300f }.measureText("0123456789:Offampm") }
        }

        /** The pen these letters are drawn with. */
        fun figures(context: Context, size: Float) = Paint(pens(context).first).apply { textSize = size }

        /** The pen for am and pm beside [figures] of that size. */
        fun suffix(context: Context, size: Float) = Paint(pens(context).second).apply { textSize = size * 0.2f }

        fun Canvas.drawPieces(pieces: List<Piece>, pen: Paint) {
            for (piece in pieces) drawText(piece.text, piece.x, -piece.lift, pen)
        }

        fun glowMargin(size: Float) = size * 0.48f
        const val GLOW_SCALE = 4f
        const val GLOW_RISE = 1.24f
        private const val GLOW_FALL = 0.48f

        /** Opacity of the light where [glow] is densest. */
        const val GLOW_STRENGTH = 0.50f

        /** Standard deviation, as a share of the lettering's size, and share of the light. */
        private val GLOW_RINGS = listOf(0.026f to 0.43f, 0.079f to 0.21f, 0.21f to 0.36f)

        /** The two dots stand a little higher, centred on the figures. */
        const val COLON_LIFT = 0.075f

        /**
         * @param tall height of the letters, if not the usual share of the picture.
         * @param centre where their middle stands, as a fraction of the width.
         * @param feet where they stand, as a fraction of the height.
         */
        fun of(
            context: Context,
            time: FormattedTimeParts,
            width: Int,
            height: Int,
            tall: Float = height * 0.27f,
            centre: Float = 0.5f,
            feet: Float = BASELINE,
        ): TitleArt {
            val meridiem = time.meridiem?.lowercase()
            val pen = figures(context, tall)
            // One size for every time of day, so the figures do not breathe while they are dragged.
            val widest = pen.measureText("00:00") + if (meridiem != null) pen.textSize * 0.34f else 0f
            pen.textSize *= minOf(1f, width * 0.88f / widest)
            val (hourText, minuteText) = time.clockText.split(':').let { it[0] to it[1] }
            val small = suffix(context, pen.textSize)
            val colon = pen.measureText(":")
            val hourWidth = pen.measureText(hourText)
            val minuteWidth = pen.measureText(minuteText)
            val gap = small.textSize * 0.3f
            val meridiemWidth = meridiem?.let { small.measureText(it) + gap } ?: 0f
            val left = width * centre - (hourWidth + colon + minuteWidth + meridiemWidth) / 2f
            val baseline = height * feet
            val top = baseline - pen.textSize * 0.82f
            val minuteLeft = left + hourWidth + colon
            return TitleArt(
                context, width, height, time.fullText,
                pieces = listOf(
                    Piece(hourText, 0f), Piece(":", hourWidth, pen.textSize * COLON_LIFT), Piece(minuteText, hourWidth + colon),
                ),
                hour = RectF(left, top, left + hourWidth, baseline),
                minute = RectF(minuteLeft, top, minuteLeft + minuteWidth, baseline),
                meridiem = meridiem?.let {
                    RectF(minuteLeft + minuteWidth + gap, top, minuteLeft + minuteWidth + meridiemWidth, top + small.textSize * 1.2f)
                },
                suffixText = meridiem,
                textSize = pen.textSize,
            )
        }

        /** A short word in the place of a time, as tall as one. */
        fun of(context: Context, word: String, width: Int, height: Int): TitleArt {
            val pen = figures(context, height * 0.27f)
            // As large as "00:00 am" would be, to be the same kind of thing.
            pen.textSize *= minOf(1f, width * 0.88f / (pen.measureText("00:00") + pen.textSize * 0.34f))
            val wide = pen.measureText(word)
            val left = (width - wide) / 2f
            val baseline = height * BASELINE
            return TitleArt(
                context, width, height, word, listOf(Piece(word, 0f)),
                hour = RectF(left, baseline - pen.textSize * 0.82f, left + wide, baseline),
                minute = RectF(), meridiem = null, suffixText = null, textSize = pen.textSize,
            )
        }
    }
}
