package de.heimdash.ui.settings

import android.Manifest
import android.content.Intent
import android.provider.CalendarContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.AiCalendarAccess
import de.heimdash.data.CalendarSource
import de.heimdash.data.Calendars
import de.heimdash.data.HaStatus
import de.heimdash.data.HomeAssistant
import de.heimdash.ui.components.pressable
import de.heimdash.ui.components.userMessage
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.launch

/** Kalender aus Android-Konten, Home Assistant und abonnierten Links ein- und ausblenden, dazu die Freigabe für den Sprachassistenten. */
@Composable
internal fun CalendarSettings() {
    AccountsSection()
    AppleSection()
    HomeAssistantSection()
    AiSection()
}

@Composable
private fun AccountsSection() {
    val context = LocalContext.current
    val requestCalendar = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { Calendars.refresh() }
    if (!Calendars.granted) {
        RowSection("Google und andere Konten", footnote = "Alle Kalender, die Android synchronisiert.") {
            ValueRow("Kalenderzugriff", "Nicht erlaubt", error = true, icon = Sym.Calendar) {
                PillButton(null, "Erlauben", highlighted = true, onClick = { requestCalendar.launch(Manifest.permission.READ_CALENDAR) })
            }
        }
        return
    }
    if (Calendars.accounts.isEmpty()) {
        RowSection("Google und andere Konten") { EmptyRow("Noch kein Konto mit Kalendern auf diesem Tablet") }
    }
    Calendars.accounts.forEach { account ->
        RowSection(if (account.isGoogle) "${account.name} · Google" else account.name.ifBlank { "Auf diesem Tablet" }) {
            CalendarRows(account.calendars)
        }
    }
    RowSection(null) {
        LinkRow("Konto hinzufügen", icon = Sym.Google, onClick = {
            // Android zeigt nur Kontotypen, die Kalender synchronisieren können, z. B. Google.
            val intent = Intent(Settings.ACTION_ADD_ACCOUNT).putExtra(Settings.EXTRA_AUTHORITIES, arrayOf(CalendarContract.AUTHORITY))
            runCatching { context.startActivity(intent) }
        })
        if (Calendars.accounts.isNotEmpty()) {
            RowDivider()
            ActionRow("Jetzt synchronisieren", icon = Sym.Sync, onClick = Calendars::syncNow)
        }
    }
}

/** Öffentlich freigegebene iCloud-Kalender, abonniert über ihren webcal-Link. */
@Composable
private fun AppleSection() {
    val scope = rememberCoroutineScope()
    var link by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    fun add() {
        if (busy || link.isBlank()) return
        busy = true
        message = null
        scope.launch {
            runCatching { Calendars.subscribe(link) }
                .onSuccess { link = ""; failed = false; message = "„${it.name}“ hinzugefügt" }
                .onFailure { failed = true; message = userMessage(it, "Kalender nicht erreichbar") }
            busy = false
        }
    }
    RowSection(
        "Apple-Kalender",
        footnote = "In der Kalender-App beim Kalender „Öffentlicher Kalender“ einschalten und den Link hier einfügen. Nur lesbar.",
    ) {
        if (Calendars.subscriptions.isNotEmpty()) {
            CalendarRows(Calendars.subscribedCalendars) { source ->
                Calendars.subscriptions.firstOrNull { it.id == source.id }?.let(Calendars::unsubscribe)
            }
            RowDivider()
        }
        InputRow {
            Field(link, { link = it }, "webcal://…", KeyboardType.Uri, onDone = ::add)
            ButtonRow { PillButton(null, if (busy) "Lädt …" else "Hinzufügen", onClick = ::add, highlighted = link.isNotBlank()) }
        }
        message?.let {
            RowDivider()
            ValueRow("Link", it, error = failed, icon = Sym.Link)
        }
    }
}

@Composable
private fun HomeAssistantSection() {
    val calendars = Calendars.haCalendars
    RowSection(
        "Home Assistant",
        footnote = if (HomeAssistant.configured && HomeAssistant.status == HaStatus.Connected && calendars.isEmpty())
            "In Home Assistant z. B. Google Kalender, CalDAV oder Local Calendar einrichten." else null,
    ) {
        when {
            !HomeAssistant.configured -> ValueRow("Home Assistant", "Nicht verbunden", icon = Sym.HomeAssistant)
            calendars.isEmpty() && HomeAssistant.status != HaStatus.Connected -> ValueRow("Home Assistant", HomeAssistant.status.label, error = true, icon = Sym.HomeAssistant)
            calendars.isEmpty() -> EmptyRow("Keine Kalender gefunden")
            else -> CalendarRows(calendars)
        }
    }
}

@Composable
private fun AiSection() {
    val context = LocalContext.current
    var writable by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED) }
    val requestWrite = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { writable = it }
    RowSection("Sprachassistent liest Termine") {
        AiCalendarAccess.entries.forEachIndexed { i, access ->
            if (i > 0) RowDivider()
            ChoiceRow(access.label, access.description, selected = access == Calendars.aiAccess, onClick = { Calendars.selectAiAccess(access) })
        }
        if (Calendars.aiAccess == AiCalendarAccess.AskOnChange) {
            RowDivider()
            ActionRow("Bestätigte Termine vergessen", icon = Sym.Restart, onClick = Calendars::resetAiApprovals)
        }
    }
    RowSection(null, footnote = "Neue Termine zeigt der Assistent vor dem Speichern zur Bestätigung.") {
        ValueRow("Termine eintragen", if (writable) null else "Nicht erlaubt", icon = Sym.Calendar) {
            if (writable) CheckBadge(size = 24.dp)
            else PillButton(null, "Erlauben", onClick = { requestWrite.launch(Manifest.permission.WRITE_CALENDAR) })
        }
    }
}

/** Kalender als Zeilen in einer Karte: Farbpunkt, Name, Haken für „angezeigt“; abonnierte mit Entfernen. */
@Composable
private fun CalendarRows(calendars: List<CalendarSource>, onRemove: ((CalendarSource) -> Unit)? = null) {
    calendars.forEachIndexed { i, source ->
        if (i > 0) RowDivider()
        val shown = Calendars.isShown(source)
        DetailRow(
            source.name,
            onClick = { Calendars.setShown(source, !shown) },
            // Farbpunkt in der Breite eines Zeilensymbols, damit die Namen bündig mit den übrigen Zeilen stehen.
            leading = { Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(14.dp).clip(CircleShape).background(source.color)) } },
        ) {
            if (onRemove != null) PillButton(null, "Entfernen", onClick = { onRemove(source) })
            if (shown) CheckBadge(size = 26.dp) else Box(Modifier.size(26.dp).border(2.dp, Color.White.copy(alpha = 0.3f), CircleShape))
        }
    }
}
