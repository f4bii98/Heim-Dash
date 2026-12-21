package de.heimdash.ui.faces

import androidx.compose.ui.res.stringResource
import de.heimdash.ui.AppText
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import de.heimdash.R
import de.heimdash.data.AccessRules
import de.heimdash.data.EntityAccess
import de.heimdash.data.Parcel
import de.heimdash.data.ParcelRule
import de.heimdash.data.Parcels
import de.heimdash.data.normalizeName
import de.heimdash.data.ParcelStatus
import de.heimdash.data.carrierAccent
import de.heimdash.data.carrierMark
import de.heimdash.data.carrierName
import de.heimdash.data.outForDeliveryOn
import de.heimdash.data.receiverFirstName
import de.heimdash.data.parcelProgressText
import de.heimdash.data.parcelWhen
import de.heimdash.data.receiverInitials
import de.heimdash.data.parcelReceivers
import de.heimdash.data.pickupDayLabel
import de.heimdash.data.shortContents
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.InterDisplay

/**
 * Widget „Pakete“: am Zustelltag groß („Heute“ mit Zahl, Paketdienst, Zeitfenster und Stopps), sonst ruhig mit der
 * nächsten angekündigten Lieferung. Zeigt nur Sendungen an die im Editor gewählten Empfänger.
 */
@Composable
internal fun ParcelWidget(accent: Color, h: Float, lockedHint: String = AppText.get(R.string.face_parcel_locked_long)) {
    val now by rememberNow()
    val rule = Parcels.rule
    val notice = Parcels.notice(now)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        when {
            !Parcels.hasSource -> {
                Text(stringResource(R.string.face_parcels), fontSize = (h * 0.11f).sp, fontWeight = FontWeight.Bold, color = accent)
                Spacer(Modifier.height((h * 0.03f).dp))
                Text(
                    Parcels.missingSourceText(lockedHint),
                    fontSize = (h * 0.085f).sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.7f), maxLines = 3,
                )
            }
            notice.due -> DueToday(notice.open, notice.deliveredToday, rule.showContents, accent, h)
            notice.next.isNotEmpty() -> {
                Text(stringResource(R.string.face_next_parcel), fontSize = (h * 0.1f).sp, fontWeight = FontWeight.Bold, color = accent, maxLines = 1)
                Text(
                    pickupDayLabel(notice.nextDay!!, now.toLocalDate()), fontFamily = InterDisplay, fontWeight = FontWeight.SemiBold,
                    fontSize = (h * 0.17f).sp, lineHeight = (h * 0.2f).sp, maxLines = 1,
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = (h * 0.02f).dp)) {
                    Box(Modifier.size((h * 0.06f).dp).clip(CircleShape).background(Color(carrierAccent(notice.next.first().carrier).toInt())))
                    Spacer(Modifier.width((h * 0.03f).dp))
                    Text(
                        summary(notice.next, rule.showContents), fontSize = (h * 0.09f).sp, fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.8f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            else -> {
                Text(stringResource(R.string.face_parcels), fontSize = (h * 0.11f).sp, fontWeight = FontWeight.Bold, color = accent)
                Spacer(Modifier.height((h * 0.03f).dp))
                Text(stringResource(R.string.face_no_parcels), fontSize = (h * 0.1f).sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.7f), maxLines = 2)
            }
        }
    }
}

