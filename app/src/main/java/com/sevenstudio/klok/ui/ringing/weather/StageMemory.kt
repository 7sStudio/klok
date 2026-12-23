package com.sevenstudio.klok.ui.ringing.weather

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import java.io.File

/**
 * The landscape as it was last seen. Building it anew takes the GPU a moment at every start; until
 * then this picture stands in, and because the live one continues under the same stretch of sky,
 * the change goes unnoticed.
 */
internal class StageMemory(context: Context) {
    private val picture = File(context.cacheDir, "stage.webp")
    private val note = File(context.cacheDir, "stage.txt")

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

    fun keep(renderer: WeatherRenderer) {
        val of = subject
        try {
            val shot = renderer.snapshot(SCALE)
            val (x, z) = renderer.sky
            // The note goes first and comes back last, so it never describes a half-written picture.
            note.delete()
            picture.outputStream().use { shot.compress(Bitmap.CompressFormat.WEBP_LOSSY, 88, it) }
            note.writeText("$of\n$x\n$z")
        } catch (e: Exception) {
            Log.w("KlokWeather", "Landscape not kept", e)
        }
    }

    private fun lines() = note.readText().split('\n')

    private companion object {
        const val SCALE = 0.75f
    }
}
