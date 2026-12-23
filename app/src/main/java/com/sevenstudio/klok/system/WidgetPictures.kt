package com.sevenstudio.klok.system

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.Shader
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.sevenstudio.klok.ui.common.FormattedTimeParts
import com.sevenstudio.klok.ui.ringing.weather.ScenePicture
import com.sevenstudio.klok.ui.ringing.weather.WeatherScene
import com.sevenstudio.klok.ui.scene.Morning
import com.sevenstudio.klok.ui.scene.SilhouetteInk
import com.sevenstudio.klok.ui.scene.SnowInk
import com.sevenstudio.klok.ui.scene.TitleArt
import com.sevenstudio.klok.ui.scene.skyColors
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A landscape of a certain size with a time standing in it. */
internal data class PictureOrder(
    val morning: Morning,
    val time: FormattedTimeParts?,
    val size: DpSize,
    /** The land goes on below the picture, in one colour. */
    val goesOn: Boolean = false,
    /** Whether anything is written on the land within the picture. */
    val hasWordsBelow: Boolean = true,
) {
    /** Low and wide: the time on the left, words beside it. */
    val isStrip: Boolean get() = size.isRow && size.width >= 220.dp
    val isTiny: Boolean get() = size.isRow && !isStrip
}

/**
 * The landscapes behind the next-alarm widget. Drawing the real one takes a moment, so a widget
 * starts with a painted sky and asks for the rest: see [missing].
 */
