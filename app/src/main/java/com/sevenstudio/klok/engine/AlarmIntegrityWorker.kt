package com.sevenstudio.klok.engine

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.Operation
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.sevenstudio.klok.AppContainer
import com.sevenstudio.klok.CadenceApplication
import com.sevenstudio.klok.data.DirectBootAlarmStore
import java.util.concurrent.TimeUnit

/**
 * Lightweight 12-hour periodic watchdog that self-heals exact `setAlarmClock` schedules
 * in case an OS update or system quirk ever clears pending AlarmManager entries.
 */
class AlarmIntegrityWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val appContext = applicationContext
        return try {
            if (!DirectBootAlarmStore.isUserUnlocked(appContext)) {
                val restored = AlarmSchedulerImpl.rescheduleFromDirectBootStore(appContext)
                Log.i(TAG, "Direct Boot integrity check restored $restored alarm(s)")
                return Result.success()
            }

            val container = testContainerProvider?.invoke()
                ?: (appContext as? CadenceApplication)?.container
            if (container != null) {
                container.scheduler.rescheduleAll()
                runCatching { container.weatherRepository.refreshWeather() }
                runCatching { container.widgetAndTileUpdater.notifyStateChanged() }
            } else {
                AlarmSchedulerImpl.rescheduleFromDirectBootStore(appContext)
            }
            Result.success()
        } catch (t: Throwable) {
            Log.w(TAG, "Alarm integrity check encountered error", t)
            if (runAttemptCount < MAX_RETRY_ATTEMPTS) Result.retry() else Result.success()
        }
    }

    companion object {
        private const val TAG = "AlarmIntegrityWorker"
        const val UNIQUE_WORK_NAME = "klok_alarm_integrity_watchdog"
        private const val MAX_RETRY_ATTEMPTS = 2

        @Volatile
        internal var testContainerProvider: (() -> AppContainer?)? = null

        fun syncSchedule(context: Context): Operation? {
            val appContext = context.applicationContext
            return runCatching {
                val request = PeriodicWorkRequestBuilder<AlarmIntegrityWorker>(12, TimeUnit.HOURS)
                    .build()
                WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request,
                )
            }.onFailure { t ->
                Log.w(TAG, "Unable to schedule alarm integrity watchdog", t)
            }.getOrNull()
        }
    }
}
