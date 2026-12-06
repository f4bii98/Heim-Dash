package de.heimdash.ui.parcels

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.Parcel
import de.heimdash.data.ParcelStatus
import de.heimdash.data.Parcels
import de.heimdash.data.normalizeName
import de.heimdash.data.outForDeliveryOn
import de.heimdash.data.parcelReceivers
import de.heimdash.data.parcelWhen
import de.heimdash.data.receiverInitials
import de.heimdash.data.shortContents
import de.heimdash.ui.components.AppScaffold
import de.heimdash.ui.components.EdgeBackground
import de.heimdash.ui.components.SquircleShape
import de.heimdash.ui.components.pressable
import de.heimdash.ui.faces.CarrierLogo
import de.heimdash.ui.faces.ReceiverChip
import de.heimdash.ui.faces.rememberNow
import de.heimdash.ui.settings.QrCode
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.InterDisplay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val Top = Color(0xFF3B2A1B)
private val Bottom = Color(0xFF120D09)
private val Card = Color.White.copy(alpha = 0.08f)
private val CardSelected = Color.White.copy(alpha = 0.18f)
private val Accent = Color(0xFFE0B07A)
private val dayFormat = DateTimeFormatter.ofPattern("EEE, d. MMM", Locale.GERMAN)
private val eventFormat = DateTimeFormatter.ofPattern("EEE d. MMM, HH:mm", Locale.GERMAN)

/**
 * Pakete-App im Stil der Wetter-App: warmer Verlauf, Glas-Karten. Links alle Sendungen nach Tagen gruppiert, oben
 * Zahlen und die Wahl, für wen; rechts die gewählte Sendung mit Status, Fortschritt, Angaben, Verlauf, Artikeln und
 * einem QR-Code, um sie auf dem Handy weiterzuverfolgen. Geöffnet über die Paket-Kachel, das Widget oder die
 * Live-Aktivität „Paket kommt“.
 */
