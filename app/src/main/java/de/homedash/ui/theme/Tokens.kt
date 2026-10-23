package de.homedash.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object HdColors {
    val Background = Color(0xFF0B0E14)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0x99FFFFFF)
    val TextOnLight = Color(0xFF1D1D21)
    val TextOnLightSecondary = Color(0xFF6C6C74)

    val GlassFill = Color(0x24FFFFFF)
    val GlassFillStrong = Color(0x38FFFFFF)
    val GlassEdgeTop = Color(0x40FFFFFF)
    val GlassEdgeBottom = Color(0x0AFFFFFF)
    val TileOn = Color(0xF2F4F4F7)
    val Scrim = Color(0x8C000000)

    val Light = Color(0xFFFFC23A)
    val Climate = Color(0xFFFF9A1F)
    val Lock = Color(0xFF34C866)
    val Blinds = Color(0xFF5CC8F0)
    val Fan = Color(0xFF4FB8E8)
    val Plug = Color(0xFF2F86F5)
    val Media = Color(0xFFB65CEB)
}

/** Bildschirmklassen nach verfügbarer Breite, siehe docs/DESIGN.md. */
enum class SizeClass { Compact, Medium, Expanded, Large }

data class Dimens(
    val sizeClass: SizeClass,
    val gutter: Dp,
    val gap: Dp,
    val columns: Int,
    val tileHeight: Dp,
    val tileRadius: Dp,
    val sidebarWidth: Dp,
    val appIconSize: Dp,
    val appColumns: Int,
    val clockSize: TextUnit,
) {
    val hasSidebar get() = sizeClass >= SizeClass.Expanded
}

fun dimensFor(widthDp: Float): Dimens = when {
    widthDp < 600f -> Dimens(SizeClass.Compact, 16.dp, 10.dp, 2, 64.dp, 20.dp, 0.dp, 68.dp, 4, 96.sp)
    widthDp < 840f -> Dimens(SizeClass.Medium, 24.dp, 12.dp, 3, 72.dp, 22.dp, 0.dp, 76.dp, 5, 120.sp)
    widthDp < 1200f -> Dimens(SizeClass.Expanded, 28.dp, 14.dp, 4, 76.dp, 24.dp, 220.dp, 84.dp, 6, 150.sp)
    else -> Dimens(SizeClass.Large, 32.dp, 16.dp, 5, 80.dp, 26.dp, 240.dp, 92.dp, 7, 180.sp)
}

val LocalDimens = staticCompositionLocalOf { dimensFor(1280f) }
