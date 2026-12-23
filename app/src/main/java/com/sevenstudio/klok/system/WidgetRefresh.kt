package com.sevenstudio.klok.system

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.PreviewSizeMode
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.provideContent
import androidx.glance.state.GlanceStateDefinition
import com.sevenstudio.klok.MainActivity
import com.sevenstudio.klok.R
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.engine.AlarmSchedulerImpl
import com.sevenstudio.klok.engine.AlarmTimeCalculator
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.reflect.KClass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** One of Klok's widgets: [Content] says how it looks for a given state of the alarms. */
abstract class KlokWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact
    override val stateDefinition: GlanceStateDefinition<*>? = null

    /** The size a new widget has on a phone, for the widget picker. */
    internal open val usualSize: DpSize = DpSize(360.dp, 190.dp)
    override val previewSizeMode: PreviewSizeMode get() = SizeMode.Responsive(setOf(usualSize))

    internal var pictures: WidgetPictures? = null

    @Composable
    internal abstract fun Content(state: WidgetState, appWidgetId: Int)

    final override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = loadWidgetState(context)
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        provideContent { Content(state, appWidgetId) }
    }

    final override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val state = sampleWidgetState(context)
        pictures = WidgetPictures(context, patient = true)
        provideContent { Content(state, AppWidgetManager.INVALID_APPWIDGET_ID) }
    }
}

/**
 * Draws widgets and hands them straight to the system.
 *
 * Glance would queue a background job for this. Right after a restart such jobs wait their turn,
 * which is why many widgets are blank until their app is opened. Here nothing stands between the
 * system's request and the finished widget: no job, no open app.
 */
internal object WidgetRefresh {
    private const val TAG = "KlokWidgets"
    private const val ATTEMPTS = 3
    /** One at a time per widget, so that an older state never covers a newer one. */
    private val pushing = ConcurrentHashMap<Int, Mutex>()
    private val drawing = Mutex()

    val kinds: List<Pair<KClass<out KlokWidgetReceiverBase>, () -> KlokWidget>> = listOf(
        KlokWidgetReceiver::class to { NextAlarmWidget() },
        KlokMorningWidgetReceiver::class to { NextAlarmWidget(DpSize(360.dp, 420.dp)) },
        KlokRowWidgetReceiver::class to { NextAlarmWidget(DpSize(360.dp, 90.dp)) },
        KlokCellWidgetReceiver::class to { NextAlarmWidget(DpSize(84.dp, 90.dp)) },
        KlokGroupWidgetReceiver::class to { GroupWidget() },
        KlokGroupPageWidgetReceiver::class to { GroupWidget(DpSize(360.dp, 420.dp)) },
        KlokGroupRowWidgetReceiver::class to { GroupWidget(DpSize(360.dp, 90.dp)) },
        KlokGroupCellWidgetReceiver::class to { GroupWidget(DpSize(84.dp, 90.dp)) },
        KlokAllGroupsWidgetReceiver::class to ::AllAlarmsWidget,
        KlokClockWidgetReceiver::class to ::ClockWidget,
        KlokNapWidgetReceiver::class to ::NapWidget,
    )

    fun create(receiver: KClass<out KlokWidgetReceiverBase>): KlokWidget = kinds.first { it.first == receiver }.second()

    private val requests = AtomicInteger()

    /** Several changes in a row, as after a restart, are drawn once: the last request sees them all. */
    suspend fun all(context: Context) = coroutineScope {
        val request = requests.incrementAndGet()
        for ((receiver, create) in kinds) {
            val ids = placed(context, receiver)
            if (ids.isNotEmpty()) launch { these(context, create, ids) { requests.get() == request } }
        }
        planNextDay(context)
    }

    /** The widget under the finger, before any other. */
    suspend fun pressed(context: Context, appWidgetId: Int) {
        val provider = AppWidgetManager.getInstance(context).getAppWidgetInfo(appWidgetId)?.provider?.className
        val create = kinds.firstOrNull { it.first.java.name == provider }?.second ?: return
        push(context, create, appWidgetId, WidgetPictures(context))
    }

    suspend fun these(context: Context, create: () -> KlokWidget, ids: IntArray, stillWanted: () -> Boolean = { true }) {
        val pictures = WidgetPictures(context)
        for (id in ids) if (stillWanted()) push(context, create, id, pictures)
        // Every widget is on the screen by now, so the landscapes that are not there yet can take their time.
        val drawn = pictures.missing.map { order -> drawing.withLock { pictures.draw(order) } }
        if (drawn.any { it }) for (id in ids) push(context, create, id, pictures)
    }

    private suspend fun push(context: Context, create: () -> KlokWidget, id: Int, pictures: WidgetPictures) = pushing.getOrPut(id) { Mutex() }.withLock {
        val manager = AppWidgetManager.getInstance(context)
        val start = SystemClock.elapsedRealtime()
        for (attempt in 1..ATTEMPTS) {
            try {
                val widget = create().also { it.pictures = pictures }
                val views = inOneLane {
                    widget.compose(context, GlanceAppWidgetManager(context).getGlanceIdBy(id), manager.getAppWidgetOptions(id))
                }
                manager.updateAppWidget(id, views)
                Log.i(TAG, "${widget.javaClass.simpleName} $id drawn in ${SystemClock.elapsedRealtime() - start} ms")
                return@withLock
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                Log.e(TAG, "Widget $id could not be drawn, attempt $attempt", t)
            }
        }
        runCatching { manager.updateAppWidget(id, fallback(context)) }
    }

