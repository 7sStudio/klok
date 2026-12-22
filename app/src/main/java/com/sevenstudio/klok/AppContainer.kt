package com.sevenstudio.klok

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

/**
 * Manual dependency container attached to [CadenceApplication].
 * Simple, zero-boilerplate, and trivially swappable with fakes in tests.
 */
interface AppContainer {
    val timeProvider: TimeProvider
    val repository: AlarmRepository
    val scheduler: AlarmScheduler
    val ringingController: AlarmRingingController
    val reliabilityChecker: ReliabilityChecker
    val updateManager: UpdateManager
    val soundPreviewer: AlarmSoundPreviewer
    val widgetAndTileUpdater: WidgetAndTileUpdater
    val weatherRepository: WeatherRepository
    val vibrationPreviewer: VibrationPreviewer
}
