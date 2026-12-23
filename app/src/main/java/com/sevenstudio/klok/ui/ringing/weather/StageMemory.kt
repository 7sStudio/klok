package com.sevenstudio.klok.ui.ringing.weather

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.sevenstudio.klok.BuildConfig
import java.io.File
import java.util.concurrent.Executors

/**
 * The landscape as it was last seen. Building it anew takes the GPU a moment at every start; until
 * then this picture stands in, and because the live one continues under the same stretch of sky,
 * the change goes unnoticed.
 */
internal class StageMemory(context: Context) {
    private val picture = File(context.cacheDir, "stage.webp")
    private val note = File(context.cacheDir, "stage.txt")
    private val paceNote = File(context.cacheDir, "stage-pace.txt")

    /** Describes what is on the stage; a picture of anything else would be a lie. */
    @Volatile
    var subject: String = ""

    /** Takes a few milliseconds of disk; not for the main thread. */
    fun recall(): Bitmap? = runCatching {
        if (lines().firstOrNull() == subject) BitmapFactory.decodeFile(picture.path) else null
    }.getOrNull()

    fun sky(): Pair<Float, Float>? = runCatching {
        val (kept, x, z) = lines()
        if (kept == subject) x.toFloat() to z.toFloat() else null
    }.getOrNull()

    /** Only takes the picture here; packing it would hold up the clouds for a moment everyone sees. */
    fun keep(renderer: WeatherRenderer) {
        val of = subject
        if (of.isEmpty()) return
        val shot = runCatching { renderer.snapshot(SCALE) }.getOrNull() ?: return
        val (x, z) = renderer.sky
        writer.execute {
            try {
                // The note goes first and comes back last, so it never describes a half-written picture.
                note.delete()
                picture.outputStream().use { shot.compress(Bitmap.CompressFormat.WEBP_LOSSY, 88, it) }
                note.writeText("$of\n$x\n$z")
            } catch (e: Exception) {
                Log.w("KlokWeather", "Landscape not kept", e)
            }
        }
    }

    /** The pace this phone could keep up with last time, or 0, the fastest, if that is not known (any more). */
    fun pace(): Int = runCatching {
        val (level, version, day) = paceNote.readText().split('\n').map(String::toLong)
        level.toInt().takeIf { version == BuildConfig.VERSION_CODE.toLong() && today() - day in 0 until TRY_AGAIN_DAYS }
    }.getOrNull() ?: 0

    fun keepPace(level: Int) {
        writer.execute { runCatching { paceNote.writeText("$level\n${BuildConfig.VERSION_CODE}\n${today()}") } }
    }

    private fun today() = System.currentTimeMillis() / 86_400_000L

    private fun lines() = note.readText().split('\n')

    private companion object {
        const val SCALE = 0.75f

        /** Perhaps the phone was only hot or busy that day. */
        const val TRY_AGAIN_DAYS = 7
        val writer = Executors.newSingleThreadExecutor { Thread(it, "KlokStageMemory").apply { priority = Thread.MIN_PRIORITY } }
    }
}
