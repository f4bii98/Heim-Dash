package de.heimdash.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import de.heimdash.data.HaStatus
import de.heimdash.data.HomeAssistant
import de.heimdash.data.WeatherPlace
import de.heimdash.data.WeatherService
import de.heimdash.data.WeatherSource
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter

private val updateFormat = DateTimeFormatter.ofPattern("HH:mm")

/** Wetterquelle wählen: Home Assistant, Open-Meteo oder automatisch, dazu Entität bzw. Ort. */
@Composable
internal fun WeatherSettings() {
    val problem = problem()
    RowSection("Quelle") {
        val sources = WeatherSource.entries
        PickerRow("Wetter von", sources.map { it.label }, sources.indexOf(WeatherService.source), onSelect = { WeatherService.selectSource(sources[it]) },
            optionIcons = sources.map { when (it) { WeatherSource.Auto -> Sym.Auto; WeatherSource.HomeAssistant -> Sym.HomeAssistant; WeatherSource.OpenMeteo -> Sym.OpenMeteo } })
        RowDivider()
        ValueRow("Stand", problem ?: WeatherService.lastUpdate?.let { "Aktualisiert um ${it.format(updateFormat)}" } ?: "–", error = problem != null, icon = Sym.Updated)
    }
    if (WeatherService.source != WeatherSource.OpenMeteo && HomeAssistant.weatherEntities.size > 1) {
        RowSection("Wetter-Entität") {
            val current = WeatherService.haEntity ?: HomeAssistant.weatherEntities.first().first
            HomeAssistant.weatherEntities.forEachIndexed { i, (id, name) ->
                if (i > 0) RowDivider()
                ChoiceRow(name, id, selected = id == current, icon = Sym.HomeAssistant, onClick = { WeatherService.selectEntity(id) })
            }
        }
    }
    if (WeatherService.source != WeatherSource.HomeAssistant) PlaceSection()
}

@Composable
private fun PlaceSection() {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<WeatherPlace>?>(null) }
    var searching by remember { mutableStateOf(false) }
    fun search() {
        if (text.isBlank()) return
        searching = true
        scope.launch {
            results = runCatching { WeatherService.searchPlaces(text) }.getOrDefault(emptyList())
            searching = false
        }
    }
    RowSection("Ort") {
        val place = WeatherService.place
        ValueRow(
            "Wetter für",
            when {
                place != null -> "${place.name}${if (place.detail.isNotBlank()) ", ${place.detail}" else ""}"
                HomeAssistant.coordinates != null -> "Standort aus Home Assistant"
                else -> "Standort des Tablets"
            },
            icon = Sym.Place,
        ) {
            if (place != null && HomeAssistant.coordinates != null) {
                PillButton(null, "Zurücksetzen", onClick = { WeatherService.selectPlace(null) })
            }
        }
        RowDivider()
        InputRow {
            Field(text, { text = it }, "Anderen Ort suchen, z. B. Köln", KeyboardType.Text, onDone = ::search)
            ButtonRow { PillButton(null, if (searching) "Sucht …" else "Suchen", onClick = ::search, highlighted = text.isNotBlank()) }
        }
        results?.let { list ->
            RowDivider()
            if (list.isEmpty()) EmptyRow("Kein Ort gefunden")
            list.forEachIndexed { i, p ->
                if (i > 0) RowDivider()
                ChoiceRow(p.name, p.detail, selected = p == place, onClick = {
                    WeatherService.selectPlace(p)
                    results = null
                    text = ""
                })
            }
        }
    }
}

private fun problem(): String? {
    WeatherService.error?.let { return it }
    val effective = WeatherService.effectiveSource
    return when {
        effective == WeatherSource.HomeAssistant && HomeAssistant.status != HaStatus.Connected -> "Home Assistant nicht verbunden"
        effective == WeatherSource.HomeAssistant && HomeAssistant.weatherEntities.isEmpty() -> "Keine Wetter-Entität in Home Assistant"
        WeatherService.isDemo -> "Kein Ort, zeigt Beispieldaten"
        else -> null
    }
}
