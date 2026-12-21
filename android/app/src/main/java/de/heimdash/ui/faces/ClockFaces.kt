package de.heimdash.ui.faces

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import de.heimdash.data.FaceColor
import de.heimdash.data.FaceFont
import de.heimdash.ui.theme.HeimDashTheme
import de.heimdash.ui.theme.InterDisplay
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import de.heimdash.ui.theme.Inter

private val Blush = Color(0xFFE0BCB9)
private val Pink = Color(0xFFEE4EB9)

/**
 * Analoguhr „Relief“: ein voller Ring aus leicht geprägten Ziffern und schattierte Zeiger.
 * Die Prägung entsteht aus einer hellen Kante oben links und einem Schatten unten rechts.
 */
@Composable
fun SculptedFace(modifier: Modifier = Modifier, color: FaceColor? = null) {
    val base = color?.base ?: Blush
    val deep = color?.ink ?: Color(0xFF4A2B2A)
    val ink = lerp(base, deep, 0.12f)
    val emboss = TextStyle(fontFamily = Inter, shadow = Shadow(Color(0x40000000), Offset(3f, 4f), 6f))
    Box(modifier.fillMaxSize().background(base).padding(bottom = LocalFaceSnowInset.current), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.padding(vertical = 28.dp).fillMaxHeight().aspectRatio(1f), contentAlignment = Alignment.Center) {
            val radius = maxWidth / 2 * 0.8f
            val numeral = (maxWidth.value * 0.12f).sp
            for (n in 1..12) {
                val a = 2 * PI * n / 12 - PI / 2
                val x = radius * cos(a).toFloat()
                val y = radius * sin(a).toFloat()
                Box(Modifier.offset(x, y), contentAlignment = Alignment.Center) {
                    // Helle Kante leicht nach oben links versetzt, darüber die Ziffer mit Schatten.
                    Text(
                        "$n",
                        Modifier.offset((-1.5).dp, (-1.5).dp),
                        fontFamily = InterDisplay, fontWeight = FontWeight.SemiBold, fontSize = numeral,
                        color = Color.White.copy(alpha = 0.55f),
                    )
                    Text("$n", style = emboss, fontFamily = InterDisplay, fontWeight = FontWeight.SemiBold, fontSize = numeral, color = ink)
                }
            }
            ClockDial(
                Modifier.fillMaxSize(), showTicks = false,
                handColor = lerp(base, Color.White, 0.85f),
                secondColor = if (color == null) Pink else lerp(base, deep, 0.55f),
                shaded = true,
            )
        }
        val now by rememberNow()
        Text(
            now.dayOfWeek.getDisplayName(DateTextStyle.SHORT, Locale.getDefault()).uppercase(Locale.getDefault()).removeSuffix(".") + " ${now.dayOfMonth}",
            Modifier.align(Alignment.BottomStart).padding(32.dp),
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = lerp(base, deep, 0.6f),
        )
    }
}

private val hourFormat = DateTimeFormatter.ofPattern("HH")
private val minuteFormat = DateTimeFormatter.ofPattern("mm")
private val stackedDate get() = de.heimdash.ui.AppFormat.stackedDate("EEEEdMMMM")

/** Digitaluhr „Gestapelt“: übergroße Stunden über den Minuten, gut lesbar auch auf quadratischen Panels. */
@Composable
fun StackedFace(modifier: Modifier = Modifier, color: FaceColor? = null, font: FaceFont = FaceFont.Standard) {
    val now by rememberNow()
    BoxWithConstraints(modifier.fillMaxSize().background(Color(0xFF101418)).padding(bottom = LocalFaceSnowInset.current)) {
        val size = (maxHeight.value * 0.44f).sp
        val digits = TextStyle(fontFeatureSettings = "tnum", fontFamily = font.family(), fontWeight = font.weight(FontWeight.Bold), letterSpacing = (-0.04).em)
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(now.format(hourFormat), style = digits, fontSize = size, lineHeight = size * 0.9f, color = Color.White)
            Text(now.format(minuteFormat), style = digits, fontSize = size, lineHeight = size * 0.9f, color = color?.base ?: Color(0xFFB9EDC7))
        }
        Text(
            now.format(stackedDate),
            Modifier.align(Alignment.TopStart).padding(32.dp),
            fontSize = 22.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.7f),
        )
    }
}

@Preview(name = "Relief", device = "spec:width=1280dp,height=800dp,dpi=320")
@Composable
private fun SculptedFacePreview() {
    HeimDashTheme { SculptedFace() }
}

@Preview(name = "Gestapelt", device = "spec:width=1280dp,height=800dp,dpi=320")
@Composable
private fun StackedFacePreview() {
    HeimDashTheme { StackedFace() }
}
