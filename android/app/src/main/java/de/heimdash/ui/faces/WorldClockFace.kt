package de.heimdash.ui.faces

import de.heimdash.ui.components.SquircleShape
import de.heimdash.ui.components.EdgeBackground
import de.heimdash.ui.components.AppScaffold
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.ui.theme.HeimDashTheme
import de.heimdash.ui.theme.InterDisplay
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import de.heimdash.ui.theme.Inter

private val Yellow = Color(0xFFFFD60A)
private val RowFill = Color(0xFF1C1C1E)
private val time = DateTimeFormatter.ofPattern("HH:mm")

private val cities = listOf(
    "New York" to "America/New_York",
    "London" to "Europe/London",
    "Dubai" to "Asia/Dubai",
    "Tokio" to "Asia/Tokyo",
    "Sydney" to "Australia/Sydney",
    "San Francisco" to "America/Los_Angeles",
)

/** Weltuhr: dunkel, gelber Titel, Städte in abgerundeten Zeilen, die eigene Zeit zuerst mit Standort-Marker. */
@Composable
fun WorldClockFace(modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(horizontal = 48.dp, vertical = 28.dp)
            .padding(bottom = LocalFaceSnowInset.current),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Weltuhr", color = Yellow, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        CityRows()
    }
}

/** Als App im gemeinsamen Rahmen: Titel neben dem Schließen-Kreuz, die Städte darunter. */
@Composable
fun WorldClockApp(modifier: Modifier = Modifier) {
    AppScaffold("Weltuhr", modifier.background(Color.Black), background = EdgeBackground.Solid(Color.Black), titleColor = Yellow) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 48.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { CityRows() }
    }
}

@Composable
private fun ColumnScope.CityRows() {
    val now by rememberNow()
    val here = ZoneId.systemDefault()
    // Kein Scrollen: die Zeilen teilen sich die Höhe, damit Wischen nach oben beim Startbildschirm bleibt.
    CityRow("Hier", here, now, here, Modifier.weight(1f), local = true)
    cities.forEach { (name, zone) -> CityRow(name, ZoneId.of(zone), now, here, Modifier.weight(1f)) }
}

@Composable
private fun CityRow(name: String, zone: ZoneId, now: LocalDateTime, here: ZoneId, modifier: Modifier, local: Boolean = false) {
    val localNow = now.atZone(here)
    val there: ZonedDateTime = localNow.withZoneSameInstant(zone)
    val hours = ChronoUnit.MINUTES.between(localNow.toLocalDateTime(), there.toLocalDateTime()) / 60f
    val day = when (ChronoUnit.DAYS.between(localNow.toLocalDate(), there.toLocalDate())) {
        0L -> "Heute"
        1L -> "Morgen"
        -1L -> "Gestern"
        else -> ""
    }
    val offset = when {
        local -> "Lokale Zeit"
        hours == 0f -> "$day, gleiche Zeit"
        else -> {
            val sign = if (hours > 0) "+" else "−"
            val abs = kotlin.math.abs(hours)
            val text = if (abs % 1f == 0f) "${abs.toInt()}" else "%.1f".format(java.util.Locale.GERMAN, abs)
            "$day, $sign$text Std."
        }
    }
    Row(
        modifier
            .fillMaxWidth()
            .background(RowFill, SquircleShape(22.dp))
            .padding(horizontal = 26.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(offset, fontSize = 16.sp, color = Color.White.copy(alpha = 0.55f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (local) {
                    Icon(painterResource(R.drawable.ic_near_me), null, tint = Yellow, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(name, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Text(
            there.format(time),
            style = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum"),
            fontFamily = InterDisplay,
            fontWeight = FontWeight.Light,
            fontSize = 54.sp,
            lineHeight = 56.sp,
        )
    }
}

@Preview(name = "Weltuhr", device = "spec:width=1280dp,height=800dp,dpi=320")
@Composable
private fun WorldClockFacePreview() {
    HeimDashTheme { WorldClockFace() }
}
