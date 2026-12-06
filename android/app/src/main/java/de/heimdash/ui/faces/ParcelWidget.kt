package de.heimdash.ui.faces

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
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
import de.heimdash.data.ParcelStatus
import de.heimdash.data.Parcels
import de.heimdash.data.normalizeName
import de.heimdash.data.parcelReceivers
import de.heimdash.data.pickupDayLabel
import de.heimdash.data.shortContents
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.InterDisplay

/** Paketfarbe: warmes Braun wie ein Karton, damit das Widget am Zustelltag sofort auffällt. */
private val ParcelBrown = Color(0xFFC8955A)

/**
 * Widget „Pakete“: am Zustelltag groß („Heute“ mit Zahl, Paketdienst, Zeitfenster und Stopps), sonst ruhig mit der
 * nächsten angekündigten Lieferung. Zeigt nur Sendungen an die im Editor gewählten Empfänger.
 */
@Composable
internal fun ParcelWidget(accent: Color, h: Float) {
    val now by rememberNow()
    val rule = Parcels.rule
    val notice = Parcels.notice(now)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        when {
            !Parcels.hasSource -> {
                Text("Pakete", fontSize = (h * 0.11f).sp, fontWeight = FontWeight.Bold, color = accent)
                Spacer(Modifier.height((h * 0.03f).dp))
                Text(
                    if (Parcels.hiddenSources.isNotEmpty()) "Paket-Sensoren freigeben: lange drücken, Anpassen, Widgets"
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
                    Box(Modifier.size((h * 0.06f).dp).clip(CircleShape).background(ParcelBrown))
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
        Box(Modifier.size((h * 0.17f).dp).clip(CircleShape).background(ParcelBrown), contentAlignment = Alignment.Center) {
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
        val nearest = open.mapNotNull { it.stopsAway }.minOrNull()
        val window = open.firstNotNullOfOrNull { it.window }
        when {
            nearest == 0 -> parts += "Fahrer ist als Nächstes hier"
            nearest != null -> parts += "Noch $nearest ${if (nearest == 1) "Stopp" else "Stopps"}"
            open.any { it.status == ParcelStatus.OutForDelivery } -> parts += "In Zustellung"
        }
        window?.let { parts += it }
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
