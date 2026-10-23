package de.homedash.ui.faces

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import de.homedash.R
import de.homedash.data.HomeState
import de.homedash.ui.components.Wallpaper
import de.homedash.ui.components.glass
import de.homedash.ui.home.SceneChip
import de.homedash.ui.home.TileGrid
import de.homedash.ui.theme.HdColors
import de.homedash.ui.theme.HomeDashTheme
import de.homedash.ui.theme.InterDisplay
import de.homedash.ui.theme.LocalDimens
import de.homedash.ui.theme.SizeClass
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
private val dateFormat = DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN)

/** Aktuelle Zeit, aktualisiert genau zum Minutenwechsel. */
@Composable
fun rememberNow(): State<LocalDateTime> = produceState(LocalDateTime.now()) {
    while (true) {
        val now = LocalDateTime.now()
        value = now
        delay(60_000L - (now.second * 1000L + now.nano / 1_000_000L))
    }
}

@Composable
fun ClockFace(modifier: Modifier = Modifier) {
    val dimens = LocalDimens.current
    val now by rememberNow()
    val wide = dimens.sizeClass >= SizeClass.Expanded

    Row(
        modifier.fillMaxSize().padding(dimens.gutter * 2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                now.format(timeFormat),
                style = TextStyle(
                    fontFamily = InterDisplay,
                    fontWeight = FontWeight.Light,
                    fontSize = dimens.clockSize,
                    letterSpacing = (-0.03).em,
                    fontFeatureSettings = "tnum",
                    color = HdColors.TextPrimary,
                ),
            )
            Text(
                now.format(dateFormat),
                style = MaterialTheme.typography.headlineMedium,
                color = HdColors.TextSecondary,
            )
        }
        if (wide) {
            Column(Modifier.width(340.dp), verticalArrangement = Arrangement.spacedBy(dimens.gap)) {
                Widget(icon = R.drawable.ic_wb_sunny, title = "Wetter", value = "14°", detail = "Leicht bewölkt · Demo")
                Widget(icon = R.drawable.ic_calendar_month, title = "Nächster Termin", value = "18:30", detail = "Abendessen mit Freunden · Demo")
                Widget(icon = R.drawable.ic_timer, title = "Timer", value = "—", detail = "Keine Timer aktiv")
            }
        }
    }
}

@Composable
private fun Widget(icon: Int, title: String, value: String, detail: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(28.dp))
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(title, style = MaterialTheme.typography.labelLarge, color = HdColors.TextSecondary)
        }
        Spacer(Modifier.height(6.dp))
        Text(value, fontFamily = InterDisplay, fontWeight = FontWeight.SemiBold, fontSize = 34.sp, color = Color.White)
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = HdColors.TextSecondary)
    }
}

/** Face mit Lieblingsgeräten und Szenen – der schnelle Zugriff ohne App zu öffnen. */
@Composable
fun HomeFace(home: HomeState, modifier: Modifier = Modifier) {
    val dimens = LocalDimens.current
    val now by rememberNow()
    Column(
        modifier.fillMaxSize().padding(dimens.gutter * 2),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(greeting(now.hour), style = MaterialTheme.typography.headlineLarge)
        Text(now.format(timeFormat) + " · " + now.format(dateFormat), style = MaterialTheme.typography.bodyLarge, color = HdColors.TextSecondary)
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(dimens.gap)) {
            home.scenes.forEach { SceneChip(it.name, it.icon, onClick = { home.activate(it) }) }
        }
        Spacer(Modifier.height(dimens.gap * 2))
        TileGrid(
            devices = home.devices.filter { it.favorite },
            columns = (dimens.columns - 1).coerceAtLeast(2),
            onToggle = { home.toggle(it.id) },
            onOpenDetail = {},
            modifier = Modifier.widthIn(max = 900.dp),
        )
    }
}

private fun greeting(hour: Int) = when (hour) {
    in 5..10 -> "Guten Morgen"
    in 11..17 -> "Hallo"
    in 18..22 -> "Guten Abend"
    else -> "Gute Nacht"
}

@Preview(name = "Uhr", device = "spec:width=1280dp,height=800dp,dpi=320")
@Composable
private fun ClockFacePreview() {
    HomeDashTheme {
        Box(Modifier.fillMaxSize()) {
            Wallpaper(Modifier.fillMaxSize())
            ClockFace()
        }
    }
}
