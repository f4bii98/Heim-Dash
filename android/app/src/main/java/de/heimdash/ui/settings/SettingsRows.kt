package de.heimdash.ui.settings

import de.heimdash.tr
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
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

/** Symbol einer Zeile: weißes Zeichen auf farbiger Kachel, wie in den iOS-Einstellungen. */
@Immutable
internal data class RowIcon(@DrawableRes val res: Int, val color: Color)

/** Farben der Symbol-Kacheln; Dienste haben ihre eigene Markenfarbe. */
internal object Tint {
    val Red = Color(0xFFFF453A)
    val Orange = Color(0xFFFF9F0A)
    val Yellow = Color(0xFFE6B800)
    val Green = Color(0xFF30D158)
    val Teal = Color(0xFF2FB8D0)
    val Blue = Color(0xFF0A84FF)
    val Indigo = Color(0xFF5E5CE6)
    val Purple = Color(0xFFBF5AF2)
    val Pink = Color(0xFFFF375F)
    val Gray = Color(0xFF8E8E93)
    val HomeAssistant = Color(0xFF18BCF2)
    val OpenAi = Color(0xFF10A37F)
    val Claude = Color(0xFFD97757)
    val Ollama = Color(0xFF3A3A3C)
    val Google = Color(0xFF4285F4)
}

@Composable
internal fun RowIconTile(icon: RowIcon, size: Dp = 32.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.26f)).background(icon.color), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon.res), contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.62f))
    }
}

/** Gruppe aus Zeilen: Überschrift, Glaskarte ohne Innenabstand, darunter höchstens eine kleine Fußnote. */
@Composable
internal fun RowSection(title: String?, footnote: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (title != null) Text(title.uppercase(), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.82f), modifier = Modifier.padding(start = 6.dp))
        Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp)).padding(vertical = 4.dp)) { content() }
        if (footnote != null) Text(footnote, fontSize = 15.sp, color = Color.White.copy(alpha = 0.82f), modifier = Modifier.padding(horizontal = 6.dp))
    }
}

@Composable
internal fun RowDivider() = GroupDivider(inset = RowPadding)

/** Grundzeile: Titel links, [trailing] rechts; antippbar, wenn [onClick] gesetzt ist. */
@Composable
private fun SettingsLine(title: String, onClick: (() -> Unit)?, icon: RowIcon? = null, trailing: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .then(if (onClick != null) Modifier.pressable(pressedScale = 0.98f, onClick = onClick) else Modifier)
            .padding(horizontal = RowPadding, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) RowIconTile(icon)
        // Der Titel nimmt den freien Platz, damit Wert und Steuerung immer rechts stehen. Zwei Gewichte (Titel und
        // Abstandhalter) teilten den Platz vorher auf, dann stand der Wert in der Mitte der Zeile.
        Text(title, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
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
    icon: RowIcon? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) = SettingsLine(title, onClick, icon) {
    if (value != null) RowValue(value, if (error) HdColors.Accent else HdColors.TextSecondary)
    trailing()
}

/** Zeile als Knopf: Titel fett, rechts ein Live-Wert. Weiß statt Blau, weil helles Blau auf hellem Glas kaum lesbar ist. */
@Composable
internal fun ActionRow(title: String, value: String? = null, valueColor: Color = HdColors.TextSecondary, icon: RowIcon? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .pressable(pressedScale = 0.98f, onClick = onClick)
            .padding(horizontal = RowPadding, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) RowIconTile(icon)
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Spacer(Modifier.weight(1f))
        if (value != null) RowValue(value, valueColor)
    }
}

/** Schalter-Zeile; [value] steht links vom Schalter (z. B. „Wird geladen …“). */
@Composable
internal fun ToggleRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, value: String? = null, error: Boolean = false, icon: RowIcon? = null) =
    SettingsLine(title, onClick = { onChange(!checked) }, icon) {
        if (value != null) RowValue(value, if (error) HdColors.Accent else HdColors.TextSecondary)
        Switch(checked)
    }