    /**
     * Glance builds a widget in several coroutines that share it without a lock: it counts on them
     * taking turns. On a pool of threads they sometimes read what another is still writing.
     */
    suspend fun <T> inOneLane(block: suspend () -> T): T = withContext(Dispatchers.Default.limitedParallelism(1)) { block() }

    /** Shows each widget as it really looks in the widget picker. The system allows this only now and then. */
    suspend fun publishPreviews(context: Context) {
        val done = context.getSharedPreferences("klok_widget_pictures", Context.MODE_PRIVATE)
        // The system drops them whenever the app is updated.
        val installed = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        for ((receiver, _) in kinds) {
            val key = receiver.java.simpleName
            if (done.getLong(key, 0L) == installed) continue
            val result = runCatching { inOneLane { GlanceAppWidgetManager(context).setWidgetPreviews(receiver) } }
                .onFailure { if (it is CancellationException) throw it else Log.w(TAG, "No preview for $key", it) }
                .getOrNull()
            if (result == GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_SUCCESS) done.edit { putLong(key, installed) }
        }
    }

    fun placed(context: Context, receiver: KClass<out KlokWidgetReceiverBase>): IntArray = runCatching {
        AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, receiver.java))
    }.getOrNull() ?: IntArray(0)

    /** Never an endless "loading": a tap opens Klok, and the next refresh tries again. */
    private fun fallback(context: Context) = RemoteViews(context.packageName, R.layout.widget_waiting).apply {
        setOnClickPendingIntent(
            R.id.widget_waiting,
            PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
    }

    /** "Tomorrow" becomes "today" at midnight. Does not wake the phone: it is on time for whoever looks. */
    private fun planNextDay(context: Context) {
        val midnight = AlarmTimeCalculator.endOfTodayEpochMillis(System.currentTimeMillis(), ZoneId.systemDefault())
        val refresh = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, WidgetRefreshReceiver::class.java).setAction(WidgetRefreshReceiver.ACTION_NEW_DAY),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        runCatching { context.getSystemService(AlarmManager::class.java)?.set(AlarmManager.RTC, midnight + 1_000L, refresh) }
    }
}

private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

/** Keeps the process alive until [work] is done, within the time a broadcast is given. */
private fun BroadcastReceiver.finishLater(work: suspend () -> Unit) {
    val pending = goAsync()
    receiverScope.launch {
        try {
            withTimeoutOrNull(9_000L) { work() }
        } catch (t: Throwable) {
            Log.e("KlokWidgets", "Widgets could not be refreshed", t)
        } finally {
            pending?.finish()
        }
    }
}

/** What a receiver draws, and at which size the widget picker shows it, is listed in [WidgetRefresh.kinds]. */
abstract class KlokWidgetReceiverBase : GlanceAppWidgetReceiver() {
    final override val glanceAppWidget: GlanceAppWidget get() = create()

    private fun create(): KlokWidget = WidgetRefresh.create(this::class)

    // Deliberately without super: see WidgetRefresh.
    @SuppressLint("MissingSuperCall")
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) =
        finishLater { WidgetRefresh.these(context, ::create, appWidgetIds) }

    @SuppressLint("MissingSuperCall")
    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) =
        finishLater { WidgetRefresh.these(context, ::create, intArrayOf(appWidgetId)) }
}

class KlokWidgetReceiver : KlokWidgetReceiverBase()
class KlokMorningWidgetReceiver : KlokWidgetReceiverBase()
class KlokRowWidgetReceiver : KlokWidgetReceiverBase()
class KlokCellWidgetReceiver : KlokWidgetReceiverBase()
class KlokAllGroupsWidgetReceiver : KlokWidgetReceiverBase()
class KlokClockWidgetReceiver : KlokWidgetReceiverBase()
class KlokNapWidgetReceiver : KlokWidgetReceiverBase()

abstract class GroupWidgetReceiver : KlokWidgetReceiverBase() {
    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        WidgetGroupPrefs.removeWidgets(context, appWidgetIds)
        super.onDeleted(context, appWidgetIds)
    }
}

class KlokGroupWidgetReceiver : GroupWidgetReceiver()
class KlokGroupPageWidgetReceiver : GroupWidgetReceiver()
class KlokGroupRowWidgetReceiver : GroupWidgetReceiver()
class KlokGroupCellWidgetReceiver : GroupWidgetReceiver()

/** Restarts, updates, a changed clock and midnight: moments at which every widget has to be redrawn. */
class WidgetRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action !in ACTIONS) return
        finishLater {
            if (intent?.action == ACTION_PINNED) {
                WidgetGroupPrefs.setGroupId(
                    context, intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID), intent.getLongExtra(EXTRA_GROUP, 0L),
                )
                // To where the new widget is, once the confirmation has closed. Besides, the Pixel launcher
                // places it only when in view, and crashes if two are waiting that both need a new page.
                delay(500L)
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            // The "next alarm" notification says "tomorrow" too.
            if (intent?.action == ACTION_NEW_DAY) AlarmSchedulerImpl.syncNextAlarmNotification(context, DirectBootAlarmStore(context))
            WidgetRefresh.all(context)
        }
    }

    companion object {
        const val ACTION_NEW_DAY = "com.sevenstudio.klok.action.WIDGET_NEW_DAY"
        const val ACTION_PINNED = "com.sevenstudio.klok.action.WIDGET_PINNED"
        const val EXTRA_GROUP = "group"
        private val ACTIONS = setOf(
            ACTION_PINNED,
            ACTION_NEW_DAY,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_USER_UNLOCKED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED,
        )
    }
}
