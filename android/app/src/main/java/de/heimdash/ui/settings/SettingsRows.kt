package de.heimdash.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.HdColors

/*
 * Zeilen im Stil der iOS-Einstellungen: Titel links, Wert oder Steuerung rechts, Gruppen als eine Glaskarte.
 * Zwischen zwei Zeilen steht [RowDivider].
 */

private val RowPadding = 22.dp

/** Gruppe aus Zeilen: Überschrift, Glaskarte ohne Innenabstand, darunter höchstens eine kleine Fußnote. */
@Composable
internal fun RowSection(title: String?, footnote: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (title != null) Text(title.uppercase(), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary, modifier = Modifier.padding(start = 6.dp))
        Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp)).padding(vertical = 4.dp)) { content() }
        if (footnote != null) Text(footnote, fontSize = 13.sp, color = HdColors.TextSecondary, modifier = Modifier.padding(horizontal = 6.dp))
    }
}

@Composable
internal fun RowDivider() = GroupDivider(inset = RowPadding)

/** Grundzeile: Titel links, [trailing] rechts; antippbar, wenn [onClick] gesetzt ist. */
@Composable
private fun SettingsLine(title: String, onClick: (() -> Unit)?, trailing: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .then(if (onClick != null) Modifier.pressable(pressedScale = 0.98f, onClick = onClick) else Modifier)
            .padding(horizontal = RowPadding, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Spacer(Modifier.weight(1f))
        trailing()
    }
}

/** Titel und Wert; [error] färbt den Wert, [trailing] steht ganz rechts (Haken, Knopf). */
@Composable
internal fun ValueRow(
    title: String,
    value: String?,
    error: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) = SettingsLine(title, onClick) {
    if (value != null) RowValue(value, if (error) HdColors.Accent else HdColors.TextSecondary)
    trailing()
}

/** Zeile als Knopf: Titel in Akzentfarbe, rechts ein Live-Wert. */
@Composable
internal fun ActionRow(title: String, value: String? = null, valueColor: Color = HdColors.TextSecondary, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .pressable(pressedScale = 0.98f, onClick = onClick)
            .padding(horizontal = RowPadding, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = SetupBlue, maxLines = 1)
        Spacer(Modifier.weight(1f))
        if (value != null) RowValue(value, valueColor)
    }
}

/** Schalter-Zeile; [value] steht links vom Schalter (z. B. „Wird geladen …“). */
@Composable
internal fun ToggleRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, value: String? = null, error: Boolean = false) =
    SettingsLine(title, onClick = { onChange(!checked) }) {
        if (value != null) RowValue(value, if (error) HdColors.Accent else HdColors.TextSecondary)
        Switch(checked)
    }

/** Titel und Segmente; ist die Zeile zu schmal, rutschen die Segmente unter den Titel. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SegmentedRow(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = RowPadding, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontSize = 18.sp, modifier = Modifier.padding(end = 16.dp))
        Segmented(options, selected, onSelect)
    }
}

/** Auswahl-Zeile: zeigt den gewählten Eintrag als Wert und klappt die Liste nur bei Bedarf auf. */
@Composable
internal fun PickerRow(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 90f else 0f, label = "pickerChevron")
    SettingsLine(title, onClick = { open = !open }) {
        RowValue(options.getOrElse(selected) { "" }, HdColors.TextSecondary)
        Icon(painterResource(R.drawable.ic_chevron_right), null, tint = HdColors.TextSecondary, modifier = Modifier.size(20.dp).rotate(turn))
    }
    AnimatedVisibility(open) {
        Column {
            options.forEachIndexed { i, label ->
                GroupDivider(inset = RowPadding * 2)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .pressable(pressedScale = 0.98f, onClick = {
                            open = false
                            onSelect(i)
                        })
                        .padding(start = RowPadding * 2, end = RowPadding),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(label, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    if (i == selected) Icon(painterResource(R.drawable.ic_check), contentDescription = "Ausgewählt", tint = SetupBlue, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

@Composable
private fun RowValue(text: String, color: Color) =
    Text(text, fontSize = 17.sp, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** Schalter im iOS-Stil: grüne Bahn, weißer Knopf. */
@Composable
private fun Switch(checked: Boolean) {
    val track by animateColorAsState(if (checked) HdColors.Lock else Color.White.copy(alpha = 0.18f), label = "switchTrack")
    val knob by animateDpAsState(if (checked) 22.dp else 2.dp, label = "switchKnob")
    Box(Modifier.width(52.dp).clip(CircleShape).background(track).padding(vertical = 2.dp)) {
        Box(Modifier.offset(x = knob).size(28.dp).clip(CircleShape).background(Color.White))
    }
}