/** Titel und Segmente; ist die Zeile zu schmal, rutschen die Segmente unter den Titel. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SegmentedRow(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit, icon: RowIcon? = null) {
    FlowRow(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = RowPadding, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (icon != null) RowIconTile(icon)
            Text(title, fontSize = 18.sp)
        }
        Segmented(options, selected, onSelect)
    }
}

/** Auswahl-Zeile: zeigt den gewählten Eintrag als Wert und klappt die Liste nur bei Bedarf auf. */
@Composable
internal fun PickerRow(
    title: String,
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    icon: RowIcon? = null,
    /** Logos oder Symbole je Eintrag; die Zeile zeigt dann das des gewählten, wenn [icon] fehlt. */
    optionIcons: List<RowIcon?>? = null,
) {
    var open by remember { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 90f else 0f, label = "pickerChevron")
    SettingsLine(title, onClick = { open = !open }, icon ?: optionIcons?.getOrNull(selected)) {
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
                    optionIcons?.getOrNull(i)?.let {
                        RowIconTile(it, 28.dp)
                        Spacer(Modifier.width(12.dp))
                    }
                    Text(label, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    if (i == selected) Icon(painterResource(R.drawable.ic_check), contentDescription = tr(R.string.cmn_selected), tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

/**
 * Zweizeilige Zeile für Listeneinträge (Kalender, Widgets, Freigaben): Titel, darunter grau [subtitle];
 * links optional [leading] (Symbol, Farbpunkt), rechts [trailing].
 */
@Composable
internal fun DetailRow(
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    subtitleColor: Color = HdColors.TextSecondary,
    leading: (@Composable () -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .then(if (onClick != null) Modifier.pressable(pressedScale = 0.98f, onClick = onClick) else Modifier)
            .padding(horizontal = RowPadding, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Gleicher Abstand wie in den einzeiligen Zeilen, damit alle Titel einer Karte bündig stehen.
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Text(subtitle, fontSize = 15.sp, color = subtitleColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

/** Zeile, die zu einer Unterseite oder in Android führt: Titel, optional Wert, rechts ein Pfeil. */
@Composable
internal fun LinkRow(title: String, value: String? = null, subtitle: String? = null, icon: RowIcon? = null, leading: (@Composable () -> Unit)? = icon?.let { { RowIconTile(it) } }, onClick: () -> Unit) =
    DetailRow(title, subtitle, onClick, leading = leading) {
        if (value != null) RowValue(value, HdColors.TextSecondary)
        Icon(painterResource(R.drawable.ic_chevron_right), null, tint = HdColors.TextSecondary, modifier = Modifier.size(20.dp))
    }

/** Auswahl aus einer Liste, die immer offen steht: Haken beim gewählten Eintrag, wie in [PickerRow]. */
@Composable
internal fun ChoiceRow(title: String, subtitle: String? = null, selected: Boolean, icon: RowIcon? = null, leading: (@Composable () -> Unit)? = icon?.let { { RowIconTile(it) } }, onClick: () -> Unit) =
    DetailRow(title, subtitle, onClick, leading = leading) {
        if (selected) Icon(painterResource(R.drawable.ic_check), contentDescription = tr(R.string.cmn_selected), tint = Color.White, modifier = Modifier.size(26.dp))
        else Spacer(Modifier.size(22.dp))
    }

/** Eingabefeld und Knöpfe innerhalb einer Karte, mit demselben Rand wie die Zeilen. */
@Composable
internal fun InputRow(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().padding(horizontal = RowPadding, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)

/** Knöpfe rechtsbündig in einer Zeile, etwa „Suchen“ unter einem Feld. */
@Composable
internal fun ButtonRow(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically, content = content)

/** Hinweis in einer Karte, wenn es (noch) nichts zu zeigen gibt. */
@Composable
internal fun EmptyRow(text: String) =
    Text(text, fontSize = 16.sp, color = HdColors.TextSecondary, modifier = Modifier.fillMaxWidth().padding(horizontal = RowPadding, vertical = 18.dp))

@Composable
private fun RowValue(text: String, color: Color) =
    // Begrenzt, damit ein langer Wert den Titel nicht verdrängt.
    Text(text, fontSize = 17.sp, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 360.dp))

/** Schalter im iOS-Stil: grüne Bahn, weißer Knopf. */
@Composable
private fun Switch(checked: Boolean) {
    val track by animateColorAsState(if (checked) HdColors.Lock else Color.White.copy(alpha = 0.18f), label = "switchTrack")
    val knob by animateDpAsState(if (checked) 22.dp else 2.dp, label = "switchKnob")
    Box(Modifier.width(52.dp).clip(CircleShape).background(track).padding(vertical = 2.dp)) {
        Box(Modifier.offset(x = knob).size(28.dp).clip(CircleShape).background(Color.White))
    }
}