@Composable
private fun DueToday(open: List<Parcel>, delivered: List<Parcel>, showContents: Boolean, accent: Color, h: Float) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val tint = Color((open.ifEmpty { delivered }.firstOrNull()?.carrier?.let(::carrierAccent) ?: 0xFFC8955AL).toInt())
        Box(Modifier.size((h * 0.17f).dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_local_shipping), contentDescription = null, tint = Color.Black.copy(alpha = 0.75f), modifier = Modifier.size((h * 0.1f).dp))
        }
        Spacer(Modifier.width((h * 0.04f).dp))
        Text(stringResource(R.string.face_today), fontSize = (h * 0.13f).sp, fontWeight = FontWeight.Bold, color = accent, maxLines = 1)
    }
    Spacer(Modifier.height((h * 0.03f).dp))
    val main = open.ifEmpty { delivered }
    Text(
        if (main.size == 1) headline(main.first(), showContents) else stringResource(R.string.face_n_parcels, main.size),
        fontFamily = InterDisplay, fontWeight = FontWeight.SemiBold,
        fontSize = (h * 0.2f).sp, lineHeight = (h * 0.22f).sp, letterSpacing = (-0.01).em,
        maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
    Text(
        detail(open, delivered, showContents), fontSize = (h * 0.08f).sp, fontWeight = FontWeight.SemiBold,
        color = Color.White.copy(alpha = 0.75f), maxLines = 2, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = (h * 0.02f).dp),
    )
}

/** Große Zeile für ein einzelnes Paket: der Artikel, ohne Inhalt der Paketdienst. */
private fun headline(p: Parcel, showContents: Boolean) =
    (if (showContents) shortContents(p.contents) else null) ?: AppText.get(R.string.face_parcel_from, p.carrier)

/** Kleine Zeile darunter: was noch kommt (Stopps, Zeitfenster, Dienst) und was schon da ist. */
private fun detail(open: List<Parcel>, delivered: List<Parcel>, showContents: Boolean): String {
    val parts = mutableListOf<String>()
    if (open.isNotEmpty()) {
        parcelProgressText(open)?.let { parts += it }
        open.firstNotNullOfOrNull { it.window }?.let { parts += it }
        if (open.size == 1 && showContents && shortContents(open.first().contents) != null) parts += open.first().carrier
        else if (open.size > 1) parts += open.map { it.carrier }.distinct().joinToString(", ")
        if (open.any { it.pickup }) parts += AppText.get(R.string.face_pickup_point)
    }
    if (delivered.isNotEmpty()) parts += if (open.isEmpty()) {
        if (delivered.size == 1) AppText.get(R.string.face_delivered) else AppText.get(R.string.face_all_delivered)
    } else AppText.get(R.string.face_n_delivered, delivered.size)
    return parts.joinToString(" · ").ifEmpty { AppText.get(R.string.face_arrives_today) }
}

/** Kurzfassung für „Nächstes Paket“: ein Artikel oder die Zahl mit Diensten. */
private fun summary(list: List<Parcel>, showContents: Boolean): String =
    if (list.size == 1) {
        val p = list.first()
        (if (showContents) shortContents(p.contents) else null)?.let { "$it · ${p.carrier}" } ?: p.carrier
    } else AppText.get(R.string.face_n_parcels_carriers, list.size, list.map { it.carrier }.distinct().joinToString(", "))

/**
 * Einstellungen des Widgets „Pakete“ im Widget-Editor: an wen (mehrere möglich, ohne Auswahl alle) und ob der
 * Artikel zu sehen ist. Gesperrte Paket-Sensoren lassen sich hier direkt freigeben.
 */
@Composable
internal fun ParcelSettings() {
    val rule = Parcels.rule
    fun set(next: ParcelRule) = Parcels.update(next)
    val hidden = Parcels.hiddenSources
    if (hidden.isNotEmpty()) {
        Spacer(Modifier.height(14.dp))
        Text(
            stringResource(R.string.face_parcel_sensors_blocked), fontSize = 14.sp, color = HdColors.TextSecondary,
            textAlign = TextAlign.Center, modifier = Modifier.width(190.dp),
        )
        OptionPill(stringResource(R.string.face_allow), false) {
            val rules: AccessRules = EntityAccess.rules.value
            EntityAccess.update(rules.copy(entities = rules.entities + hidden))
        }
    }
    // Gewählte Namen bleiben sichtbar, auch wenn gerade kein Paket an sie unterwegs ist.
    val seen = parcelReceivers(Parcels.all)
    val names = (seen + rule.receivers.filter { r -> seen.none { normalizeName(it) == normalizeName(r) } }).sortedBy(::normalizeName)
    Spacer(Modifier.height(14.dp))
    Text(stringResource(R.string.face_for), fontSize = 15.sp, color = HdColors.TextSecondary)
    OptionPill(stringResource(R.string.face_pf_all), rule.receivers.isEmpty()) { set(rule.copy(receivers = emptySet())) }
    names.forEach { name ->
        val on = rule.receivers.any { normalizeName(it) == normalizeName(name) }
        OptionPill(name, on) {
            set(rule.copy(receivers = if (on) rule.receivers.filterTo(HashSet()) { normalizeName(it) != normalizeName(name) } else rule.receivers + name))
        }
    }
    Spacer(Modifier.height(14.dp))
    Text(stringResource(R.string.face_items), fontSize = 15.sp, color = HdColors.TextSecondary)
    OptionPill(stringResource(R.string.face_show), rule.showContents) { set(rule.copy(showContents = true)) }
    OptionPill(stringResource(R.string.face_hide), !rule.showContents) { set(rule.copy(showContents = false)) }
}

