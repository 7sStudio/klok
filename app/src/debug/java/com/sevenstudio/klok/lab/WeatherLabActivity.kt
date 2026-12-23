package com.sevenstudio.klok.lab

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.Astronomy
import com.sevenstudio.klok.model.GroupColor
import com.sevenstudio.klok.model.GroupIcon
import com.sevenstudio.klok.model.MoonView
import com.sevenstudio.klok.model.WeatherCondition
import com.sevenstudio.klok.model.WeatherSnapshot
import com.sevenstudio.klok.ui.ringing.AlarmRingingContent
import com.sevenstudio.klok.ui.ringing.WeatherBackdrop
import com.sevenstudio.klok.ui.ringing.weather.WeatherScene
import com.sevenstudio.klok.ui.theme.CadenceTheme
import java.time.Instant

/**
 * Debug-only viewer for any weather scene:
 * `adb shell am start -n com.sevenstudio.klok/.lab.WeatherLabActivity --es c STORM --ef sun -20 --ef i 0.8 --ez ui false`
 */
class WeatherLabActivity : ComponentActivity() {
    private val request = mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        request.value = intent
        setContent {
            val extras = request.value ?: return@setContent
            val condition = WeatherCondition.valueOf(extras.getStringExtra("c") ?: "CLEAR")
            val sun = extras.getFloatExtra("sun", 35f)
            CadenceTheme(forceDark = true) {
                if (extras.getBooleanExtra("ui", true)) {
                    // --ez group true: a named group with more alarms to come. --ef dawn 0.6: the sunrise before an alarm.
                    val inGroup = extras.getBooleanExtra("group", false)
                    val rest = listOf(25, 27, 30).mapIndexed { i, m -> AlarmItem(id = i + 2L, groupId = 1L, hour = 7, minute = m) }
                    AlarmRingingContent(
                        payload = if (inGroup) {
                            AlarmTriggerPayload(
                                alarmId = 1L, groupId = 1L, groupName = "Workday", groupColor = GroupColor.AMBER,
                                groupIcon = GroupIcon.WORK, scheduledHour = 7, scheduledMinute = 23,
                                triggerEpochMillis = System.currentTimeMillis(),
                            )
                        } else {
                            null
                        },
                        isSunriseMode = extras.hasExtra("dawn"),
                        sunriseProgress = extras.getFloatExtra("dawn", 0f),
                        remainingAlarms = if (inGroup) rest else emptyList(),
                        remainingCount = if (inGroup) rest.size else 0,
                        settings = AppSettings(),
                        onDismiss = {},
                        onSnooze = {},
                        onAwakeSkipRemaining = {},
                        weatherSnapshot = WeatherSnapshot("Lab", 12.0, condition, sun > 0f, System.currentTimeMillis()),
                    )
                } else {
                    WeatherBackdrop(
                        scene = WeatherScene.forCondition(
                            condition = condition,
                            sunElevationDeg = sun,
                            intensity = extras.getFloatExtra("i", 0.5f),
                            windMs = extras.getFloatExtra("w", 4f),
                            hail = extras.getBooleanExtra("hail", false),
                            // --es at 2026-12-14T18:00:00Z --es place 48.85,2.35: the Moon of that moment and place.
                            moon = extras.getStringExtra("at")?.let { at ->
                                val (lat, lon) = (extras.getStringExtra("place") ?: "48.85,2.35").split(",").map(String::toDouble)
                                Astronomy.moonView(Instant.parse(at).toEpochMilli(), lat, lon)
                            } ?: MoonView.ofPhase(0.42f),
                        ),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        request.value = intent
    }
}
