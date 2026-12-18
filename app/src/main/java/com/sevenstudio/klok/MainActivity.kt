package com.sevenstudio.klok

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import com.sevenstudio.klok.engine.AlarmNotificationHelper
import com.sevenstudio.klok.ui.CadenceApp

class MainActivity : ComponentActivity() {

    private val openUpdateCheckTrigger = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeUpdateIntent(intent)
        val container = (application as CadenceApplication).container
        setContent {
            CadenceApp(
                container = container,
                openUpdateCheckTrigger = openUpdateCheckTrigger.intValue,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeUpdateIntent(intent)
    }

    private fun consumeUpdateIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(AlarmNotificationHelper.EXTRA_OPEN_UPDATE_CHECK, false) == true) {
            intent.removeExtra(AlarmNotificationHelper.EXTRA_OPEN_UPDATE_CHECK)
            openUpdateCheckTrigger.intValue += 1
        }
    }
}
