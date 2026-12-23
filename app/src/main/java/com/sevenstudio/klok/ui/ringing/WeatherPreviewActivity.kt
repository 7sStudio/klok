package com.sevenstudio.klok.ui.ringing

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.sevenstudio.klok.model.WeatherCondition
import com.sevenstudio.klok.ui.kit.GlassRim
import com.sevenstudio.klok.ui.kit.GlassTint
import com.sevenstudio.klok.ui.kit.IconPlate
import com.sevenstudio.klok.ui.kit.KlokIcons
import com.sevenstudio.klok.ui.kit.PlateShape
import com.sevenstudio.klok.ui.ringing.weather.WeatherScene
import com.sevenstudio.klok.ui.scene.SilhouetteInk
import com.sevenstudio.klok.ui.scene.SnowInk
import com.sevenstudio.klok.ui.theme.CadenceTheme
import com.sevenstudio.klok.ui.theme.Klok

/** Lets the user look at every weather scene without waiting for the weather. */
class WeatherPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val transparent = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = transparent, navigationBarStyle = transparent)
        setContent {
            CadenceTheme(forceDark = true) { WeatherPreview(onClose = ::finish) }
        }
    }
}

private enum class PreviewTime(val label: String, val sunElevationDeg: Float) {
    SUNRISE("Sunrise", 2.5f),
    DAY("Day", 38f),
    DUSK("Dusk", -4f),
    NIGHT("Night", -28f),
}

private enum class PreviewStrength(val label: String, val intensity: Float, val windMs: Float) {
    LIGHT("Light", 0.1f, 2.5f),
    MODERATE("Moderate", 0.5f, 5f),
    HEAVY("Heavy", 1f, 11f),
}

@Composable
private fun WeatherPreview(onClose: () -> Unit) {
    var condition by rememberSaveable { mutableStateOf(WeatherCondition.CLEAR) }
    var time by rememberSaveable { mutableStateOf(PreviewTime.DAY) }
    var strength by rememberSaveable { mutableStateOf(PreviewStrength.MODERATE) }
    val scene = remember(condition, time, strength) {
        WeatherScene.forCondition(
            condition = condition,
            sunElevationDeg = time.sunElevationDeg,
            intensity = strength.intensity,
            windMs = strength.windMs,
            hail = condition == WeatherCondition.STORM && strength == PreviewStrength.HEAVY,
        )
    }
    Box(Modifier.fillMaxSize()) {
        WeatherBackdrop(scene = scene, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            IconPlate(KlokIcons.Close, "Close", onClose, Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 16.dp), glass = true)
            Column(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (condition.hasStrength) {
                    ChoiceRow(PreviewStrength.entries, strength, { it.label }) { strength = it }
                }
                ChoiceRow(PreviewTime.entries, time, { it.label }) { time = it }
                ChoiceRow(WeatherCondition.entries, condition, { it.label() }) { condition = it }
            }
        }
    }
}

private val WeatherCondition.hasStrength: Boolean
    get() = this !in setOf(
        WeatherCondition.CLEAR,
        WeatherCondition.PARTLY_CLOUDY,
        WeatherCondition.CLOUDY,
        WeatherCondition.OVERCAST,
    )

@Composable
private fun <T> ChoiceRow(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (option in options) {
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(PlateShape)
                    .background(if (isSelected) SnowInk else GlassTint)
                    .border(1.dp, GlassRim, PlateShape)
                    .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(option) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) { Text(label(option), style = Klok.type.label, color = if (isSelected) SilhouetteInk else SnowInk) }
        }
    }
}