/**
 * Paket-Kachel des Home-Faces im Stil der Apple-Widgets: oben „Pakete“ mit Zahl, darunter so viele Sendungen, wie
 * Platz haben. Jede Zeile: Logo des Paketdiensts, Artikel, darunter wann es kommt („Heute“, „Morgen“, „in 2 T“,
 * Stopps, Zeitfenster) und rechts die Initialen des Empfängers. Was heute kommt, steht oben und ist farbig.
 */
@Composable
internal fun ParcelListTile(h: Float, w: Float, lockedHint: String) {
    val now by rememberNow()
    val rule = Parcels.rule
    // Etwas größer als der Maßstab der Kachelhöhe, damit die Schrift auf dem Face gut lesbar bleibt.
    val unit = h / 200f * 1.2f
    val pad = 14f * unit
    Column(Modifier.fillMaxSize().padding(horizontal = (pad * 1.05f).dp, vertical = pad.dp)) {
        val list = Parcels.list(now)
        val open = list.count { !it.delivered }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_local_shipping), null, tint = ParcelAccent, modifier = Modifier.size((15 * unit).dp))
            Spacer(Modifier.width((5 * unit).dp))
            Text(stringResource(R.string.face_parcels), fontSize = (14 * unit).sp, lineHeight = (17 * unit).sp, fontWeight = FontWeight.SemiBold, color = ParcelAccent, maxLines = 1, modifier = Modifier.weight(1f))
            if (open > 0) Text("$open", fontSize = (14 * unit).sp, lineHeight = (17 * unit).sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary, maxLines = 1)
        }
        Spacer(Modifier.height((7 * unit).dp))
        when {
            !Parcels.hasSource -> Text(
                Parcels.missingSourceText(lockedHint),
                fontSize = (14 * unit).sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary, maxLines = 4,
            )
            list.isEmpty() -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.face_no_parcels), fontSize = (15 * unit).sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary)
            }
            else -> {
                // Zeilen von etwa 37 dp bei 200 dp Kachelhöhe; reicht es nicht für alle, bleibt unten Platz für „+ 3“.
                val rowH = 37f * unit
                val room = h - pad * 2 - 24f * unit
                val shown = if (list.size <= (room / rowH).toInt()) list else list.take(((room - 15f * unit) / rowH).toInt().coerceAtLeast(1))
                Column(verticalArrangement = Arrangement.spacedBy((5 * unit).dp)) {
                    shown.forEach { p -> ParcelRow(p, now.toLocalDate(), rule.showContents, unit) }
                    if (list.size > shown.size) Text(
                        stringResource(R.string.face_plus_more, list.size - shown.size), fontSize = (12 * unit).sp, lineHeight = (14 * unit).sp, fontWeight = FontWeight.Medium,
                        color = HdColors.TextSecondary, modifier = Modifier.padding(start = (42 * unit).dp),
                    )
                }
            }
        }
    }
}

private val ParcelAccent = Color(0xFFE0B07A)

