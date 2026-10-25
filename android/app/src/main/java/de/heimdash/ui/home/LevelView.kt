package de.heimdash.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.Device
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.InterDisplay
import kotlin.math.roundToInt

private val Pale = Color(0xFFDCE3EB)

/**
 * Vollbild-Regler für Licht und Rollladen, geöffnet per Halten auf die Kachel (nach HouseView):
 * Die Fläche füllt sich von unten in der Gerätefarbe bis zum aktuellen Wert, in der Mitte stehen
 * Icon und Prozentzahl. Überall auf- und abziehen verstellt den Wert relativ zum Finger;
 * ein Streifen ganz oben und ganz unten setzt direkt 100 % bzw. 0 %. Alle 10 % gibt es einen Klick.
 */
@Composable
fun LevelView(device: Device, onLevel: (Int) -> Unit, onToggle: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    val level by rememberUpdatedState(if (device.isOn) device.level else 0)
    val change by rememberUpdatedState(onLevel)
    // Beim Öffnen steigt die Füllung von unten auf den Wert; danach folgt sie dem Finger mit einer straffen Feder.
    val fill = remember { Animatable(0f) }
    LaunchedEffect(level) { fill.animateTo(level / 100f, spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val color = device.kind.color
    val onDark by animateColorAsState(
        if (level >= 50) HdColors.TextOnLight else Color(0xFF3A4452),
        tween(220),
        label = "ink",
    )

    Box(
        modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(Pale)
                val h = size.height * fill.value
                drawRect(color, topLeft = Offset(0f, size.height - h), size = Size(size.width, h))
            }
            .pointerInput(Unit) {
                val band = size.height * 0.06f
                fun set(v: Float) {
                    val next = v.coerceIn(0f, 100f)
                    if ((next / 10).toInt() != (dragValue / 10).toInt()) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    dragValue = next
                    change(next.roundToInt())
                }
                detectVerticalDragGestures(
                    onDragStart = { dragValue = level.toFloat() },
                    onVerticalDrag = { pointer, dy ->
                        pointer.consume()
                        when {
                            pointer.position.y < band -> set(100f)
                            pointer.position.y > size.height - band -> set(0f)
                            else -> set(dragValue - dy / size.height * 100f * 1.2f)
                        }
                    },
                )
            }
            // Tippen auf die Fläche tut nichts, damit es nicht an die Faces darunter geht.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(painterResource(device.kind.icon), null, tint = onDark, modifier = Modifier.size(72.dp))
            Spacer(Modifier.height(8.dp))
            Text(
                if (level == 0) "Aus" else "$level %",
                style = TextStyle(fontFeatureSettings = "tnum"),
                fontFamily = InterDisplay,
                fontWeight = FontWeight.Bold,
                fontSize = 120.sp,
                lineHeight = 124.sp,
                color = onDark,
            )
            Text(device.name, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = onDark)
        }
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(24.dp),
        ) {
            RoundKey(R.drawable.ic_close, "Schließen", onClose)
            Spacer(Modifier.weight(1f))
            RoundKey(R.drawable.ic_power, if (device.isOn) "Ausschalten" else "Einschalten") {
                onToggle()
            }
        }
    }
}

@Composable
private fun RoundKey(icon: Int, label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(60.dp)
            .pressable(pressedScale = 0.88f, onClick = onClick)
            .background(Color.Black.copy(alpha = 0.12f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = label, tint = Color(0xFF1D1D21), modifier = Modifier.size(28.dp))
    }
}
