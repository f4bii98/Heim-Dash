package de.heimdash.ui.components

import de.heimdash.tr
import de.heimdash.R
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.ui.theme.HdColors
import kotlin.math.roundToInt

/**
 * Glas-Ziffernblock 3×4 wie bei der Alarmanlage. Mit [onConfirm] steht unten links ⌫ und rechts „OK“, ohne (die
 * PIN schickt sich bei der letzten Ziffer selbst ab) unten links nichts und rechts ⌫. [enabled] false sperrt alle Tasten.
 */
@Composable
fun DigitKeypad(
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onConfirm: (() -> Unit)? = null,
    enabled: Boolean = true,
    keySize: Dp = 84.dp,
) {
    val last = if (onConfirm != null) listOf("⌫", "0", "OK") else listOf("", "0", "⌫")
    val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), last)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                row.forEach { k ->
                    if (k.isEmpty()) {
                        Spacer(Modifier.size(keySize))
                        return@forEach
                    }
                    val ok = k == "OK"
                    Box(
                        Modifier
                            .size(keySize)
                            .pressable(pressedScale = 0.88f) {
                                if (!enabled) return@pressable
                                when (k) {
                                    "⌫" -> onDelete()
                                    "OK" -> onConfirm?.invoke()
                                    else -> onDigit(k[0])
                                }
                            }
                            .background(
                                when {
                                    ok -> HdColors.SystemGreen
                                    else -> Color.White.copy(alpha = if (enabled) 0.16f else 0.08f)
                                },
                                CircleShape,
                            )
                            .semantics { role = Role.Button; if (k == "⌫") contentDescription = tr(R.string.cmn_delete) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            k, fontSize = if (ok) 22.sp else 34.sp,
                            fontWeight = if (ok) FontWeight.SemiBold else FontWeight.Normal,
                            color = Color.White.copy(alpha = if (enabled) 1f else 0.4f),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Punkte für eingegebene Ziffern, mindestens [slots]. Ändert sich [shake] (etwa ein Zähler der Fehlversuche),
 * schüttelt die Reihe kurz wie bei iOS.
 */
@Composable
fun PinDots(filled: Int, modifier: Modifier = Modifier, slots: Int = 4, shake: Int = 0, color: Color = Color.White) {
    val offset = remember { Animatable(0f) }
    LaunchedEffect(shake) {
        if (shake == 0) return@LaunchedEffect
        for (x in listOf(-18f, 16f, -12f, 9f, -5f, 0f)) offset.animateTo(x, tween(45))
    }
    Row(
        modifier.height(18.dp).offset { IntOffset((offset.value * density).roundToInt(), 0) },
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        repeat(maxOf(slots, filled)) { i ->
            Box(
                Modifier
                    .size(16.dp)
                    .background(if (i < filled) color else Color.Transparent, CircleShape)
                    .border(1.5.dp, color.copy(alpha = 0.7f), CircleShape),
            )
        }
    }
}
