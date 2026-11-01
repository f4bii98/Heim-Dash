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
    var writable by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED) }
    val requestWrite = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { writable = it }
    RowSection("Termine erstellen", footnote = "Vor dem Speichern zeigt der Assistent den Termin zur Bestätigung. Android-Kalender benötigen zusätzlich Schreibzugriff; Home Assistant muss calendar.create_event unterstützen.") {
        ValueRow("Android-Schreibzugriff", if (writable) "Erlaubt" else "Nicht erlaubt") {
            if (!writable) PillButton(null, "Erlauben", onClick = { requestWrite.launch(Manifest.permission.WRITE_CALENDAR) })
        }
    }
    Section("Google und andere Konten") {
        if (!Calendars.granted) {
            Text(
                "HeimDash liest die Kalender, die Android synchronisiert – auch von mehreren Google-Konten.",
                fontSize = 15.sp, color = HdColors.TextSecondary,
            )
            PillButton(null, "Zugriff erlauben", onClick = { requestCalendar.launch(Manifest.permission.READ_CALENDAR) }, highlighted = true)
            return@Section
        }
        if (Calendars.accounts.isEmpty()) {
            Text("Noch kein Konto mit Kalendern auf diesem Tablet.", fontSize = 15.sp, color = HdColors.TextSecondary)
        }
        Calendars.accounts.forEach { account ->
            Text(
                if (account.isGoogle) "${account.name} · Google" else account.name.ifBlank { "Auf diesem Tablet" },
                fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary, modifier = Modifier.padding(start = 6.dp),
            )
            CalendarGroup(account.calendars)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton(R.drawable.ic_add, "Konto hinzufügen", onClick = {
                // Android zeigt nur Kontotypen, die Kalender synchronisieren können, z. B. Google.
                val intent = Intent(Settings.ACTION_ADD_ACCOUNT).putExtra(Settings.EXTRA_AUTHORITIES, arrayOf(CalendarContract.AUTHORITY))
                runCatching { context.startActivity(intent) }
            }, highlighted = true)
            if (Calendars.accounts.isNotEmpty()) PillButton(null, "Jetzt synchronisieren", onClick = Calendars::syncNow)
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
    fun add() {
        if (busy || link.isBlank()) return
        busy = true
        message = null
        scope.launch {
            runCatching { Calendars.subscribe(link) }
                .onSuccess { link = ""; message = "„${it.name}“ hinzugefügt." }
                .onFailure { message = it.message ?: "Kalender nicht erreichbar." }
            busy = false
        }
    }
    Section("Apple-Kalender") {
        Text(
            "In der Kalender-App auf iPhone oder Mac beim Kalender auf ⓘ tippen, „Öffentlicher Kalender“ einschalten " +
                "und den Link hier einfügen. HeimDash liest die Termine, ändert sie aber nicht.",
            fontSize = 15.sp, color = HdColors.TextSecondary,
        )
        if (Calendars.subscriptions.isNotEmpty()) {
            CalendarGroup(Calendars.subscribedCalendars) { source ->
                Calendars.subscriptions.firstOrNull { it.id == source.id }?.let(Calendars::unsubscribe)
            }
        }
        Field(link, { link = it }, "webcal://p…-caldav.icloud.com/published/…", KeyboardType.Uri, onDone = ::add)
        message?.let { Text(it, fontSize = 15.sp, color = HdColors.TextSecondary, modifier = Modifier.padding(start = 6.dp)) }
        PillButton(R.drawable.ic_add, if (busy) "Lädt …" else "Kalender hinzufügen", onClick = ::add, highlighted = link.isNotBlank())
    }
}

@Composable
private fun HomeAssistantSection() {
    Section("Home Assistant") {
        val calendars = Calendars.haCalendars
        when {
            !HomeAssistant.configured -> Text("Nicht verbunden.", fontSize = 15.sp, color = HdColors.TextSecondary)
            calendars.isEmpty() && HomeAssistant.status != HaStatus.Connected ->
                Text(HomeAssistant.status.label, fontSize = 15.sp, color = HdColors.TextSecondary)
            calendars.isEmpty() -> Text(
                "Keine Kalender-Entitäten. In Home Assistant z. B. Google Kalender, CalDAV oder Local Calendar hinzufügen.",
                fontSize = 15.sp, color = HdColors.TextSecondary,
            )
            else -> CalendarGroup(calendars)
        }
    }
}

@Composable
private fun AiSection() {
    Section("Sprachassistent") {
        Text(
            "Termine aus den angezeigten Kalendern gehen nur an den KI-Anbieter, wenn es hier erlaubt ist.",
            fontSize = 15.sp, color = HdColors.TextSecondary,
        )
        InsetGroup {
            AiCalendarAccess.entries.forEachIndexed { i, access ->
                if (i > 0) GroupDivider()
                Row(
                    Modifier.fillMaxWidth().pressable(pressedScale = 0.98f, onClick = { Calendars.selectAiAccess(access) }).padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(access.label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text(access.description, fontSize = 15.sp, color = HdColors.TextSecondary)
                    }
                    Spacer(Modifier.width(12.dp))
                    if (access == Calendars.aiAccess) CheckBadge(size = 26.dp)
                }
            }
        }
        if (Calendars.aiAccess == AiCalendarAccess.AskOnChange) {
            PillButton(null, "Bestätigte Termine vergessen", onClick = Calendars::resetAiApprovals)
        }
    }
}

@Composable
private fun CalendarGroup(calendars: List<CalendarSource>, onRemove: ((CalendarSource) -> Unit)? = null) {
    InsetGroup {
        calendars.forEachIndexed { i, source ->
            if (i > 0) GroupDivider(inset = 50.dp)
            val shown = Calendars.isShown(source)
            Row(
                Modifier.fillMaxWidth().pressable(pressedScale = 0.98f, onClick = { Calendars.setShown(source, !shown) }).padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(14.dp).clip(CircleShape).background(source.color))
                Spacer(Modifier.width(18.dp))
                Text(source.name, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(12.dp))
                if (onRemove != null) {
                    Box(
                        Modifier.size(32.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).pressable(onClick = { onRemove(source) }),
                        contentAlignment = Alignment.Center,
                    ) { Icon(painterResource(R.drawable.ic_close), "Entfernen", Modifier.size(16.dp), tint = Color.White) }
                    Spacer(Modifier.width(12.dp))
                }
                if (shown) CheckBadge(size = 26.dp) else Box(Modifier.size(26.dp).border(2.dp, Color.White.copy(alpha = 0.3f), CircleShape))
            }
        }
    }
}
