package de.heimdash.ui.faces

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.HomeAssistant
import de.heimdash.data.PlexStream
import de.heimdash.data.Reachability
import de.heimdash.data.ServerStatus
import de.heimdash.ui.components.SquircleShape
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.Inter
import de.heimdash.ui.theme.InterDisplay
import kotlinx.coroutines.delay

private val Top = Color(0xFF1E2430)
private val Bottom = Color(0xFF07090D)
private val Card = Color.White.copy(alpha = 0.08f)
private val Online = Color(0xFF34C759)
private val Offline = Color(0xFFFF453A)

/** Standard-Abstand der Abfragen: Erreichbarkeit und Streams aktualisieren sich alle paar Sekunden. */
private const val RefreshMs = 10_000L

/** Laufende Plex-Streams aus Home Assistant, alle [RefreshMs] neu gelesen. */
@Composable
internal fun rememberPlexStreams(): List<PlexStream> {
    var streams by remember { mutableStateOf<List<PlexStream>>(emptyList()) }
    LaunchedEffect(Unit) {
        while (true) {
            streams = ServerStatus.streams(HomeAssistant.entitiesOf("media_player"))
            delay(RefreshMs)
        }
    }
    return streams
}

/**
 * Widget „Plex“: klein und ohne Fläche. Oben die Zahl der Streams, darunter pro Stream Nutzer und Titel; ohne
 * Streams steht dort „Gerade schaut niemand“. Wie das Server-Face liest es die Player aus Home Assistant.
 */
@Composable
internal fun PlexWidget(accent: Color, h: Float) {
    val streams = rememberPlexStreams()
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        Text(stringResource(R.string.fdata_plex), fontSize = (h * 0.11f).sp, fontWeight = FontWeight.Bold, color = accent)
        Spacer(Modifier.height((h * 0.03f).dp))
        if (streams.isEmpty()) {
            Text(stringResource(R.string.server_idle), fontSize = (h * 0.085f).sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.7f), maxLines = 3)
        } else {
            Text("${streams.size}", fontFamily = InterDisplay, fontWeight = FontWeight.SemiBold, fontSize = (h * 0.34f).sp, lineHeight = (h * 0.36f).sp, color = Color.White)
            streams.take(3).forEach {
                Text(
                    listOf(it.user, it.title).filter { p -> p.isNotBlank() }.joinToString(" · "),
                    fontSize = (h * 0.075f).sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = if (it.playing) 0.85f else 0.5f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Face „Server“: oben Name und Erreichbarkeit der eingetragenen Adresse (TCP-Verbindung samt Antwortzeit), darunter
 * wer gerade über Plex schaut. Die Streams liefert die Plex-Integration von Home Assistant, die App fragt keinen
 * Plex-Server direkt. Ohne Adresse steht dort der Hinweis aufs Einrichten.
 */
@Composable
fun ServerFace(address: String) {
    var reach by remember { mutableStateOf<Reachability?>(null) }
    val streams = rememberPlexStreams()
    LaunchedEffect(address) {
        reach = null
        while (true) {
            if (address.isNotBlank()) reach = ServerStatus.check(address)
            delay(RefreshMs)
        }
    }
    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Top, Bottom))).padding(start = 44.dp, end = 44.dp, top = 90.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Text(stringResource(R.string.server_title), fontFamily = InterDisplay, fontSize = 44.sp, fontWeight = FontWeight.Bold, color = Color.White)
        StatusCard(address, reach)
        Text(stringResource(R.string.server_streams), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary)
        if (streams.isEmpty()) {
            Text(stringResource(R.string.server_idle), fontSize = 20.sp, color = HdColors.TextSecondary)
        } else {
            streams.take(5).forEach { StreamRow(it) }
        }
    }
}

@Composable
private fun StatusCard(address: String, reach: Reachability?) {
    Row(
        Modifier.fillMaxWidth().clip(SquircleShape(24.dp)).background(Card).padding(horizontal = 22.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val dot = when {
            address.isBlank() || reach == null -> HdColors.TextSecondary
            reach.reachable -> Online
            else -> Offline
        }
        Box(Modifier.size(16.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                when {
                    address.isBlank() -> stringResource(R.string.server_setup)
                    reach == null -> stringResource(R.string.server_checking)
                    reach.millis != null -> stringResource(R.string.server_online, reach.millis.toInt())
                    else -> stringResource(R.string.server_offline)
                },
                fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
            )
            if (address.isNotBlank()) Text(address, fontSize = 16.sp, color = HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun StreamRow(s: PlexStream) {
    Row(
        Modifier.fillMaxWidth().clip(SquircleShape(20.dp)).background(Card).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(s.title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(s.user, s.device).filter { it.isNotBlank() }.joinToString(" · "), fontSize = 15.sp, color = HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(10.dp).clip(CircleShape).background(if (s.playing) Online else HdColors.TextSecondary))
    }
}

/** Eingabefeld für die Serveradresse im Anpassen-Editor. */
@Composable
fun ServerAddressField(value: String, onChange: (String) -> Unit) {
    Column(Modifier.width(420.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.fillMaxWidth().clip(SquircleShape(18.dp)).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 20.dp, vertical = 16.dp)) {
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(fontFamily = Inter, color = Color.White, fontSize = 18.sp),
                cursorBrush = SolidColor(Color.White),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    if (value.isEmpty()) Text(stringResource(R.string.server_address_hint), fontSize = 18.sp, color = HdColors.TextSecondary.copy(alpha = 0.6f))
                    inner()
                },
            )
        }
        Text(stringResource(R.string.server_ha_note), fontSize = 14.sp, color = HdColors.TextSecondary)
    }
}
