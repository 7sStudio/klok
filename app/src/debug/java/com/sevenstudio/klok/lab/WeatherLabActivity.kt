package com.sevenstudio.klok.lab

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.WeatherCondition
import com.sevenstudio.klok.model.WeatherSnapshot
import com.sevenstudio.klok.ui.ringing.AlarmRingingContent
import com.sevenstudio.klok.ui.ringing.WeatherBackdrop
import com.sevenstudio.klok.ui.ringing.weather.WeatherScene
import com.sevenstudio.klok.ui.theme.CadenceTheme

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
                    AlarmRingingContent(
                        payload = null,
                        remainingAlarms = emptyList(),
                        remainingCount = 0,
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
