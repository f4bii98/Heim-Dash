package de.heimdash.ui.theme

import androidx.compose.foundation.LocalOverscrollFactory
import de.heimdash.ui.components.RubberBandOverscrollFactory
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import de.heimdash.R

private fun inter(weight: FontWeight, opticalSize: Float) = Font(
    R.font.inter,
    weight,
    variationSettings = FontVariation.Settings(
        FontVariation.weight(weight.weight),
        FontVariation.Setting("opsz", opticalSize),
    ),
)

// Alle neun Stärken der variablen Schrift, sonst fällt z. B. Black auf Bold zurück.
private val weights = listOf(
    FontWeight.Thin, FontWeight.ExtraLight, FontWeight.Light, FontWeight.Normal, FontWeight.Medium,
    FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold, FontWeight.Black,
)

/** Inter für Fließtext (optische Größe 14). */
val Inter = FontFamily(weights.map { inter(it, 14f) })

/** Inter Display für große Zahlen wie die Uhr (optische Größe 32). */
val InterDisplay = FontFamily(weights.map { inter(it, 32f) })

private val baseStyle = TextStyle(fontFamily = Inter, color = HdColors.TextPrimary)

private val typography = Typography().run {
    copy(
        displayLarge = displayLarge.merge(baseStyle),
        headlineLarge = headlineLarge.merge(baseStyle).copy(fontWeight = FontWeight.Bold),
        headlineMedium = headlineMedium.merge(baseStyle).copy(fontWeight = FontWeight.SemiBold),
        titleLarge = titleLarge.merge(baseStyle).copy(fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.merge(baseStyle).copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = bodyLarge.merge(baseStyle),
        bodyMedium = bodyMedium.merge(baseStyle),
        labelLarge = labelLarge.merge(baseStyle).copy(fontWeight = FontWeight.Medium),
        labelMedium = labelMedium.merge(baseStyle),
    )
}

@Composable
fun HeimDashTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(background = HdColors.Background, surface = HdColors.Background),
        typography = typography,
    ) {
        BoxWithConstraints {
            val dimens = remember(maxWidth) { dimensFor(maxWidth.value) }
            // Weiß als Standard-Textfarbe, auch für Texte mit eigenem TextStyle.
            // Überziehen verschiebt den Inhalt statt ihn zu dehnen, damit er scharf bleibt.
            CompositionLocalProvider(
                LocalDimens provides dimens,
                LocalContentColor provides HdColors.TextPrimary,
                LocalOverscrollFactory provides RubberBandOverscrollFactory,
            ) {
                content()
            }
        }
    }
}
