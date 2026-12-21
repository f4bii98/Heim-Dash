package de.heimdash.ui.parcels

import androidx.compose.ui.res.stringResource
import de.heimdash.ui.AppText
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import de.heimdash.data.outForDeliveryOn
import de.heimdash.data.parcelWhen
import de.heimdash.data.receiverInitials
import de.heimdash.data.shortContents
import de.heimdash.ui.components.AppScaffold
import de.heimdash.ui.components.EdgeBackground
import de.heimdash.ui.components.SquircleShape
import de.heimdash.ui.components.pressable
import de.heimdash.ui.components.CircleIconButton
import de.heimdash.ui.faces.ParcelLogo
import de.heimdash.ui.faces.TileSettingsSheet
import de.heimdash.ui.faces.TileSettingsTarget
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
private val dayFormat get() = de.heimdash.ui.AppFormat.date("EEEdMMM")
private val eventFormat get() = de.heimdash.ui.AppFormat.date("EEEdMMMHm")
private val shortDay get() = de.heimdash.ui.AppFormat.date("dMMM")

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
    Box(modifier.fillMaxSize()) {
        AppScaffold(
            stringResource(R.string.parcel_title),
            Modifier.background(Brush.verticalGradient(listOf(Top, Bottom))),
            background = EdgeBackground.Solid(Top),
            titleColor = Color.White,
        ) { padding ->
            Row(Modifier.fillMaxSize().padding(padding).padding(horizontal = 40.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                LazyColumn(Modifier.weight(0.85f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item(key = "summary") { Summary(list, today) }
                    if (!Parcels.hasSource) item(key = "empty") { EmptyNote(Parcels.missingSourceText(stringResource(R.string.parcel_sensors_locked))) }
                    else if (list.isEmpty()) item(key = "empty") { EmptyNote(stringResource(R.string.parcel_none)) }
                    sections(list, today).forEach { (title, parcels) ->
                        item(key = "h-$title") { SectionTitle(title) }
                        items(parcels, key = { it.id }) { p -> ListRow(p, today, p.id == selected?.id) { selectedId = p.id } }
                    }
                }
                Box(Modifier.weight(1.15f).fillMaxHeight()) {
                    Crossfade(selected?.id, animationSpec = tween(200), label = "parcel") { id ->
                        list.firstOrNull { it.id == id }?.let { Detail(it, now) }
                    }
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
            p.delivered -> AppText.get(R.string.parcel_sec_delivered_today)
            p.outForDeliveryOn(today) -> AppText.get(R.string.parcel_sec_today)
            p.plannedDay == null -> AppText.get(R.string.parcel_sec_no_date)
            else -> when (ChronoUnit.DAYS.between(today, p.plannedDay)) {
                in Long.MIN_VALUE..0L -> AppText.get(R.string.parcel_sec_today)
                1L -> AppText.get(R.string.parcel_sec_tomorrow)
                in 2L..6L -> AppText.get(R.string.parcel_sec_this_week)
                else -> AppText.get(R.string.parcel_sec_later)
            }
        }
        groups.getOrPut(key) { mutableListOf() } += p
    }
    val order = listOf(AppText.get(R.string.parcel_sec_today), AppText.get(R.string.parcel_sec_tomorrow), AppText.get(R.string.parcel_sec_this_week), AppText.get(R.string.parcel_sec_later), AppText.get(R.string.parcel_sec_no_date), AppText.get(R.string.parcel_sec_delivered_today))
    return order.mapNotNull { k -> groups[k]?.let { k to it } }
}

/** Eine ruhige Zeile statt Kacheln mit Nullen: „2 kommen heute · 5 unterwegs · 1 zugestellt“. */
@Composable
private fun Summary(list: List<Parcel>, today: LocalDate) {
    val todayCount = list.count { !it.delivered && (it.outForDeliveryOn(today) || it.plannedDay?.let { d -> !d.isAfter(today) } == true) }
    val open = list.count { !it.delivered }
    val done = list.count { it.delivered }
    val parts = listOfNotNull(
        AppText.plural(R.plurals.parcel_arrive_today, todayCount, todayCount).takeIf { todayCount > 0 },
        AppText.get(R.string.parcel_n_on_the_way, open).takeIf { open > 0 },
        AppText.get(R.string.parcel_n_delivered_today, done).takeIf { done > 0 },
    )
    if (parts.isEmpty()) return
    Text(parts.joinToString(" · "), Modifier.padding(start = 6.dp, bottom = 4.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = if (todayCount > 0) Accent else HdColors.TextSecondary)
}

@Composable
private fun SectionTitle(title: String) {
    Text(title.uppercase(Locale.getDefault()), Modifier.padding(start = 6.dp, top = 10.dp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary)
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
        ParcelLogo(p, 1.25f)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                (if (showContents) shortContents(p.contents, max = 60) else null) ?: AppText.get(R.string.parcel_from_carrier, p.carrier),
                fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                parcelWhen(p, today) + " · " + p.sourceText, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                color = if (todayish) Accent else HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        if (p.delivered) Icon(painterResource(R.drawable.ic_check), AppText.get(R.string.parcel_delivered), tint = HdColors.SystemGreen, modifier = Modifier.size(22.dp))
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
                ParcelLogo(p, 1.7f)
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    // Woher es kommt zuerst: „Amazon-Bestellung · Versand mit DHL“.
                    Text(
                        p.shop?.let { shop -> if (shop == p.carrier) AppText.get(R.string.parcel_order_from, shop) else AppText.get(R.string.parcel_order_shipped_with, shop, p.carrier) } ?: AppText.get(R.string.parcel_shipped_with, p.carrier),
                        fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary, maxLines = 1,
                    )
                    Text(
                        (if (showContents) shortContents(p.items.firstOrNull() ?: p.contents, max = 70) else null) ?: AppText.get(R.string.parcel_from_shop, p.shop ?: p.carrier),
                        fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(headline(p, today), fontFamily = InterDisplay, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold, color = if (p.delivered) HdColors.SystemGreen else Accent)
            p.rawStatus?.takeIf { !p.delivered }?.let { Text(it, fontSize = 15.sp, color = HdColors.TextSecondary, maxLines = 2) }
            Spacer(Modifier.height(14.dp))
            Progress(step(p, today))
        }
        // Angaben und QR-Code nebeneinander, damit alles ohne Scrollen auf die Seite passt.
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DetailCard(Modifier.weight(1f)) {
                val ordered = listOfNotNull(
                    p.shop ?: p.seller,
                    p.seller?.takeIf { s -> p.shop != null && !s.lowercase(Locale.ROOT).startsWith(p.shop.lowercase(Locale.ROOT)) },
                    p.placedOn?.let { "am " + it.format(shortDay) },
                ).joinToString(" · ")
                val rows = listOfNotNull(
                    p.receiver?.let { AppText.get(R.string.parcel_for) to listOfNotNull(it, p.city).joinToString(" · ") },
                    AppText.get(R.string.parcel_delivery) to (p.plannedDay?.format(dayFormat)?.replace("..", ".")?.let { d -> listOfNotNull(d, p.window).joinToString(" · ") } ?: if (p.delivered) AppText.get(R.string.parcel_delivered) else AppText.get(R.string.parcel_no_slot)),
                    ordered.takeIf { it.isNotEmpty() }?.let { AppText.get(R.string.parcel_ordered) to it },
                    p.trackingId?.let { AppText.get(R.string.parcel_shipment) to it },
                )
                rows.forEachIndexed { i, (label, value) ->
                    if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.08f)))
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.width(96.dp), fontSize = 15.sp, color = HdColors.TextSecondary)
                        Text(value, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            p.url?.let { url ->
                Column(
                    Modifier.width(168.dp).clip(SquircleShape(24.dp)).background(Card).padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    QrCode(url, 124.dp)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.parcel_open_phone), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary)
                }
            }
        }
        // Nur die letzten drei Schritte; der Rest steht bei Amazon bzw. dem Paketdienst.
        if (p.events.isNotEmpty()) DetailCard(title = stringResource(R.string.parcel_history)) {
            val recent = p.events.take(3)
            recent.forEachIndexed { i, e -> EventRow(e.time, e.message, e.location, first = i == 0, last = i == recent.lastIndex) }
        }
        if (showContents && p.items.size > 1) DetailCard(title = stringResource(R.string.parcel_items_n, p.items.size)) {
            p.items.forEach { Text(shortContents(it, max = 80) ?: it, fontSize = 15.sp, color = Color.White.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 3.dp)) }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** Große Statuszeile: „Heute · 10–14 Uhr“, „Noch 4 Stopps“, „In 2 Tagen“, „Zugestellt · 15:22“. */
private fun headline(p: Parcel, today: LocalDate): String {
    if (p.delivered) return AppText.get(R.string.parcel_delivered) + (p.deliveredAt?.let { AppText.get(R.string.parcel_delivered_at, it.hour, it.minute) } ?: "")
    val day = p.plannedDay
    val head = when {
        p.outForDeliveryOn(today) -> p.stopsAway?.let { if (it == 0) AppText.get(R.string.parcel_driver_next) else AppText.plural(R.plurals.parcel_stops_away, it, it) } ?: AppText.get(R.string.parcel_out_for_delivery)
        day == null -> if (p.status == ParcelStatus.Registered) AppText.get(R.string.parcel_ordered) else AppText.get(R.string.parcel_on_the_way)
        else -> when (val n = ChronoUnit.DAYS.between(today, day)) {
            0L -> AppText.get(R.string.parcel_sec_today)
            1L -> AppText.get(R.string.parcel_sec_tomorrow)
            in 2L..Long.MAX_VALUE -> AppText.get(R.string.parcel_in_days, n)
            else -> AppText.get(R.string.parcel_delayed)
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
    val labels = listOf(AppText.get(R.string.parcel_ordered), AppText.get(R.string.parcel_shipped), AppText.get(R.string.parcel_out_for_delivery), AppText.get(R.string.parcel_delivered))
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
private fun DetailCard(modifier: Modifier = Modifier, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(SquircleShape(24.dp)).background(Card).padding(horizontal = 20.dp, vertical = 14.dp)) {
        if (title != null) {
            Text(title.uppercase(Locale.getDefault()), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary)
            Spacer(Modifier.height(10.dp))
        }
        content()
    }
}

/** Eintrag im Verlauf mit Punkt und Linie; der jüngste hervorgehoben. */
@Composable
private fun EventRow(time: LocalDateTime?, message: String, location: String?, first: Boolean, last: Boolean) {
    Row {
        Column(Modifier.width(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(top = 5.dp).size(10.dp).clip(CircleShape).background(if (first) Accent else Color.White.copy(alpha = 0.35f)))
            if (!last) Box(Modifier.width(2.dp).height(30.dp).background(Color.White.copy(alpha = 0.15f)))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.padding(bottom = if (last) 0.dp else 4.dp)) {
            Text(message, fontSize = 15.sp, fontWeight = if (first) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(
                time?.let { if (it.toLocalTime() == java.time.LocalTime.MIDNIGHT) it.toLocalDate().format(dayFormat) else it.format(eventFormat) }?.replace("..", "."),
                location,
            ).joinToString(" · ")
            if (meta.isNotEmpty()) Text(meta, fontSize = 13.sp, color = HdColors.TextSecondary, maxLines = 1)
        }
    }
}
