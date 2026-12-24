package com.sevenstudio.klok.lab

import android.app.Activity
import android.graphics.Bitmap
import android.opengl.GLES30
import android.os.Bundle
import android.util.Log
import com.sevenstudio.klok.model.WeatherCondition
import com.sevenstudio.klok.ui.ringing.weather.Prepared
import com.sevenstudio.klok.ui.ringing.weather.ScenePicture
import com.sevenstudio.klok.ui.ringing.weather.Weather
import com.sevenstudio.klok.ui.ringing.weather.WeatherRenderer
import com.sevenstudio.klok.ui.ringing.weather.WeatherScene
import com.sevenstudio.klok.ui.common.FormattedTimeParts
import com.sevenstudio.klok.ui.scene.TitleArt
import java.io.File
import kotlin.concurrent.thread

/**
 * What each pass of the renderer costs the GPU, off screen, at the size of the home screen's stage:
 * `adb shell am start -n com.sevenstudio.klok/.lab.BenchActivity`, then `adb logcat -s KlokBench`.
 */
class BenchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        thread(name = "KlokBench") {
            if (intent.getBooleanExtra("fonts", false)) {
                fonts()
            } else if (intent.getBooleanExtra("motion", false)) {
                motion()
            } else if (intent.getBooleanExtra("pictures", false)) {
                for (case in PICTURES) picture(case.first, case.second)
            } else {
                for ((condition, sun) in CASES) run(condition, sun)
            }
            Log.i("KlokBench", "done")
        }
    }

    private fun run(condition: WeatherCondition, sun: Float) {
        ScenePicture.offScreen(WIDTH, OUTPUT) {
            val renderer = WeatherRenderer(resources, WIDTH, PICTURE, OUTPUT, prepared = Prepared.of(this))
            if (!renderer.loadTerrain()) while (!renderer.isReady) renderer.bakeTerrainStrip()
            fun made(c: WeatherCondition, s: Float) = Weather(WeatherScene.forCondition(c, s), renderer.camera, PICTURE.toFloat() / WIDTH, FLOOR, hasLetters = true)
            // The second time, as the first includes waking up the code.
            made(condition, sun)
            var t0 = System.nanoTime()
            val weather = made(condition, sun)
            val made = (System.nanoTime() - t0) / 1e6
            renderer.complete(weather)
            renderer.letters.set(letters(), sun > 5.5f, renderer.vao)
            renderer.letters.setAway(false)
            repeat(20) { renderer.step(1 / 60f); renderer.draw(from = HIDDEN) }
            GLES30.glFinish()
            val sums = LinkedHashMap<String, Double>()
            var last = 0L
            renderer.onPass = { name ->
                GLES30.glFinish()
                val now = System.nanoTime()
                sums.merge(name, (now - last) / 1e6, Double::plus)
                last = now
            }
            repeat(FRAMES) {
                GLES30.glFinish()
                last = System.nanoTime()
                renderer.step(1 / 60f)
                renderer.onPass!!("step")
                renderer.draw(from = HIDDEN)
            }
            renderer.onPass = null
            // In one go, as it runs on the phone; every other keyframe is on its way at the same time.
            GLES30.glFinish()
            t0 = System.nanoTime()
            repeat(FRAMES) { renderer.step(1 / 60f); renderer.draw(from = HIDDEN) }
            GLES30.glFinish()
            val frame = (System.nanoTime() - t0) / 1e6 / FRAMES
            t0 = System.nanoTime()
            repeat(4) { renderer.step(1f); renderer.work(1f, 0f); GLES30.glFinish() }
            val key = (System.nanoTime() - t0) / 1e6 / 4
            Log.i("KlokBench", "$condition $sun: weather %.1f, keyframe %.1f, FRAME %.2f ms; ".format(made, key, frame) + sums.entries.joinToString { (k, v) -> "$k %.2f".format(v / FRAMES) })
        }
    }

    /** What the first word in a weight and in a size costs. */
    private fun fonts() {
        fun pen(weight: Int, size: Float) = android.graphics.Paint().apply {
            typeface = android.graphics.Typeface.CustomFallbackBuilder(android.graphics.fonts.FontFamily.Builder(android.graphics.fonts.Font.Builder(resources, com.sevenstudio.klok.R.font.google_sans_flex).setFontVariationSettings("'wght' $weight, 'ROND' 100").build()).build()).build()
            textSize = size
        }
        fun time(what: String, block: () -> Unit) {
            val t = System.nanoTime()
            block()
            Log.i("KlokBench", "$what %.1f ms".format((System.nanoTime() - t) / 1e6))
        }
        lateinit var p: android.graphics.Paint
        time("make 700") { p = pen(700, 84f) }
        time("700 first word") { p.measureText("Off") }
        time("700 second word") { p.measureText("Nothing will") }
        time("700 same letters") { p.measureText("will Nothing") }
        time("700 other size") { p.textSize = 50f; p.measureText("Nothing will") }
        time("700 whole alphabet") { p.measureText("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789") }
        val q = pen(700, 84f)
        time("700 made again") { q.measureText("Off") }
        time("400") { pen(400, 40f).measureText("Off") }
        time("400 again") { pen(400, 40f).measureText("Off") }
    }

    /**
     * Frames as they follow each other at 120 Hz, with keyframes made on the side as on a phone: a piece
     * of sky, one byte per pixel, to see how evenly the clouds move. Then a change of sky in small pictures.
     */
    private fun motion() {
        val wind = intent.getFloatExtra("wind", 6f)
        val cycle = intent.getIntExtra("cycle", 28)
        ScenePicture.offScreen(WIDTH, OUTPUT) {
            val renderer = WeatherRenderer(resources, WIDTH, PICTURE, OUTPUT, prepared = Prepared.of(this))
            if (!renderer.loadTerrain()) while (!renderer.isReady) renderer.bakeTerrainStrip()
            renderer.sky = 12.5f to 31.25f
            fun made(c: WeatherCondition, s: Float) =
                Weather(WeatherScene.forCondition(c, s, windMs = wind), renderer.camera, PICTURE.toFloat() / WIDTH, FLOOR, hasLetters = true)
            renderer.complete(made(WeatherCondition.PARTLY_CLOUDY, 40f))
            repeat(cycle * 3) { renderer.step(1 / 120f); renderer.work(1f / cycle, cycle / 120f); renderer.draw() }
            val side = 384
            val pixels = java.nio.ByteBuffer.allocateDirect(side * side * 4)
            File(getExternalFilesDir(null), "motion.raw").outputStream().buffered().use { out ->
                repeat(240) {
                    renderer.step(1 / 120f)
                    renderer.work(1f / cycle, cycle / 120f)
                    renderer.draw()
                    pixels.clear()
                    GLES30.glReadPixels(60, OUTPUT - 560, side, side, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)
                    for (i in 0 until side * side) out.write(pixels.get(i * 4 + 1).toInt())
                }
            }
            val next = made(WeatherCondition.valueOf(intent.getStringExtra("to") ?: "PARTLY_CLOUDY"), intent.getFloatExtra("sun", -25f))
            renderer.show(next, fresh = true)
            repeat(140) {
                renderer.step(1 / 120f)
                renderer.work(1f / if (renderer.isUrgent) 5 else cycle, cycle / 120f)
                renderer.draw()
                if (it % 6 == 5) {
                    renderer.requestSnapshot(0.5f)
                    val shot = renderer.collectSnapshot(wait = true)!!()
                    File(getExternalFilesDir(null), "change_%03d.png".format(it + 1)).outputStream().use { file -> shot.compress(Bitmap.CompressFormat.PNG, 100, file) }
                }
            }
        }
    }

    private fun letters() = TitleArt.of(this, FormattedTimeParts("7:30", "am"), WIDTH, PICTURE).mask

    /** Always the same stretch of sky at the same second, to compare one version of the renderer with another. */
    private fun picture(condition: WeatherCondition, sun: Float) {
        ScenePicture.offScreen(WIDTH, OUTPUT) {
            val renderer = WeatherRenderer(resources, WIDTH, PICTURE, OUTPUT, prepared = Prepared.of(this))
            if (!renderer.loadTerrain()) while (!renderer.isReady) renderer.bakeTerrainStrip()
            renderer.sky = 12.5f to 31.25f
            renderer.complete(Weather(WeatherScene.forCondition(condition, sun), renderer.camera, PICTURE.toFloat() / WIDTH, FLOOR, hasLetters = true))
            renderer.freezeLightning()
            renderer.letters.set(letters(), sun > 5.5f, renderer.vao)
            renderer.letters.setAway(false)
            repeat(60) { renderer.step(1 / 30f) }
            renderer.draw()
            renderer.requestSnapshot(1f)
            val shot = renderer.collectSnapshot(wait = true)!!()
            File(getExternalFilesDir(null), "$condition $sun.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
            Log.i("KlokBench", "$condition $sun drawn")
        }
    }

    private companion object {
        const val WIDTH = 864
        const val PICTURE = 1279
        const val OUTPUT = 2715
        const val FRAMES = 30

        /** Rows below the window while the page has not been scrolled. */
        const val HIDDEN = 500
        val FLOOR = floatArrayOf(0.10f, 0.20f, 0.18f)
        val PICTURES = listOf(
            WeatherCondition.CLEAR to 40f, WeatherCondition.CLEAR to 2f, WeatherCondition.CLEAR to -9f, WeatherCondition.CLEAR to -30f,
            WeatherCondition.PARTLY_CLOUDY to 40f, WeatherCondition.PARTLY_CLOUDY to 5f, WeatherCondition.PARTLY_CLOUDY to -4f, WeatherCondition.PARTLY_CLOUDY to -30f,
            WeatherCondition.CLOUDY to 25f, WeatherCondition.CLOUDY to -25f, WeatherCondition.OVERCAST to 20f, WeatherCondition.OVERCAST to -20f,
            WeatherCondition.FOG to 12f, WeatherCondition.FOG to -20f, WeatherCondition.RAIN to 20f, WeatherCondition.RAIN to -20f,
            WeatherCondition.STORM to 20f, WeatherCondition.STORM to -20f, WeatherCondition.SNOW to 15f, WeatherCondition.SNOW to -20f,
            WeatherCondition.DRIZZLE to 3f, WeatherCondition.SLEET to 10f,
        )
        val CASES = listOf(
            WeatherCondition.PARTLY_CLOUDY to 40f, WeatherCondition.PARTLY_CLOUDY to -25f, WeatherCondition.CLEAR to 2f,
            WeatherCondition.CLOUDY to 20f, WeatherCondition.RAIN to 20f, WeatherCondition.FOG to 10f, WeatherCondition.SNOW to -20f, WeatherCondition.STORM to -20f,
        )
    }
}
