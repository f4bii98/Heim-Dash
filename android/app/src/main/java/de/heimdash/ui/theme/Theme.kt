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
import androidx.compose.ui.graphics.Color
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

/**
 * Material-Farben in HeimDash-Tönen, damit eingebaute Material-Teile (TextButton, AlertDialog, Slider, Switch,
 * DropdownMenu, FilterChip, Textfelder) nicht im M3-Standard-Lila erscheinen. Akzent ist das iOS-Blau; Flächen
 * sind dunkel und deckend, weil Material kein Glas kann. Weiß auf [HdColors.SystemBlue] erreicht etwa 3,6 : 1
 * (wie bei iOS, reicht für halbfette Knopfschrift); Blau als Textfarbe auf den dunklen Flächen gut 5 : 1.
 */
private val heimDashColors = darkColorScheme(
    primary = HdColors.SystemBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0A3D73),
    onPrimaryContainer = Color.White,
    inversePrimary = Color(0xFF0060DF),
    secondary = HdColors.SystemCyan,
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF2A3342),
    onSecondaryContainer = Color.White,
    tertiary = HdColors.SystemPurple,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFF4A2A5E),
    onTertiaryContainer = Color.White,
    background = HdColors.Background,
    onBackground = HdColors.TextPrimary,
    surface = HdColors.Background,
    onSurface = HdColors.TextPrimary,
    surfaceVariant = HdColors.SurfaceRaisedHigh,
    onSurfaceVariant = HdColors.TextSecondary,
    surfaceTint = Color.Transparent,
    inverseSurface = Color(0xFFF2F2F7),
    inverseOnSurface = HdColors.TextOnLight,
    surfaceBright = Color(0xFF30343D),
    surfaceDim = HdColors.Background,
    surfaceContainerLowest = Color(0xFF07090D),
    surfaceContainerLow = Color(0xFF14171D),
    surfaceContainer = HdColors.SurfaceRaised,
    surfaceContainerHigh = HdColors.SurfaceRaised,
    surfaceContainerHighest = HdColors.SurfaceRaisedHigh,
    outline = Color(0x4DFFFFFF),
    outlineVariant = HdColors.Separator,
    error = HdColors.SystemRed,
    onError = Color.White,
    errorContainer = Color(0xFF5C1A17),
    onErrorContainer = Color.White,
    scrim = Color.Black,
)

@Composable
fun HeimDashTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = heimDashColors,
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
