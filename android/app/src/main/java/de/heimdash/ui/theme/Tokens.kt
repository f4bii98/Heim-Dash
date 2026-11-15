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
