package de.heimdash.ui.faces

import androidx.compose.ui.res.stringResource
import de.heimdash.R
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.data.CalendarPrivacy
import de.heimdash.data.EntityAccess
import de.heimdash.data.Parcels
import de.heimdash.data.normalizeName
import de.heimdash.data.parcelReceivers
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.HdColors

/** Was langes Drücken auf eine feste Kachel des Home-Faces einstellt. */
sealed interface TileSettingsTarget {
    data object Parcels : TileSettingsTarget
    data class Calendar(val privacy: CalendarPrivacy, val onChange: (CalendarPrivacy) -> Unit) : TileSettingsTarget
}

/**
 * Einstellungen einer Kachel direkt auf dem Face, geöffnet mit langem Drücken: dunkle Fläche, darauf eine Karte mit
 * den Wahlmöglichkeiten. Alles gilt sofort; Antippen daneben, „Fertig“ oder Zurück schließt.
 */
@Composable
internal fun TileSettingsSheet(target: TileSettingsTarget, onDismiss: () -> Unit) {
    BackHandler(onBack = onDismiss)
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(24.dp)
                .widthIn(max = 560.dp)
                .clip(RoundedCornerShape(32.dp))
                .background(Color(0xFF1C1C1E))
                // Antippen in der Karte schließt nicht.
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (target) {
                TileSettingsTarget.Parcels -> ParcelTileSettings()
                is TileSettingsTarget.Calendar -> CalendarTileSettings(target)
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                SheetChip(stringResource(R.string.face_done), true, onDismiss)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ParcelTileSettings() {
    val rule = Parcels.rule
    SheetTitle(stringResource(R.string.face_parcels))
    val hidden = Parcels.hiddenSources
    if (hidden.isNotEmpty()) {
        SheetText(stringResource(R.string.face_parcel_blocked))
        SheetChip(stringResource(R.string.face_parcel_allow), true) {
            val rules = EntityAccess.rules.value
            EntityAccess.update(rules.copy(entities = rules.entities + hidden))
        }
    }
    val seen = parcelReceivers(Parcels.all)
    val names = (seen + rule.receivers.filter { r -> seen.none { normalizeName(it) == normalizeName(r) } }).sortedBy(::normalizeName)
    SheetLabel(stringResource(R.string.face_for))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SheetChip(stringResource(R.string.face_pf_all), rule.receivers.isEmpty()) { Parcels.update(rule.copy(receivers = emptySet())) }
        names.forEach { name ->
            val on = rule.receivers.any { normalizeName(it) == normalizeName(name) }
            SheetChip(name, on) {
                Parcels.update(rule.copy(receivers = if (on) rule.receivers.filterTo(HashSet()) { normalizeName(it) != normalizeName(name) } else rule.receivers + name))
            }
        }
    }
    if (names.isEmpty()) SheetText(stringResource(R.string.face_names_appear))
    SheetLabel(stringResource(R.string.face_items))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SheetChip(stringResource(R.string.face_show), rule.showContents) { Parcels.update(rule.copy(showContents = true)) }
        SheetChip(stringResource(R.string.face_hide), !rule.showContents) { Parcels.update(rule.copy(showContents = false)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CalendarTileSettings(target: TileSettingsTarget.Calendar) {
    SheetTitle(stringResource(R.string.face_calendar))
    SheetLabel(stringResource(R.string.face_no_face))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CalendarPrivacy.entries.forEach { p -> SheetChip(p.label, target.privacy == p) { target.onChange(p) } }
    }
    SheetText(
        stringResource(R.string.face_calendar_hint2) +
            if (target.privacy == CalendarPrivacy.Count) stringResource(R.string.face_calendar_count) else stringResource(R.string.face_calendar_lock),
    )
}

@Composable
private fun SheetTitle(text: String) = Text(text, fontSize = 24.sp, fontWeight = FontWeight.Bold)

@Composable
private fun SheetLabel(text: String) =
    Text(text.uppercase(), Modifier.padding(top = 6.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary)

@Composable
private fun SheetText(text: String) = Text(text, fontSize = 15.sp, color = HdColors.TextSecondary)

@Composable
private fun SheetChip(label: String, active: Boolean, onClick: () -> Unit) {
    Text(
        label,
        Modifier
            .clip(CircleShape)
            .background(if (active) HdColors.TileOn else Color.White.copy(alpha = 0.12f))
            .pressable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (active) HdColors.TextOnLight else Color.White,
    )
}
