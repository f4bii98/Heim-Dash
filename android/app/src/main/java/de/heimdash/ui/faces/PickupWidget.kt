package de.heimdash.ui.faces

import de.heimdash.ui.AppText
import androidx.compose.ui.res.stringResource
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
import de.heimdash.R
import de.heimdash.data.Calendars
import de.heimdash.data.PickupReminders
import de.heimdash.data.PickupRule
import de.heimdash.data.wasteColor
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.InterDisplay
import java.time.temporal.ChronoUnit

/**
 * Widget „Abholung“: die nächste Abholung aus dem gewählten Kalender (etwa dem Müllkalender). Ab dem eingestellten
 * Vorlauf groß und in der Farbe der Tonne („Morgen“ / „Gelber Sack“), vorher ruhig als „Nächste Abholung“.
 */
@Composable
internal fun PickupWidget(accent: Color, h: Float) {
    val now by rememberNow()
    val rule = PickupReminders.rule
    val hasSources = PickupReminders.sources(Calendars.pickupCandidates, rule).isNotEmpty()
    val notice = if (hasSources) PickupReminders.notice(now) else null
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        when {
            notice == null -> {
                Text(stringResource(R.string.face_pickup), fontSize = (h * 0.11f).sp, fontWeight = FontWeight.Bold, color = accent)
                Spacer(Modifier.height((h * 0.03f).dp))
                Text(
                    if (hasSources) AppText.get(R.string.face_no_pickup) else AppText.get(R.string.face_pick_calendar),
                    fontSize = (h * 0.085f).sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.7f), maxLines = 3,
                )
            }
            notice.due -> {
                val bin = wasteColor(notice.titles)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size((h * 0.17f).dp).clip(CircleShape).background(bin), contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_delete), contentDescription = null, tint = Color.Black.copy(alpha = 0.75f), modifier = Modifier.size((h * 0.1f).dp))
                    }
                    Spacer(Modifier.width((h * 0.04f).dp))
                    Text(notice.dayLabel, fontSize = (h * 0.13f).sp, fontWeight = FontWeight.Bold, color = accent, maxLines = 1)
                }
                Spacer(Modifier.height((h * 0.03f).dp))
                Text(
                    notice.title, fontFamily = InterDisplay, fontWeight = FontWeight.SemiBold,
                    fontSize = (h * 0.2f).sp, lineHeight = (h * 0.22f).sp, letterSpacing = (-0.01).em,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                val days = ChronoUnit.DAYS.between(now.toLocalDate(), notice.date)
                Text(
                    when (days) {
                        0L -> stringResource(R.string.face_pickup_today)
                        1L -> stringResource(R.string.face_put_out_tonight)
                        else -> stringResource(R.string.face_put_out_in_days, days)
                    },
                    fontSize = (h * 0.08f).sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.75f),
                    modifier = Modifier.padding(top = (h * 0.02f).dp),
                )
            }
            else -> {
                Text(stringResource(R.string.face_next_pickup), fontSize = (h * 0.1f).sp, fontWeight = FontWeight.Bold, color = accent, maxLines = 1)
                Text(
                    notice.dayLabel, fontFamily = InterDisplay, fontWeight = FontWeight.SemiBold,
                    fontSize = (h * 0.17f).sp, lineHeight = (h * 0.2f).sp, maxLines = 1,
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = (h * 0.02f).dp)) {
                    Box(Modifier.size((h * 0.06f).dp).clip(CircleShape).background(wasteColor(notice.titles)))
                    Spacer(Modifier.width((h * 0.03f).dp))
                    Text(notice.title, fontSize = (h * 0.09f).sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.8f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Vorlauf-Auswahl: am Tag, am Vortag oder zwei Tage vorher. */
private val LeadOptions get() = listOf(0 to AppText.get(R.string.face_lead_0), 1 to AppText.get(R.string.face_lead_1), 2 to AppText.get(R.string.face_lead_2))
private val HourOptions = listOf(8, 12, 16, 18, 20)

/**
 * Einstellungen des Widgets „Abholung“ im Widget-Editor: Kalender (mehrere möglich, ohne Auswahl die mit Müll im
 * Namen) und ab wann es erinnert. Gilt sofort und für alle Faces.
 */
@Composable
internal fun PickupSettings() {
    val rule = PickupReminders.rule
    val calendars = Calendars.pickupCandidates
    fun set(next: PickupRule) = PickupReminders.update(next)
    Spacer(Modifier.height(14.dp))
    Text(stringResource(R.string.face_calendar), fontSize = 15.sp, color = HdColors.TextSecondary)
    OptionPill(stringResource(R.string.face_automatic), rule.calendarIds.isEmpty()) { set(rule.copy(calendarIds = emptySet())) }
    if (rule.calendarIds.isEmpty()) {
        val auto = PickupReminders.sources(calendars, rule)
        Text(
            if (auto.isEmpty()) stringResource(R.string.face_no_waste_calendar) else auto.joinToString { it.label },
            fontSize = 14.sp, color = HdColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(190.dp),
        )
    }
    calendars.forEach { c ->
        val on = c.id in rule.calendarIds
        OptionPill(c.label, on) {
            set(rule.copy(calendarIds = if (on) rule.calendarIds - c.id else rule.calendarIds + c.id))
        }
    }
    Spacer(Modifier.height(14.dp))
    Text(stringResource(R.string.face_remind), fontSize = 15.sp, color = HdColors.TextSecondary)
    LeadOptions.forEach { (days, label) -> OptionPill(label, rule.leadDays == days) { set(rule.copy(leadDays = days)) } }
    if (rule.leadDays > 0) {
        Spacer(Modifier.height(14.dp))
        Text(stringResource(R.string.face_from_hour), fontSize = 15.sp, color = HdColors.TextSecondary)
        HourOptions.forEach { hour -> OptionPill(stringResource(R.string.face_hour_clock, hour), rule.fromHour == hour) { set(rule.copy(fromHour = hour)) } }
    }
}
