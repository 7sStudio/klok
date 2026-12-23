package com.sevenstudio.klok.data

import android.app.Application
import com.sevenstudio.klok.AppContainer
import com.sevenstudio.klok.contract.AlarmRepository
import com.sevenstudio.klok.contract.AlarmRingingController
import com.sevenstudio.klok.contract.AlarmScheduler
import com.sevenstudio.klok.contract.AlarmSoundPreviewer
import com.sevenstudio.klok.contract.ReliabilityChecker
import com.sevenstudio.klok.contract.TimeProvider
import com.sevenstudio.klok.contract.UpdateManager
import com.sevenstudio.klok.contract.VibrationPreviewer
import com.sevenstudio.klok.contract.WeatherRepository
import com.sevenstudio.klok.contract.WidgetAndTileUpdater
import com.sevenstudio.klok.engine.AlarmIntegrityWorker
import com.sevenstudio.klok.engine.AlarmNotificationHelper
import com.sevenstudio.klok.engine.AlarmSchedulerImpl
import com.sevenstudio.klok.engine.DefaultAlarmRingingController
import com.sevenstudio.klok.engine.DefaultAlarmSoundPreviewer
import com.sevenstudio.klok.engine.DefaultVibrationPreviewer
import com.sevenstudio.klok.engine.GitHubUpdateManager
import com.sevenstudio.klok.engine.OpenMeteoWeatherRepository
import com.sevenstudio.klok.engine.ReliabilityCheckerImpl
import com.sevenstudio.klok.engine.SystemTimeProvider
import com.sevenstudio.klok.engine.UpdateCheckWorker
import com.sevenstudio.klok.system.DefaultWidgetAndTileUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Factory invoked by [com.sevenstudio.klok.CadenceApplication].
 * Wires the complete production Room + Direct Boot + AlarmManager + Foreground Service +
 * GitHub Auto-Update + WorkManager + Sound/Vibration Previewers + Open-Meteo Weather + Widget/Tile container.
 * Every CE-storage-backed component is `by lazy` so Direct Boot (`ACTION_LOCKED_BOOT_COMPLETED`)
 * never opens Room SQLite before first unlock.
 */
fun createProductionContainer(application: Application): AppContainer =
    ProductionAppContainer(application)

private class ProductionAppContainer(
    private val application: Application,
) : AppContainer {

    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        // NotificationManager is Direct Boot safe; ensures Klok channels exist before first alarm.
        AlarmNotificationHelper.ensureNotificationChannel(application)
        if (DirectBootAlarmStore.isUserUnlocked(application)) {
            backgroundScope.launch {
                val enabled = runCatching {
                    repository.observeAppSettings().first().autoUpdateCheckEnabled
                }.getOrDefault(true)
                UpdateCheckWorker.syncSchedule(application, enabled)
                AlarmIntegrityWorker.syncSchedule(application)
            }
        }
    }

    // Device-Protected Storage is always accessible, including during LOCKED_BOOT_COMPLETED.
    private val directBootStore: DirectBootAlarmStore by lazy {
        DirectBootAlarmStore(application)
    }

    // Room uses Credential-Encrypted storage: MUST stay lazy so Direct Boot never touches CE DB.
    private val database: CadenceDatabase by lazy {
        CadenceDatabase.build(application)
    }

    override val timeProvider: TimeProvider by lazy {
        SystemTimeProvider()
    }

    override val scheduler: AlarmScheduler by lazy {
        AlarmSchedulerImpl(
            context = application,
            groupDao = database.alarmGroupDao(),
            timeProvider = timeProvider,
            directBootStore = directBootStore,
        )
    }

    override val widgetAndTileUpdater: WidgetAndTileUpdater by lazy {
        DefaultWidgetAndTileUpdater(application)
    }

    override val repository: AlarmRepository by lazy {
        AlarmRepositoryImpl(
            database = database,
            scheduler = scheduler,
            timeProvider = timeProvider,
            directBootStore = directBootStore,
            widgetAndTileUpdater = widgetAndTileUpdater,
            onCancelUpcomingNotification = { alarmId ->
                AlarmNotificationHelper.cancelUpcomingNotification(application, alarmId)
                AlarmNotificationHelper.cancelSnoozedNotification(application, alarmId)
                AlarmNotificationHelper.cancelSunriseNotificationForAlarm(application, alarmId)
            },
            onAutoUpdateCheckChanged = { enabled ->
                UpdateCheckWorker.syncSchedule(application, enabled)
            },
            onWeatherProviderChanged = {
                backgroundScope.launch {
                    runCatching { weatherRepository.refreshWeather(force = true) }
                }
            },
        )
    }

    override val ringingController: AlarmRingingController by lazy {
        DefaultAlarmRingingController(
            context = application,
            repositoryProvider = { repository },
            timeProvider = timeProvider,
        )
    }

    override val reliabilityChecker: ReliabilityChecker by lazy {
        ReliabilityCheckerImpl(
            context = application,
            repository = repository,
            directBootStore = directBootStore,
        )
    }

    override val updateManager: UpdateManager by lazy {
        GitHubUpdateManager(context = application)
    }

    override val soundPreviewer: AlarmSoundPreviewer by lazy {
        DefaultAlarmSoundPreviewer(context = application)
    }

    override val weatherRepository: WeatherRepository by lazy {
        OpenMeteoWeatherRepository(
            context = application,
            repositoryProvider = { repository },
            directBootStore = directBootStore,
            timeProvider = timeProvider,
            onEarlyMorningsChanged = {
                scheduler.rescheduleAll()
                widgetAndTileUpdater.notifyStateChanged()
            },
        )
    }

    override val vibrationPreviewer: VibrationPreviewer by lazy {
        DefaultVibrationPreviewer(context = application)
    }
}
