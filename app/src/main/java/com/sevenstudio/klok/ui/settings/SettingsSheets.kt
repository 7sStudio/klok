package com.sevenstudio.klok.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.sevenstudio.klok.engine.PublicHolidayCalendar
import com.sevenstudio.klok.model.WeatherProvider
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.kit.KlokButton
import com.sevenstudio.klok.ui.kit.KlokField
import com.sevenstudio.klok.ui.kit.KlokIcons
import com.sevenstudio.klok.ui.kit.KlokSheet
import com.sevenstudio.klok.ui.kit.SettingRow
import com.sevenstudio.klok.ui.kit.WordButton
import com.sevenstudio.klok.ui.theme.Klok

@Composable
private fun Chosen(isChosen: Boolean) {
    if (isChosen) Icon(KlokIcons.Check, "Chosen", tint = Klok.colors.ink, modifier = Modifier.size(22.dp))
}

@Composable
internal fun HolidayCountrySheet(selectedCode: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val countries = remember(query) {
        PublicHolidayCalendar.SUPPORTED_COUNTRIES.filter {
            query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) || it.code.equals(query.trim(), ignoreCase = true)
        }
    }
    KlokSheet(
        title = "Holidays",
        onDismiss = onDismiss,
        modifier = Modifier.testTag(TestTags.SETTINGS_HOLIDAY_COUNTRY_SHEET),
    ) { close ->
        KlokField(query, { query = it }, "Country", leading = KlokIcons.Search)
        LazyColumn(Modifier.fillMaxWidth().height(380.dp).padding(top = 8.dp)) {
            if (query.isBlank()) {
                item {
                    SettingRow(
                        "Off",
                        onClick = { close { onSelect("") } },
                        modifier = Modifier.testTag(TestTags.holidayCountryChip("")),
                    ) { Chosen(selectedCode.isBlank()) }
                }
            }
            items(countries, key = { it.code }) { country ->
                SettingRow(
                    country.name,
                    onClick = { close { onSelect(country.code) } },
                    modifier = Modifier.testTag(TestTags.holidayCountryChip(country.code)),
                ) { Chosen(country.code.equals(selectedCode, ignoreCase = true)) }
            }
        }
    }
}

@Composable
internal fun WeatherSourceSheet(selected: WeatherProvider, onSelect: (WeatherProvider) -> Unit, onDismiss: () -> Unit) {
    KlokSheet("Source", onDismiss, Modifier.testTag(TestTags.SETTINGS_WEATHER_PROVIDER_SHEET)) { close ->
        for (provider in WeatherProvider.entries) {
            SettingRow(
                title = provider.displayName,
                detail = provider.subtitle,
                onClick = { close { onSelect(provider) } },
                modifier = Modifier.testTag(TestTags.weatherProviderOption(provider.name)),
            ) { Chosen(provider == selected) }
        }
    }
}

@Composable
internal fun WeatherPlaceSheet(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onOpenLocationSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    KlokSheet("Place", onDismiss, Modifier.testTag(TestTags.SETTINGS_WEATHER_CITY_SHEET)) { close ->
        val locate = { viewModel.useCurrentLocation(onResolved = { close {} }) }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) locate() else viewModel.onLocationPermissionDenied()
        }
        KlokButton(
            text = if (state.isLocatingCity) "Locating\u2026" else "Use my location",
            icon = KlokIcons.Pin,
            enabled = !state.isLocatingCity,
            onClick = {
                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED
                if (granted) locate() else permission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            },
            modifier = Modifier.fillMaxWidth().testTag(TestTags.SETTINGS_WEATHER_USE_LOCATION_BUTTON),
        )
        state.locationFeedback?.let { feedback ->
            Text(feedback.message, style = Klok.type.note, color = Klok.colors.alert, modifier = Modifier.padding(top = 10.dp))
            if (feedback.showOpenLocationSettings) WordButton("Open settings", onOpenLocationSettings)
        }
        KlokField(
            value = query,
            onValueChange = {
                query = it
                viewModel.searchWeatherCities(it)
            },
            placeholder = "City",
            leading = KlokIcons.Search,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { viewModel.searchWeatherCities(query, debounceMs = 0L) }),
            modifier = Modifier.padding(top = 12.dp),
        )
        // One height throughout, so the sheet does not jump while typing.
        Box(Modifier.fillMaxWidth().height(260.dp).padding(top = 8.dp)) {
            val cities = state.citySearchResults
            when {
                cities.isNotEmpty() -> LazyColumn {
                    items(cities, key = { "${it.latitude}_${it.longitude}" }) { city ->
                        SettingRow(city.name, detail = city.country, onClick = { close { viewModel.selectWeatherCity(city) } })
                    }
                }
                state.isSearchingCities -> Text("Searching\u2026", style = Klok.type.note, color = Klok.colors.dim)
                query.trim().length >= 2 -> Text("No match", style = Klok.type.note, color = Klok.colors.dim)
                state.settings.weatherCityName.isNotBlank() -> Column {
                    SettingRow(state.settings.weatherCityName, detail = null) {
                        WordButton("Remove", { close { viewModel.selectWeatherCity(null) } })
                    }
                }
            }
        }
    }
}
