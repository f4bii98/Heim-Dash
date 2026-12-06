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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
internal fun ParcelWidget(accent: Color, h: Float, lockedHint: String = "Paket-Sensoren freigeben: lange drücken, Anpassen, Widgets") {
    val now by rememberNow()
    val rule = Parcels.rule
    val notice = Parcels.notice(now)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        when {
            !Parcels.hasSource -> {
                Text("Pakete", fontSize = (h * 0.11f).sp, fontWeight = FontWeight.Bold, color = accent)
                Spacer(Modifier.height((h * 0.03f).dp))
                Text(
                    if (Parcels.hiddenSources.isNotEmpty()) lockedHint
                    else "In Home Assistant die Amazon- oder DHL-Integration einrichten",
                    fontSize = (h * 0.085f).sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.7f), maxLines = 3,
                )
            }
            notice.due -> DueToday(notice.open, notice.deliveredToday, rule.showContents, accent, h)
            notice.next.isNotEmpty() -> {
                Text("Nächstes Paket", fontSize = (h * 0.1f).sp, fontWeight = FontWeight.Bold, color = accent, maxLines = 1)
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
                Text("Pakete", fontSize = (h * 0.11f).sp, fontWeight = FontWeight.Bold, color = accent)
                Spacer(Modifier.height((h * 0.03f).dp))
                Text("Keine Pakete unterwegs", fontSize = (h * 0.1f).sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.7f), maxLines = 2)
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
        Text("Heute", fontSize = (h * 0.13f).sp, fontWeight = FontWeight.Bold, color = accent, maxLines = 1)
    }
    Spacer(Modifier.height((h * 0.03f).dp))
    val main = open.ifEmpty { delivered }
    Text(
        if (main.size == 1) headline(main.first(), showContents) else "${main.size} Pakete",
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
    (if (showContents) shortContents(p.contents) else null) ?: "Paket von ${p.carrier}"

/** Kleine Zeile darunter: was noch kommt (Stopps, Zeitfenster, Dienst) und was schon da ist. */
private fun detail(open: List<Parcel>, delivered: List<Parcel>, showContents: Boolean): String {
    val parts = mutableListOf<String>()
    if (open.isNotEmpty()) {
        parcelProgressText(open)?.let { parts += it }
        open.firstNotNullOfOrNull { it.window }?.let { parts += it }
        if (open.size == 1 && showContents && shortContents(open.first().contents) != null) parts += open.first().carrier
        else if (open.size > 1) parts += open.map { it.carrier }.distinct().joinToString(", ")
        if (open.any { it.pickup }) parts += "Abholstelle"
    }
    if (delivered.isNotEmpty()) parts += if (open.isEmpty()) {
        if (delivered.size == 1) "Zugestellt" else "Alle zugestellt"
    } else "${delivered.size} schon zugestellt"
    return parts.joinToString(" · ").ifEmpty { "Kommt heute" }
}

/** Kurzfassung für „Nächstes Paket“: ein Artikel oder die Zahl mit Diensten. */
private fun summary(list: List<Parcel>, showContents: Boolean): String =
    if (list.size == 1) {
        val p = list.first()
        (if (showContents) shortContents(p.contents) else null)?.let { "$it · ${p.carrier}" } ?: p.carrier
    } else "${list.size} Pakete · ${list.map { it.carrier }.distinct().joinToString(", ")}"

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
            "Paket-Sensoren aus Home Assistant sind gesperrt", fontSize = 14.sp, color = HdColors.TextSecondary,
            textAlign = TextAlign.Center, modifier = Modifier.width(190.dp),
        )
        OptionPill("Freigeben", false) {
            val rules: AccessRules = EntityAccess.rules.value
            EntityAccess.update(rules.copy(entities = rules.entities + hidden))
        }
    }
    // Gewählte Namen bleiben sichtbar, auch wenn gerade kein Paket an sie unterwegs ist.
    val seen = parcelReceivers(Parcels.all)
    val names = (seen + rule.receivers.filter { r -> seen.none { normalizeName(it) == normalizeName(r) } }).sortedBy(::normalizeName)
    Spacer(Modifier.height(14.dp))
    Text("Für", fontSize = 15.sp, color = HdColors.TextSecondary)
    OptionPill("Alle", rule.receivers.isEmpty()) { set(rule.copy(receivers = emptySet())) }
    names.forEach { name ->
        val on = rule.receivers.any { normalizeName(it) == normalizeName(name) }
        OptionPill(name, on) {
            set(rule.copy(receivers = if (on) rule.receivers.filterTo(HashSet()) { normalizeName(it) != normalizeName(name) } else rule.receivers + name))
        }
    }
    Spacer(Modifier.height(14.dp))
    Text("Artikel", fontSize = 15.sp, color = HdColors.TextSecondary)
    OptionPill("Anzeigen", rule.showContents) { set(rule.copy(showContents = true)) }
    OptionPill("Ausblenden", !rule.showContents) { set(rule.copy(showContents = false)) }
}