internal class WidgetPictures(
    private val context: Context,
    /** Wait for the real landscape instead of painting one meanwhile. */
    private val patient: Boolean = false,
) {
    private val wanted = LinkedHashSet<PictureOrder>()

    /** Pictures that were only painted so far. */
    val missing: List<PictureOrder> get() = wanted.toList()

    /** Never waits, unless told to be [patient]. */
    fun now(order: PictureOrder): Bitmap {
        val file = file(order)
        if (patient && !file.exists()) draw(order)
        val ready = if (file.exists()) runCatching { BitmapFactory.decodeFile(file.path) }.getOrNull() else null
        if (ready != null) return ready
        wanted += order
        return finish(order, null)
    }

    /** Draws [order] for good. False if this phone cannot, and the painted sky has to do. */
    fun draw(order: PictureOrder): Boolean {
        val file = file(order)
        if (file.exists()) return true
        val frame = Frame(order)
        val scene = ScenePicture.draw(
            context.resources, order.morning.scene.withoutGaps(), frame.width, frame.tall, frame.title(), order.morning.darkLetters,
        ) ?: return false
        val picture = finish(order, scene)
        file.parentFile?.mkdirs()
        val part = File(file.path + ".part")
        part.outputStream().use { picture.compress(Bitmap.CompressFormat.WEBP_LOSSY, 93, it) }
        part.renameTo(file)
        file.parentFile?.listFiles()?.sortedByDescending { it.lastModified() }?.drop(KEEP)?.forEach { it.delete() }
        return true
    }

    /** At this size a gap in a closed cloud deck looks like a stain. */
    private fun WeatherScene.withoutGaps() = if (coverage > 0.75f) copy(coverage = max(coverage, 0.98f)) else this

    private fun file(order: PictureOrder) =
        File(context.cacheDir, "widgets/$VERSION-${Integer.toHexString(order.hashCode())}-${Integer.toHexString(order.toString().hashCode())}.webp")

    /** The part of a taller landscape that a widget shows, so that wide ones do not flatten the mountains. */
    private inner class Frame(val order: PictureOrder) {
        private val density = context.resources.displayMetrics.density
        private val scale = min(density, MAX_PIXELS / max(order.size.width.value, order.size.height.value))
        val width = (order.size.width.value * scale).roundToInt().coerceAtLeast(64)
        val height = (order.size.height.value * scale).roundToInt().coerceAtLeast(48)
        val tall = max(if (order.size.isCell) (height * 1.35f).roundToInt() else height, (width * 0.75f).roundToInt())

        /** Leaves room for the words below the time. */
        val top: Int
            get() {
                val below = if (order.isStrip) height * 0.29f else if (order.isTiny) height * (if (order.size.isCell) 0.22f else 0.16f) else if (!order.hasWordsBelow) 40f * scale else if (order.goesOn) 78f * scale else 66f * scale
                return (tall * FEET - (height - below)).roundToInt().coerceIn(0, tall - height)
            }

        fun title(): Bitmap? = order.time?.let {
            val room = when {
                order.isStrip -> height * 0.62f
                order.isTiny -> height * 0.58f
                else -> min(tall * 0.27f, height * 0.42f)
            }
            // Beside the words a strip gives the time a little less than half the width.
            if (order.isStrip) {
                TitleArt.draw(context, it, width, tall, min(room, width * 0.155f), centre = 0.27f, feet = FEET).mask
            } else {
                TitleArt.draw(context, it, width, tall, room, feet = FEET).mask
            }
        }
    }

    private fun finish(order: PictureOrder, scene: Bitmap?): Bitmap {
        val frame = Frame(order)
        val out = Bitmap.createBitmap(frame.width, frame.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.translate(0f, -frame.top.toFloat())
        if (scene != null) {
            canvas.drawBitmap(scene, null, Rect(0, 0, frame.width, frame.tall), Paint(Paint.FILTER_BITMAP_FLAG))
        } else {
            paint(canvas, order, frame.width.toFloat(), frame.tall.toFloat(), frame.title())
        }
        if (order.morning.darkLetters && !order.isStrip) {
            // Haze behind the dark words at the top, which a deep blue sky would swallow.
            val haze = (frame.top + frame.height * 0.42f)
            canvas.drawRect(
                0f, frame.top.toFloat(), frame.width.toFloat(), haze,
                Paint().apply { shader = LinearGradient(0f, frame.top.toFloat(), 0f, haze, Color(0x73E8F1F8).toArgb(), Color(0x00E8F1F8).toArgb(), Shader.TileMode.CLAMP) },
            )
        }
        // The land darkens towards the viewer; words stand on it.
        val floor = order.morning.floor
        val from = frame.tall * 0.62f
        val to = (frame.top + frame.height).toFloat()
        canvas.drawRect(
            0f, from, frame.width.toFloat(), to,
            Paint().apply { shader = LinearGradient(0f, from, 0f, to, floor.copy(alpha = 0f).toArgb(), floor.copy(alpha = if (order.goesOn) 1f else 0.82f).toArgb(), Shader.TileMode.CLAMP) },
        )
        return out
    }

    private fun paint(canvas: Canvas, order: PictureOrder, width: Float, tall: Float, title: Bitmap?) {
        val scene = order.morning.scene
        val sky = skyColors(scene.sunElevationDeg, scene.coverage)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        fill.shader = LinearGradient(0f, 0f, 0f, tall * 0.72f, sky.map { it.toArgb() }.toIntArray(), null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width, tall, fill)
        if (title != null) {
            val ink = if (order.morning.darkLetters) SilhouetteInk else SnowInk
            canvas.drawBitmap(title, 0f, 0f, Paint().apply { colorFilter = PorterDuffColorFilter(ink.toArgb(), PorterDuff.Mode.SRC_IN); color = ink.toArgb() })
        }
        val low = sky[1]
        fun shade(k: Float) = Color(low.red * k, low.green * k, (low.blue * k * 1.05f).coerceAtMost(1f)).toArgb()
        fill.shader = null
        fill.color = shade(0.62f)
        val ridge = Path().apply {
            moveTo(0f, tall)
            for ((x, y) in RIDGE) lineTo(width * x, tall * y)
            lineTo(width, tall)
            close()
        }
        canvas.drawPath(ridge, fill)
        fill.color = shade(0.38f)
        canvas.drawRect(0f, tall * 0.705f, width, tall, fill)
    }

    private companion object {
        const val VERSION = 8

        /** Small figures would drown in the range at the height where the app's large ones stand. */
        const val FEET = 0.595f
        const val KEEP = 10
        const val MAX_PIXELS = 1200f
        val RIDGE = listOf(
            0f to 0.60f, 0.09f to 0.585f, 0.16f to 0.64f, 0.28f to 0.63f, 0.45f to 0.685f, 0.6f to 0.70f, 0.72f to 0.68f, 0.84f to 0.655f, 1f to 0.61f,
        )
    }
}
