package de.heimdash.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.data.HaStatus
import de.heimdash.data.HomeAssistant
import de.heimdash.data.WeatherPlace
import de.heimdash.data.WeatherService
import de.heimdash.data.WeatherSource
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter

private val updateFormat = DateTimeFormatter.ofPattern("HH:mm")

/** Wetterquelle wählen: Home Assistant, Open-Meteo oder automatisch, dazu Entität bzw. Ort. */
@Composable
internal fun WeatherSettings() {
    Section("Quelle") {
        val sources = WeatherSource.entries
        Segmented(sources.map { it.label }, sources.indexOf(WeatherService.source), onSelect = { WeatherService.selectSource(sources[it]) })
        Text(
            when (WeatherService.source) {
                WeatherSource.Auto -> "Nimmt das Wetter aus Home Assistant, wenn dort eine Wetter-Entität vorhanden ist, sonst Open-Meteo."
                WeatherSource.HomeAssistant -> "Nimmt eine `weather.*`-Entität, z. B. aus der Met.no-Integration, die Home Assistant von Haus aus einrichtet."
                WeatherSource.OpenMeteo -> "Kostenlos und ohne Konto, mit den Modellen u. a. des Deutschen Wetterdienstes."
            },
            fontSize = 15.sp, color = HdColors.TextSecondary,
        )
        Text(status(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
    if (WeatherService.source != WeatherSource.OpenMeteo && HomeAssistant.weatherEntities.size > 1) {
        Section("Wetter-Entität") {
            InsetGroup {
                val current = WeatherService.haEntity ?: HomeAssistant.weatherEntities.first().first
                HomeAssistant.weatherEntities.forEachIndexed { i, (id, name) ->
                    if (i > 0) GroupDivider()
                    ChoiceRow(name, id, selected = id == current, onClick = { WeatherService.selectEntity(id) })
                }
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
        searching = true
        scope.launch {
            results = runCatching { WeatherService.searchPlaces(text) }.getOrDefault(emptyList())
            searching = false
        }
    }
    Section("Ort für Open-Meteo") {
        val place = WeatherService.place
        Text(
            when {
                place != null -> "${place.name}${if (place.detail.isNotBlank()) ", ${place.detail}" else ""}"
                HomeAssistant.coordinates != null -> "Standort aus Home Assistant"
                else -> "Noch kein Ort gewählt"
            },
            fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
        )
        Field(text, { text = it }, "Ort suchen, z. B. Köln", KeyboardType.Text, onDone = ::search)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton(null, if (searching) "Suche …" else "Suchen", onClick = ::search, highlighted = true)
            if (place != null && HomeAssistant.coordinates != null) {
                PillButton(null, "Standort aus Home Assistant", onClick = { WeatherService.selectPlace(null) })
            }
        }
        results?.let { list ->
            if (list.isEmpty()) {
                Text("Kein Ort gefunden.", fontSize = 15.sp, color = HdColors.TextSecondary)
            } else {
                InsetGroup {
                    list.forEachIndexed { i, p ->
                        if (i > 0) GroupDivider()
                        ChoiceRow(p.name, p.detail, selected = p == place, onClick = {
                            WeatherService.selectPlace(p)
                            results = null
                            text = ""
                        })
                    }
                }
            }
        }
    }
    Text("Wetterdaten von Open-Meteo.com, lizenziert unter CC BY 4.0.", fontSize = 15.sp, color = HdColors.TextSecondary)
}

@Composable
private fun ChoiceRow(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(pressedScale = 0.98f, onClick = onClick).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            if (subtitle.isNotBlank()) Text(subtitle, fontSize = 15.sp, color = HdColors.TextSecondary)
        }
        Spacer(Modifier.width(12.dp))
        if (selected) CheckBadge(size = 26.dp)
    }
}

private fun status(): String {
    WeatherService.error?.let { return it }
    val effective = WeatherService.effectiveSource
    return when {
        effective == WeatherSource.HomeAssistant && HomeAssistant.status != HaStatus.Connected -> "Home Assistant ist nicht verbunden – es bleiben die zuletzt geladenen Werte."
        effective == WeatherSource.HomeAssistant && HomeAssistant.weatherEntities.isEmpty() -> "In Home Assistant gibt es keine Wetter-Entität."
        WeatherService.isDemo -> "Noch keine Wetterdaten – wähle einen Ort."
        else -> "Aktuell: ${WeatherService.provider?.label}" + (WeatherService.lastUpdate?.let { ", geladen um ${it.format(updateFormat)}" } ?: "")
    }
}