/**
 * Paket-Kachel des Home-Faces im Stil der Apple-Widgets: oben „Pakete“ mit Zahl, darunter so viele Sendungen, wie
 * Platz haben. Jede Zeile mit runder Plakette des Paketdiensts, Artikel und darunter Tag, Zeitfenster bzw. Stopps,
 * Dienst und Empfänger. Was heute kommt, steht oben und ist farbig markiert; heute Zugestelltes mit Haken am Ende.
 */
@Composable
internal fun ParcelListTile(h: Float, w: Float, lockedHint: String) {
    val now by rememberNow()
    val rule = Parcels.rule
    val unit = h / 200f
    val pad = 16f * unit
    Column(Modifier.fillMaxSize().padding(horizontal = (pad * 1.1f).dp, vertical = pad.dp)) {
        val list = Parcels.list(now)
        val open = list.count { !it.delivered }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_local_shipping), null, tint = ParcelAccent, modifier = Modifier.size((17 * unit).dp))
            Spacer(Modifier.width((6 * unit).dp))
            Text("Pakete", fontSize = (15 * unit).sp, fontWeight = FontWeight.SemiBold, color = ParcelAccent, maxLines = 1, modifier = Modifier.weight(1f))
            if (open > 0) Text("$open unterwegs", fontSize = (13 * unit).sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary, maxLines = 1)
        }
        Spacer(Modifier.height((8 * unit).dp))
        when {
            !Parcels.hasSource -> Text(
                if (Parcels.hiddenSources.isNotEmpty()) lockedHint else "In Home Assistant die Amazon- oder DHL-Integration einrichten",
                fontSize = (15 * unit).sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary, maxLines = 4,
            )
            list.isEmpty() -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text("Keine Pakete unterwegs", fontSize = (16 * unit).sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary)
            }
            else -> {
                // Zeilen von etwa 40 dp (Plakette und Abstand, bei 200 dp Kachelhöhe), so viele wie unter die Kopfzeile
                // passen; reicht es nicht für alle, bleibt unten Platz für „+ 3 weitere“.
                val rowH = 40f * unit
                val room = h - pad * 2 - 25f * unit
                val all = (room / rowH).toInt()
                val shown = if (list.size <= all) list else list.take(((room - 16f * unit) / rowH).toInt().coerceAtLeast(1))
                Column(verticalArrangement = Arrangement.spacedBy((6 * unit).dp)) {
                    shown.forEach { p -> ParcelRow(p, now.toLocalDate(), rule.showContents, unit, wide = w > h * 1.4f) }
                    if (list.size > shown.size) Text(
                        "+ ${list.size - shown.size} weitere", fontSize = (13 * unit).sp, fontWeight = FontWeight.Medium,
                        color = HdColors.TextSecondary, modifier = Modifier.padding(start = (42 * unit).dp),
                    )
                }
            }
        }
    }
}

private val ParcelAccent = Color(0xFFE0B07A)

