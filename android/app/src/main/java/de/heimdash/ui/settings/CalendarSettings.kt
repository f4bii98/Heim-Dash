package de.heimdash.ui.settings

import de.heimdash.tr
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
        RowSection(tr(R.string.cal_accounts), footnote = tr(R.string.cal_accounts_note)) {
            ValueRow(tr(R.string.cal_access), tr(R.string.cmn_not_allowed), error = true, icon = Sym.Calendar) {
                PillButton(null, tr(R.string.cmn_allow), highlighted = true, onClick = { requestCalendar.launch(Manifest.permission.READ_CALENDAR) })
            }
        }
        return
    }
    if (Calendars.accounts.isEmpty()) {
        RowSection(tr(R.string.cal_accounts)) { EmptyRow(tr(R.string.cal_no_account)) }
    }
    Calendars.accounts.forEach { account ->
        RowSection(if (account.isGoogle) tr(R.string.cal_account_google, account.name) else account.name.ifBlank { tr(R.string.cal_on_this_tablet) }) {
            CalendarRows(account.calendars)
        }
    }
    RowSection(null) {
        LinkRow(tr(R.string.cal_add_account), icon = Sym.Google, onClick = {
            // Android zeigt nur Kontotypen, die Kalender synchronisieren können, z. B. Google.
            val intent = Intent(Settings.ACTION_ADD_ACCOUNT).putExtra(Settings.EXTRA_AUTHORITIES, arrayOf(CalendarContract.AUTHORITY))
            runCatching { context.startActivity(intent) }
        })
        if (Calendars.accounts.isNotEmpty()) {
            RowDivider()
            ActionRow(tr(R.string.cal_sync_now), icon = Sym.Sync, onClick = Calendars::syncNow)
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
                .onSuccess { link = ""; failed = false; message = tr(R.string.cal_added, it.name) }
                .onFailure { failed = true; message = userMessage(it, tr(R.string.cal_unreachable)) }
            busy = false
        }
    }
    RowSection(
        tr(R.string.cal_apple),
        footnote = tr(R.string.cal_apple_note),
    ) {
        if (Calendars.subscriptions.isNotEmpty()) {
            CalendarRows(Calendars.subscribedCalendars) { source ->
                Calendars.subscriptions.firstOrNull { it.id == source.id }?.let(Calendars::unsubscribe)
            }
            RowDivider()
        }
        InputRow {
            Field(link, { link = it }, "webcal://…", KeyboardType.Uri, onDone = ::add)
            ButtonRow { PillButton(null, if (busy) tr(R.string.cmn_loading_short) else tr(R.string.cmn_add), onClick = ::add, highlighted = link.isNotBlank()) }
        }
        message?.let {
            RowDivider()
            ValueRow(tr(R.string.cal_link), it, error = failed, icon = Sym.Link)
        }
    }
}

@Composable
private fun HomeAssistantSection() {
    val calendars = Calendars.haCalendars
    RowSection(
        "Home Assistant",
        footnote = if (HomeAssistant.configured && HomeAssistant.status == HaStatus.Connected && calendars.isEmpty())
            tr(R.string.cal_ha_note) else null,
    ) {
        when {
            !HomeAssistant.configured -> ValueRow("Home Assistant", tr(R.string.cmn_not_connected), icon = Sym.HomeAssistant)
            calendars.isEmpty() && HomeAssistant.status != HaStatus.Connected -> ValueRow("Home Assistant", HomeAssistant.status.label, error = true, icon = Sym.HomeAssistant)
            calendars.isEmpty() -> EmptyRow(tr(R.string.cal_none_found))
            else -> CalendarRows(calendars)
        }
    }
}

@Composable
private fun AiSection() {
    val context = LocalContext.current
    var writable by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED) }
    val requestWrite = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { writable = it }
    RowSection(tr(R.string.cal_voice_reads)) {
        AiCalendarAccess.entries.forEachIndexed { i, access ->
            if (i > 0) RowDivider()
            ChoiceRow(access.label, access.description, selected = access == Calendars.aiAccess, onClick = { Calendars.selectAiAccess(access) })
        }
        if (Calendars.aiAccess == AiCalendarAccess.AskOnChange) {
            RowDivider()
            ActionRow(tr(R.string.cal_forget_approved), icon = Sym.Restart, onClick = Calendars::resetAiApprovals)
        }
    }
    RowSection(null, footnote = tr(R.string.cal_new_note)) {
        ValueRow(tr(R.string.cal_add_events), if (writable) null else tr(R.string.cmn_not_allowed), icon = Sym.Calendar) {
            if (writable) CheckBadge(size = 24.dp)
            else PillButton(null, tr(R.string.cmn_allow), onClick = { requestWrite.launch(Manifest.permission.WRITE_CALENDAR) })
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
            if (onRemove != null) PillButton(null, tr(R.string.set_remove), onClick = { onRemove(source) })
            if (shown) CheckBadge(size = 26.dp) else Box(Modifier.size(26.dp).border(2.dp, Color.White.copy(alpha = 0.3f), CircleShape))
        }
    }
}
