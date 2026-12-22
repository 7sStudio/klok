package com.sevenstudio.klok.engine

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.Operation
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.sevenstudio.klok.AppContainer
import com.sevenstudio.klok.BuildConfig
import com.sevenstudio.klok.CadenceApplication
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.model.UpdateCheckResult
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Periodic 24-hour WorkManager worker that checks GitHub Releases on unmetered networks
 * when [com.sevenstudio.klok.model.AppSettings.autoUpdateCheckEnabled] is active, and posts
 * a notification on [AlarmNotificationHelper.UPDATES_CHANNEL_ID] if a new non-dismissed release exists.
 */
class UpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!DirectBootAlarmStore.isUserUnlocked(applicationContext)) {
            return Result.success()
        }

        val container = testContainerProvider?.invoke()
            ?: (applicationContext as? CadenceApplication)?.container
            ?: return Result.success()

        val settings = runCatching { container.repository.observeAppSettings().first() }
            .getOrNull() ?: return Result.success()

        runCatching { container.weatherRepository.refreshWeather() }

        if (!settings.autoUpdateCheckEnabled) {
            return Result.success()
        }

        val repoSlug = GitHubUpdateManager.resolveEffectiveRepo(settings.githubRepo)
        val currentVersion = currentVersionProvider()
        val now = container.timeProvider.nowEpochMillis()

        return when (val result = container.updateManager.checkForUpdate(repoSlug, currentVersion)) {
            is UpdateCheckResult.UpdateAvailable -> {
                runCatching { container.repository.updateLastUpdateCheck(now) }
                if (settings.dismissedUpdateVersion != result.release.versionName) {
                    AlarmNotificationHelper.showUpdateAvailableNotification(
                        context = applicationContext,
                        release = result.release,
                    )
                }
                Result.success()
            }
            UpdateCheckResult.UpToDate -> {
                runCatching { container.repository.updateLastUpdateCheck(now) }
                Result.success()
            }
            UpdateCheckResult.NotConfigured -> Result.success()
            is UpdateCheckResult.Error -> {
                Log.w(TAG, "Periodic update check failed: ${result.message}")
                if (runAttemptCount < MAX_RETRY_ATTEMPTS) Result.retry() else Result.success()
            }
        }
    }

    companion object {
        private const val TAG = "UpdateCheckWorker"
        const val UNIQUE_WORK_NAME = "klok_periodic_update_check"
        private const val MAX_RETRY_ATTEMPTS = 2

        @Volatile
        internal var testContainerProvider: (() -> AppContainer?)? = null

        @Volatile
        internal var currentVersionProvider: () -> String = { BuildConfig.VERSION_NAME }

        /**
         * Enqueues or cancels Klok's 24-hour unmetered periodic update check cleanly.
         */
        fun syncSchedule(context: Context, enabled: Boolean): Operation? {
            val appContext = context.applicationContext
            return runCatching {
                val workManager = WorkManager.getInstance(appContext)
                if (enabled) {
                    val constraints = Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.UNMETERED)
                        .build()
                    val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(24, TimeUnit.HOURS)
                        .setConstraints(constraints)
                        .build()
                    workManager.enqueueUniquePeriodicWork(
                        UNIQUE_WORK_NAME,
                        ExistingPeriodicWorkPolicy.KEEP,
                        request,
                    )
                } else {
                    workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
                }
            }.onFailure { t ->
                Log.w(TAG, "Unable to sync periodic update check work (enabled=$enabled)", t)
            }.getOrNull()
        }
    }
}
