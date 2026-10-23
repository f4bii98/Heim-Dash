package de.homedash.ui.faces

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import de.homedash.data.FaceFont
import de.homedash.ui.theme.InterDisplay

/** Schriftfamilie zur Schrift-Auswahl im Anpassen-Editor. */
fun FaceFont.family(): FontFamily = when (this) {
    FaceFont.Serif -> FontFamily.Serif
    FaceFont.Mono -> FontFamily.Monospace
    else -> InterDisplay
}

/** Schriftstärke; [standard] ist die, die das Face ohne Auswahl nutzt. */
fun FaceFont.weight(standard: FontWeight): FontWeight = when (this) {
    FaceFont.Standard -> standard
    FaceFont.Light -> FontWeight.Thin
    FaceFont.Heavy -> FontWeight.Black
    FaceFont.Serif -> FontWeight.Bold
    FaceFont.Mono -> FontWeight.Medium
}