@Composable
private fun ParcelRow(p: Parcel, today: java.time.LocalDate, showContents: Boolean, unit: Float) {
    val todayish = !p.delivered && (p.outForDeliveryOn(today) || p.plannedDay == today)
    Row(verticalAlignment = Alignment.CenterVertically) {
        ParcelLogo(p, unit)
        Spacer(Modifier.width((8 * unit).dp))
        Column(Modifier.weight(1f)) {
            Text(
                (if (showContents) shortContents(p.contents, max = 60) else null) ?: AppText.get(R.string.face_parcel_from, p.carrier),
                fontSize = (14 * unit).sp, lineHeight = (17 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                parcelWhen(p, today),
                fontSize = (12.5f * unit).sp, lineHeight = (15 * unit).sp, fontWeight = FontWeight.Medium,
                color = if (todayish) ParcelAccent else HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width((6 * unit).dp))
        when {
            p.delivered -> Icon(painterResource(R.drawable.ic_check), AppText.get(R.string.face_delivered), tint = HdColors.SystemGreen, modifier = Modifier.size((17 * unit).dp))
            else -> p.receiver?.let { ReceiverChip(receiverInitials(it), unit) }
        }
    }
}

/** Initialen des Empfängers als kleine Marke („SN“), wie bei Apple die Kontakte. */
@Composable
internal fun ReceiverChip(initials: String, unit: Float) {
    Box(
        Modifier.size((22 * unit).dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(initials, fontSize = (9.5f * unit).sp, lineHeight = (10 * unit).sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.9f), maxLines = 1)
    }
}

/**
 * Logo einer Sendung: groß der Shop (etwa Amazon), liefert ein anderer Dienst, klein dessen Logo in der Ecke; ohne
 * bekannten Shop nur der Paketdienst.
 */
@Composable
internal fun ParcelLogo(p: Parcel, unit: Float) {
    val shop = p.shop
    Box {
        CarrierLogo(shop ?: p.carrier, unit)
        if (shop != null && shop != p.carrier) {
            Box(
                Modifier.align(Alignment.BottomEnd).offset(x = (7 * unit).dp, y = (6 * unit).dp)
                    .clip(RoundedCornerShape((5 * unit).dp)).background(Color.Black.copy(alpha = 0.55f)).padding((1.2f * unit).dp),
            ) { CarrierLogo(p.carrier, unit * 0.5f) }
        }
    }
}

/**
 * Logo des Paketdiensts auf einer kleinen Fläche in dessen Grundfarbe (Amazon, DPD, GLS, Hermes auf Weiß, DHL auf
 * Gelb); unbekannte Dienste mit Kürzel in ihrer Farbe.
 */
@Composable
internal fun CarrierLogo(carrier: String, unit: Float) {
    val logo = when (carrierName(carrier)) {
        "Amazon" -> R.drawable.logo_amazon
        "DHL" -> R.drawable.logo_dhl
        "DPD" -> R.drawable.logo_dpd
        "GLS" -> R.drawable.logo_gls
        "Hermes" -> R.drawable.logo_hermes
        else -> null
    }
    val mark = carrierMark(carrier)
    val back = when {
        logo == null -> Color(mark.background.toInt())
        carrierName(carrier) == "DHL" -> Color(0xFFFFCC00)
        else -> Color.White
    }
    Box(
        Modifier.width((34 * unit).dp).height((26 * unit).dp).clip(RoundedCornerShape((7 * unit).dp)).background(back),
        contentAlignment = Alignment.Center,
    ) {
        if (logo != null) {
            Image(
                painterResource(logo), contentDescription = carrierName(carrier),
                modifier = Modifier.fillMaxSize().padding(horizontal = (3 * unit).dp, vertical = ((if (logo == R.drawable.logo_amazon) 3f else 4f) * unit).dp),
            )
        } else {
            Text(mark.text, color = Color(mark.foreground.toInt()), fontWeight = FontWeight.Black, maxLines = 1, fontSize = (11 * unit).sp, letterSpacing = (-0.02).em)
        }
    }
}
