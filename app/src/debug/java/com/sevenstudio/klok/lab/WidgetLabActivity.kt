package com.sevenstudio.klok.lab

import android.annotation.SuppressLint
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.util.Log
import android.view.Gravity
import android.view.PixelCopy
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.ComponentActivity
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.composeForPreview
import androidx.lifecycle.lifecycleScope
import com.sevenstudio.klok.system.AllAlarmsWidget
import com.sevenstudio.klok.system.ClockWidget
import com.sevenstudio.klok.system.GroupWidget
import com.sevenstudio.klok.system.KlokAllGroupsWidgetReceiver
import com.sevenstudio.klok.system.KlokCellWidgetReceiver
import com.sevenstudio.klok.system.KlokClockWidgetReceiver
import com.sevenstudio.klok.system.KlokGroupCellWidgetReceiver
import com.sevenstudio.klok.system.KlokGroupPageWidgetReceiver
import com.sevenstudio.klok.system.KlokGroupRowWidgetReceiver
import com.sevenstudio.klok.system.KlokGroupWidgetReceiver
import com.sevenstudio.klok.system.KlokMorningWidgetReceiver
import com.sevenstudio.klok.system.KlokNapWidgetReceiver
import com.sevenstudio.klok.system.KlokRowWidgetReceiver
import com.sevenstudio.klok.system.KlokWidget
import com.sevenstudio.klok.system.KlokWidgetReceiver
import com.sevenstudio.klok.system.NapWidget
import com.sevenstudio.klok.system.NextAlarmWidget
import com.sevenstudio.klok.system.WidgetPictures
import com.sevenstudio.klok.system.WidgetRefresh
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Debug-only. Every size of a widget on one page, or `--es pin next` to put one on the home screen.
 * `adb shell am start -n com.sevenstudio.klok/.lab.WidgetLabActivity --es w next`
 */
class WidgetLabActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.getStringExtra("pin")?.let { name ->
            val receiver = when (name) {
                "group" -> KlokGroupWidgetReceiver::class.java
                "all" -> KlokAllGroupsWidgetReceiver::class.java
                "clock" -> KlokClockWidgetReceiver::class.java
                "gfull" -> KlokGroupPageWidgetReceiver::class.java
                "gcell" -> KlokGroupCellWidgetReceiver::class.java
                "grow" -> KlokGroupRowWidgetReceiver::class.java
                "full" -> KlokMorningWidgetReceiver::class.java
                "cell" -> KlokCellWidgetReceiver::class.java
                "row" -> KlokRowWidgetReceiver::class.java
                "nap" -> KlokNapWidgetReceiver::class.java
                else -> KlokWidgetReceiver::class.java
            }
            lifecycleScope.launch { GlanceAppWidgetManager(this@WidgetLabActivity).requestPinGlanceAppWidget(receiver) }
            return
        }
        if (intent.hasExtra("previews")) return savePreviews()
        if (intent.hasExtra("stress")) return stress(intent.getIntExtra("stress", 100))
        val (create, sizes) = when (intent.getStringExtra("w")) {
            "group" -> ({ GroupWidget() }) to listOf(84 to 90, 180 to 90, 380 to 90, 180 to 200, 380 to 200, 380 to 320)
            "gfull" -> ({ GroupWidget() }) to listOf(380 to 480, 260 to 400)
            "all" -> ::AllAlarmsWidget to listOf(380 to 90, 200 to 200, 380 to 200, 380 to 400)
            "clock" -> ::ClockWidget to listOf(180 to 90, 380 to 90, 180 to 200, 380 to 200)
            "nap" -> ::NapWidget to listOf(84 to 90, 180 to 90, 380 to 90, 180 to 180, 380 to 180)
            "full" -> ({ NextAlarmWidget() }) to listOf(380 to 480, 180 to 330)
            else -> ({ NextAlarmWidget() }) to listOf(84 to 90, 180 to 90, 380 to 90, 180 to 200, 380 to 200)
        }
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(30, 140, 0, 60); setBackgroundColor(0xFF6E8796.toInt()) }
        setContentView(ScrollView(this).apply { addView(page) })
        val density = resources.displayMetrics.density
        lifecycleScope.launch {
            var row: LinearLayout? = null
            for ((w, h) in sizes) {
                val views = withContext(Dispatchers.Default) {
                    val pictures = WidgetPictures(applicationContext)
                    suspend fun once() = (create() as KlokWidget).also { it.pictures = pictures }
                        .compose(applicationContext, size = DpSize(w.dp, h.dp))
                    once()
                    val start = System.nanoTime()
                    pictures.missing.forEach { pictures.draw(it) }
                    android.util.Log.i("KlokLab", "${w}x$h drawn in ${(System.nanoTime() - start) / 1_000_000} ms")
                    once()
                }
                // Lists only fill inside a real host view.
                val frame = AppWidgetHostView(this@WidgetLabActivity).apply { setAppWidget(0, null); updateAppWidget(views) }
                val params = LinearLayout.LayoutParams((w * density).toInt(), (h * density).toInt()).apply { setMargins(0, 0, 40, 40) }
                if (w < 200 && row != null) {
                    row.addView(frame, params)
                    row = null
                } else {
                    val line = LinearLayout(this@WidgetLabActivity).apply { addView(frame, params) }
                    page.addView(line)
                    row = line.takeIf { w < 200 }
                }
            }
        }
    }

    /** Writes the pictures for the widget picker (`res/drawable-nodpi/widget_*_preview.webp`) to files/. */
    @SuppressLint("ThreadConstraint")
    private fun savePreviews() {
        val page = FrameLayout(this)
        setContentView(page)
        val scale = resources.displayMetrics.density
        lifecycleScope.launch {
            val info = AppWidgetManager.getInstance(this@WidgetLabActivity).installedProviders.associateBy { it.provider.className }
            for ((receiver, create) in WidgetRefresh.kinds) {
                val widget = create()
                val views = withContext(Dispatchers.Default) { widget.composeForPreview(applicationContext, 1, info[receiver.java.name]!!) }
                val host = AppWidgetHostView(this@WidgetLabActivity).apply { setAppWidget(0, null); setPadding(0, 0, 0, 0); updateAppWidget(views) }
                val width = (widget.usualSize.width.value * scale).toInt()
                val height = (widget.usualSize.height.value * scale).toInt()
                page.removeAllViews()
                page.addView(host, FrameLayout.LayoutParams(width, height, Gravity.CENTER))
                delay(1_500L)
                val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                // Off the screen: a software canvas would leave out the rounded corners.
                val at = IntArray(2).also(host::getLocationInWindow)
                suspendCoroutine { done ->
                    PixelCopy.request(window, Rect(at[0], at[1], at[0] + width, at[1] + height), picture, { done.resume(it) }, Handler(mainLooper))
                }
                openFileOutput("${receiver.java.simpleName}.png", MODE_PRIVATE).use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
                Log.i("KlokLab", "${widget.javaClass.simpleName} drawn in $width x $height")
            }
        }
    }

    /** `--ei stress 400`: draws widgets eight at a time, on a pool of threads and then each in one lane. */
    private fun stress(times: Int) {
        lifecycleScope.launch(Dispatchers.Default) {
            suspend fun failures(draw: suspend (suspend () -> Unit) -> Unit): Int = coroutineScope {
                (0 until 8).map { worker ->
                    async {
                        (0 until times / 8).count { i ->
                            runCatching {
                                draw {
                                    val widget = WidgetRefresh.kinds[(worker + i) % WidgetRefresh.kinds.size].second()
                                    widget.compose(applicationContext, size = widget.usualSize)
                                }
                            }.isFailure
                        }
                    }
                }.awaitAll().sum()
            }
            // As busy as a phone that has just been unlocked.
            val load = List(24) { thread(isDaemon = true) { while (!Thread.interrupted()) Math.sin(System.nanoTime().toDouble()) } }
            Log.i("KlokLab", "stress pool: ${failures { it() }} of $times failed")
            Log.i("KlokLab", "stress lane: ${failures { draw -> WidgetRefresh.inOneLane { draw() } }} of $times failed")
            load.forEach { it.interrupt() }
        }
    }
}
