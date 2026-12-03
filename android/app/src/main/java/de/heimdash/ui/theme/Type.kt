package de.heimdash.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Schrift-Skala von HeimDash, abgeleitet aus den häufigsten Größen in den Apps. Ohne Farbe: Text nimmt die
 * Inhaltsfarbe (weiß) oder eine eigene, z. B. `HdType.Hint.copy(color = HdColors.TextSecondary)` bzw.
 * `Text(…, style = HdType.Hint, color = HdColors.TextSecondary)`. Abweichende Größen nur, wo ein Bereich
 * bewusst groß wird (Uhr, Thermostat-Zahl, Vollbild-Regler).
 */
object HdType {
    /** Großer Titel einer App oder eines Dialogs, 30 sp fett. */
    val LargeTitle = TextStyle(fontFamily = Inter, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)

    /** Titel einer Seite oder Karte, 26 sp fett. */
    val Title = TextStyle(fontFamily = Inter, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold)

    /** Abschnittsüberschrift, 22 sp halbfett. */
    val Section = TextStyle(fontFamily = Inter, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold)

    /** Hauptzeile einer Liste oder Pille, 18 sp mittel. */
    val Row = TextStyle(fontFamily = Inter, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium)

    /** Fließtext, 17 sp normal. */
    val Body = TextStyle(fontFamily = Inter, fontSize = 17.sp, lineHeight = 23.sp)

    /** Knopfbeschriftung, 17 sp halbfett. */
    val Button = TextStyle(fontFamily = Inter, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)

    /** Hinweis, Untertitel, Zustand („An“, „80 %“), 15 sp normal; meist mit [HdColors.TextSecondary]. */
    val Hint = TextStyle(fontFamily = Inter, fontSize = 15.sp, lineHeight = 20.sp)

    /** Kleinste Stufe: Beschriftungen, Zeitstempel, Abzeichen, 13 sp mittel. */
    val Mini = TextStyle(fontFamily = Inter, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium)
}