@Composable
fun ParcelsApp(modifier: Modifier = Modifier) {
    val now by rememberNow()
    val today = now.toLocalDate()
    val list = Parcels.list(now)
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = list.firstOrNull { it.id == selectedId } ?: list.firstOrNull()
    AppScaffold(
        "Pakete",
        modifier.background(Brush.verticalGradient(listOf(Top, Bottom))),
        background = EdgeBackground.Solid(Top),
        titleColor = Color.White,
    ) { padding ->
        Row(Modifier.fillMaxSize().padding(padding).padding(horizontal = 40.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            LazyColumn(Modifier.weight(0.9f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item(key = "summary") { Summary(list, today) }
                item(key = "filter") { ReceiverFilter() }
                if (!Parcels.hasSource) item(key = "empty") { EmptyNote(if (Parcels.hiddenSources.isNotEmpty()) "Die Paket-Sensoren sind gesperrt. Lange auf die Paket-Kachel drücken und freigeben." else "In Home Assistant die Amazon- oder DHL-Integration einrichten.") }
                else if (list.isEmpty()) item(key = "empty") { EmptyNote("Keine Pakete unterwegs.") }
                sections(list, today).forEach { (title, parcels) ->
                    item(key = "h-$title") { SectionTitle(title) }
                    items(parcels, key = { it.id }) { p -> ListRow(p, today, p.id == selected?.id) { selectedId = p.id } }
                }
            }
            Box(Modifier.weight(1.1f).fillMaxHeight()) {
                Crossfade(selected?.id, animationSpec = tween(200), label = "parcel") { id ->
                    list.firstOrNull { it.id == id }?.let { Detail(it, now) }
                }
            }
        }
    }
}

/** Gruppen der Liste: Heute, Morgen, Diese Woche, Später, Ohne Datum, Heute zugestellt. */
private fun sections(list: List<Parcel>, today: LocalDate): List<Pair<String, List<Parcel>>> {
    val groups = LinkedHashMap<String, MutableList<Parcel>>()
    list.forEach { p ->
        val key = when {
            p.delivered -> "Heute zugestellt"
            p.outForDeliveryOn(today) -> "Heute"
            p.plannedDay == null -> "Ohne Datum"
            else -> when (ChronoUnit.DAYS.between(today, p.plannedDay)) {
                in Long.MIN_VALUE..0L -> "Heute"
                1L -> "Morgen"
                in 2L..6L -> "Diese Woche"
                else -> "Später"
            }
        }
        groups.getOrPut(key) { mutableListOf() } += p
    }
    val order = listOf("Heute", "Morgen", "Diese Woche", "Später", "Ohne Datum", "Heute zugestellt")
    return order.mapNotNull { k -> groups[k]?.let { k to it } }
}

@Composable
private fun Summary(list: List<Parcel>, today: LocalDate) {
    val todayCount = list.count { !it.delivered && (it.outForDeliveryOn(today) || it.plannedDay?.let { d -> !d.isAfter(today) } == true) }
    val open = list.count { !it.delivered }
    val done = list.count { it.delivered }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Stat("$todayCount", "kommen heute", Modifier.weight(1f), highlight = todayCount > 0)
        Stat("$open", "unterwegs", Modifier.weight(1f))
        Stat("$done", "heute zugestellt", Modifier.weight(1f))
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier, highlight: Boolean = false) {
    Column(modifier.clip(SquircleShape(22.dp)).background(Card).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(value, fontFamily = InterDisplay, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold, color = if (highlight) Accent else Color.White)
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary, maxLines = 1)
    }
}

/** Für wen: „Alle“ oder einzelne Empfänger; dieselbe Wahl wie bei Kachel und Live-Aktivität. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReceiverFilter() {
    val rule = Parcels.rule
    val names = parcelReceivers(Parcels.all).let { seen -> (seen + rule.receivers.filter { r -> seen.none { normalizeName(it) == normalizeName(r) } }).sortedBy(::normalizeName) }
    if (names.size < 2) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
        FilterChip("Alle", rule.receivers.isEmpty()) { Parcels.update(rule.copy(receivers = emptySet())) }
        names.forEach { name ->
            val on = rule.receivers.any { normalizeName(it) == normalizeName(name) }
            FilterChip(name, on) {
                Parcels.update(rule.copy(receivers = if (on) rule.receivers.filterTo(HashSet()) { normalizeName(it) != normalizeName(name) } else rule.receivers + name))
            }
        }
    }
}

@Composable
private fun FilterChip(label: String, active: Boolean, onClick: () -> Unit) {
    Text(
        label,
        Modifier.clip(CircleShape).background(if (active) Color.White else Card).pressable(onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp),
        fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (active) Color(0xFF1A130D) else Color.White,
    )
}

@Composable
private fun SectionTitle(title: String) {
    Text(title.uppercase(Locale.GERMAN), Modifier.padding(start = 6.dp, top = 10.dp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary)
}

@Composable
private fun EmptyNote(text: String) {
    Text(text, Modifier.clip(SquircleShape(22.dp)).background(Card).fillMaxWidth().padding(20.dp), fontSize = 16.sp, color = HdColors.TextSecondary)
}

@Composable
private fun ListRow(p: Parcel, today: LocalDate, selected: Boolean, onClick: () -> Unit) {
    val fill by animateColorAsState(if (selected) CardSelected else Card, tween(180), label = "row")
    val showContents = Parcels.rule.showContents
    val todayish = !p.delivered && (p.outForDeliveryOn(today) || p.plannedDay == today)
    Row(
        Modifier.fillMaxWidth().clip(SquircleShape(20.dp)).background(fill).pressable(pressedScale = 0.98f, onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CarrierLogo(p.carrier, 1.25f)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                (if (showContents) shortContents(p.contents, max = 60) else null) ?: "Paket von ${p.carrier}",
                fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                parcelWhen(p, today) + " · " + p.carrier, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                color = if (todayish) Accent else HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        if (p.delivered) Icon(painterResource(R.drawable.ic_check), "Zugestellt", tint = HdColors.SystemGreen, modifier = Modifier.size(22.dp))
        else p.receiver?.let { ReceiverChip(receiverInitials(it), 1.3f) }
    }
}

// ---------------------------------------------------------------- Detail

@Composable
private fun Detail(p: Parcel, now: LocalDateTime) {
    val today = now.toLocalDate()
    val showContents = Parcels.rule.showContents
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DetailCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CarrierLogo(p.carrier, 2f)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.carrier, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary)
                    p.seller?.let { Text("von $it", fontSize = 14.sp, color = HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                p.receiver?.let { ReceiverChip(receiverInitials(it), 1.6f) }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                (if (showContents) p.items.firstOrNull() ?: p.contents else null) ?: "Paket von ${p.carrier}",
                fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(14.dp))
            Text(headline(p, today), fontFamily = InterDisplay, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold, color = if (p.delivered) HdColors.SystemGreen else Accent)
            p.rawStatus?.takeIf { !p.delivered }?.let { Text(it, fontSize = 15.sp, color = HdColors.TextSecondary, maxLines = 2) }
            Spacer(Modifier.height(16.dp))
            Progress(step(p, today))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            InfoTile("Für", p.receiver ?: "–", p.city, Modifier.weight(1f))
            InfoTile("Lieferung", p.plannedDay?.format(dayFormat)?.replace("..", ".") ?: if (p.delivered) "Zugestellt" else "Noch offen", p.window, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            InfoTile("Sendung", p.carrier, p.trackingId, Modifier.weight(1f))
            InfoTile("Bestellt", p.placedOn?.format(dayFormat)?.replace("..", ".") ?: "–", p.orderId, Modifier.weight(1f))
        }
        if (p.events.isNotEmpty()) DetailCard(title = "Verlauf") {
            p.events.forEachIndexed { i, e -> EventRow(e.time, e.message, e.location, first = i == 0, last = i == p.events.lastIndex) }
        }
        if (showContents && p.items.size > 1) DetailCard(title = "Artikel · ${p.items.size}") {
            p.items.forEach { Text("• $it", fontSize = 15.sp, lineHeight = 20.sp, modifier = Modifier.padding(vertical = 3.dp)) }
        }
        p.url?.let { url ->
            DetailCard(title = "Auf dem Handy verfolgen") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    QrCode(url, 132.dp)
                    Spacer(Modifier.width(16.dp))
                    Text("Mit der Kamera scannen, um die Sendung bei ${p.carrier} zu öffnen.", fontSize = 15.sp, color = HdColors.TextSecondary)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** Große Statuszeile: „Heute · 10–14 Uhr“, „Noch 4 Stopps“, „In 2 Tagen“, „Zugestellt · 15:22“. */
private fun headline(p: Parcel, today: LocalDate): String {
    if (p.delivered) return "Zugestellt" + (p.deliveredAt?.let { " · %d:%02d Uhr".format(it.hour, it.minute) } ?: "")
    val day = p.plannedDay
    val head = when {
        p.outForDeliveryOn(today) -> p.stopsAway?.let { if (it == 0) "Fahrer ist als Nächstes hier" else "Noch $it ${if (it == 1) "Stopp" else "Stopps"}" } ?: "In Zustellung"
        day == null -> if (p.status == ParcelStatus.Registered) "Bestellt" else "Unterwegs"
        else -> when (val n = ChronoUnit.DAYS.between(today, day)) {
            0L -> "Heute"
            1L -> "Morgen"
            in 2L..Long.MAX_VALUE -> "In $n Tagen"
            else -> "Verspätet"
        }
    }
    return listOfNotNull(head, p.window).joinToString(" · ")
}

/** Schritt im Fortschritt: Bestellt, Versandt, In Zustellung, Zugestellt. */
private fun step(p: Parcel, today: LocalDate): Int = when {
    p.delivered -> 3
    p.outForDeliveryOn(today) -> 2
    p.status == ParcelStatus.InTransit || p.status == ParcelStatus.OutForDelivery -> 1
    else -> 0
}

@Composable
private fun Progress(current: Int) {
    val labels = listOf("Bestellt", "Versandt", "In Zustellung", "Zugestellt")
    Column {
        Row(Modifier.fillMaxWidth().height(14.dp), verticalAlignment = Alignment.CenterVertically) {
            labels.indices.forEach { i ->
                val reached = i <= current
                Box(Modifier.size(if (i == current) 14.dp else 10.dp).clip(CircleShape).background(if (reached) Accent else Color.White.copy(alpha = 0.2f)))
                if (i < labels.lastIndex) Box(Modifier.weight(1f).height(4.dp).padding(horizontal = 4.dp).clip(CircleShape).background(if (i < current) Accent else Color.White.copy(alpha = 0.15f)))
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            labels.forEachIndexed { i, l ->
                Text(l, fontSize = 13.sp, fontWeight = if (i == current) FontWeight.SemiBold else FontWeight.Medium, color = if (i == current) Accent else HdColors.TextSecondary)
            }
        }
    }
}

@Composable
private fun DetailCard(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(SquircleShape(24.dp)).background(Card).padding(horizontal = 20.dp, vertical = 16.dp)) {
        if (title != null) {
            Text(title.uppercase(Locale.GERMAN), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary)
            Spacer(Modifier.height(10.dp))
        }
        content()
    }
}

@Composable
private fun InfoTile(title: String, value: String, sub: String?, modifier: Modifier) {
    Column(modifier.clip(SquircleShape(22.dp)).background(Card).padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(title.uppercase(Locale.GERMAN), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary)
        Spacer(Modifier.height(6.dp))
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        sub?.let { Text(it, fontSize = 14.sp, color = HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

/** Eintrag im Verlauf mit Punkt und Linie; der jüngste hervorgehoben. */
@Composable
private fun EventRow(time: LocalDateTime?, message: String, location: String?, first: Boolean, last: Boolean) {
    Row {
        Column(Modifier.width(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(top = 5.dp).size(10.dp).clip(CircleShape).background(if (first) Accent else Color.White.copy(alpha = 0.35f)))
            if (!last) Box(Modifier.width(2.dp).height(38.dp).background(Color.White.copy(alpha = 0.15f)))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.padding(bottom = if (last) 0.dp else 8.dp)) {
            Text(message, fontSize = 15.sp, fontWeight = if (first) FontWeight.SemiBold else FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(
                time?.let { if (it.toLocalTime() == java.time.LocalTime.MIDNIGHT) it.toLocalDate().format(dayFormat) else it.format(eventFormat) }?.replace("..", "."),
                location,
            ).joinToString(" · ")
            if (meta.isNotEmpty()) Text(meta, fontSize = 13.sp, color = HdColors.TextSecondary, maxLines = 1)
        }
    }
}
