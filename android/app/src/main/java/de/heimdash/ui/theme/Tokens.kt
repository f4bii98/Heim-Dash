package de.heimdash.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object HdColors {
    val Background = Color(0xFF0B0E14)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xB3FFFFFF)
    val TextOnLight = Color(0xFF1D1D21)
    val TextOnLightSecondary = Color(0xFF6C6C74)

    val GlassFill = Color(0x1FFFFFFF)
    val GlassFillStrong = Color(0x38FFFFFF)
    val GlassEdgeTop = Color(0x66FFFFFF)
    val GlassEdgeBottom = Color(0x1AFFFFFF)
    val TileOn = Color(0xEBF7F7F9)
    val Scrim = Color(0x66000000)

    val Light = Color(0xFFFFB800)
    val Climate = Color(0xFFFF8A1F)
    val Lock = Color(0xFF2DBE60)
    val Blinds = Color(0xFF2FA8DE)
    val Fan = Color(0xFF2FA8DE)
    val Plug = Color(0xFF2F7CF5)
    val Media = Color(0xFFA94FE0)
    val Vacuum = Color(0xFF30C8B4)
    val Alarm = Color(0xFF34C77B)
    val Accent = Color(0xFFE5484D)

    // Systemfarben wie iOS im Dunkelmodus. Für Status, Aktionen und Symbol-Kacheln statt eigener Literale.
    /** Fehler, Löschen, Gefahr. */
    val SystemRed = Color(0xFFFF453A)
    /** Warnung, Übergang. */
    val SystemOrange = Color(0xFFFF9F0A)
    val SystemYellow = Color(0xFFFFD60A)
    /** Erfolg, an, verbunden. */
    val SystemGreen = Color(0xFF30D158)
    val SystemMint = Color(0xFF63E6E2)
    val SystemTeal = Color(0xFF40C8E0)
    val SystemCyan = Color(0xFF64D2FF)
    /** Akzent für Bestätigen, Auswahl, Links (blauer Haken). */
    val SystemBlue = Color(0xFF0A84FF)
    val SystemIndigo = Color(0xFF5E5CE6)
    val SystemPurple = Color(0xFFBF5AF2)
    val SystemPink = Color(0xFFFF375F)
    val SystemGray = Color(0xFF8E8E93)

    /** Dritte Textstufe (Hinweise, Platzhalter), wie iOS tertiaryLabel. */
    val TextTertiary = Color(0x73FFFFFF)
    /** Deckende dunkle Fläche für Dialoge und Menüs, wenn kein Glas möglich ist (iOS systemGray6 dunkel). */
    val SurfaceRaised = Color(0xFF1C1F26)
    /** Eine Stufe heller als [SurfaceRaised], z. B. Eingabefelder auf Dialogen. */
    val SurfaceRaisedHigh = Color(0xFF272B33)
    /** Feine Trennlinie auf dunklem Grund. */
    val Separator = Color(0x29FFFFFF)
}

/** Bildschirmklassen nach verfügbarer Breite, siehe docs/DESIGN.md. */
enum class SizeClass { Compact, Medium, Expanded, Large }

data class Dimens(
    val sizeClass: SizeClass,
    val gutter: Dp,
    val gap: Dp,
    val columns: Int,
    val tileRadius: Dp,
    val sidebarWidth: Dp,
    val appIconSize: Dp,
    val appColumns: Int,
    val clockSize: TextUnit,
) {
    val hasSidebar get() = sizeClass >= SizeClass.Expanded
}

fun dimensFor(widthDp: Float): Dimens = when {
    widthDp < 600f -> Dimens(SizeClass.Compact, 16.dp, 10.dp, 3, 22.dp, 0.dp, 64.dp, 4, 110.sp)
    widthDp < 840f -> Dimens(SizeClass.Medium, 24.dp, 14.dp, 4, 26.dp, 0.dp, 76.dp, 4, 150.sp)
    widthDp < 1200f -> Dimens(SizeClass.Expanded, 28.dp, 16.dp, 5, 30.dp, 220.dp, 84.dp, 5, 200.sp)
    else -> Dimens(SizeClass.Large, 32.dp, 18.dp, 6, 32.dp, 240.dp, 92.dp, 5, 240.sp)
}

val LocalDimens = staticCompositionLocalOf { dimensFor(1280f) }