@Composable
private fun ParcelRow(p: Parcel, today: java.time.LocalDate, showContents: Boolean, unit: Float, wide: Boolean) {
    val todayish = !p.delivered && (p.outForDeliveryOn(today) || p.plannedDay == today)
    Row(verticalAlignment = Alignment.CenterVertically) {
        CarrierBadge(p.carrier, (34 * unit).dp, unit)
        Spacer(Modifier.width((10 * unit).dp))
        Column(Modifier.weight(1f)) {
            Text(
                (if (showContents) shortContents(p.contents, max = if (wide) 44 else 24) else null) ?: "Paket von ${p.carrier}",
                fontSize = (15 * unit).sp, lineHeight = (18 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                rowDetail(p, today, wide),
                fontSize = (13 * unit).sp, lineHeight = (16 * unit).sp, fontWeight = FontWeight.Medium,
                color = if (todayish) ParcelAccent else HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (p.delivered) Icon(painterResource(R.drawable.ic_check), "Zugestellt", tint = HdColors.SystemGreen, modifier = Modifier.size((18 * unit).dp))
    }
}

/** „Heute · 10–14 Uhr · DHL · Silke“, „Noch 3 Stopps · Amazon“, „Übermorgen · Amazon · Leon“, „Zugestellt“. */
private fun rowDetail(p: Parcel, today: java.time.LocalDate, wide: Boolean): String {
    val parts = mutableListOf<String>()
    when {
        p.delivered -> parts += "Zugestellt"
        p.outForDeliveryOn(today) -> parts += parcelProgressText(listOf(p)) ?: "In Zustellung"
        p.plannedDay != null -> parts += pickupDayLabel(p.plannedDay!!, today)
        p.status == ParcelStatus.Registered -> parts += "Bestellt"
        else -> parts += "Unterwegs"
    }
    if (!p.delivered) p.window?.let { parts += it }
    if (wide) parts += p.carrier
    p.receiverFirstName?.let { parts += it }
    return parts.joinToString(" · ")
}

/** Runde Plakette mit dem Kürzel des Paketdiensts in dessen Farben („a“ für Amazon, „DHL“, „DPD“ …). */
@Composable
private fun CarrierBadge(carrier: String, size: androidx.compose.ui.unit.Dp, unit: Float) {
    val mark = carrierMark(carrier)
    Box(Modifier.size(size).clip(CircleShape).background(Color(mark.background.toInt())), contentAlignment = Alignment.Center) {
        if (carrierName(carrier) == "Amazon") {
            AmazonMark(Modifier.fillMaxSize(), unit)
            return@Box
        }
        Text(
            mark.text, color = Color(mark.foreground.toInt()), fontWeight = FontWeight.Black, maxLines = 1,
            fontSize = ((if (mark.text.length > 2) 10.5f else if (mark.text.length == 2) 13f else 19f) * unit).sp,
            letterSpacing = (-0.02).em,
        )
    }
}

/** Amazon-Zeichen wie im App-Symbol: weißes „a“, darunter der orange Lächeln-Pfeil. */
@Composable
private fun AmazonMark(modifier: Modifier, unit: Float) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Text(
            "a", color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1,
            fontSize = (19 * unit).sp, lineHeight = (19 * unit).sp,
            modifier = Modifier.offset(y = (-3.5f * unit).dp),
        )
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val s = size.minDimension
            val stroke = s * 0.075f
            val start = Offset(s * 0.22f, s * 0.64f)
            val control = Offset(s * 0.50f, s * 0.84f)
            val end = Offset(s * 0.77f, s * 0.64f)
            val smile = androidx.compose.ui.graphics.Path().apply {
                moveTo(start.x, start.y)
                quadraticTo(control.x, control.y, end.x, end.y)
            }
            val orange = Color(0xFFFF9900)
            drawPath(smile, orange, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
            // Pfeilspitze am rechten Ende, in Richtung der Kurve (nach rechts oben).
            val dx = end.x - control.x
            val dy = end.y - control.y
            val len = kotlin.math.sqrt(dx * dx + dy * dy)
            val ux = dx / len
            val uy = dy / len
            val arm = s * 0.13f
            fun armAt(angle: Double): Offset {
                val c = kotlin.math.cos(angle).toFloat()
                val sn = kotlin.math.sin(angle).toFloat()
                // Rückwärts entlang der Kurve, um ±40° gedreht.
                return Offset(end.x - arm * (ux * c - uy * sn), end.y - arm * (ux * sn + uy * c))
            }
            drawLine(orange, end, armAt(0.7), stroke, androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(orange, end, armAt(-0.7), stroke, androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}
