package de.heimdash.ui.island

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Wie weit die Lasche im Ruhezustand ([DynamicIsland], `IslandMode.Rest`) in den Bildschirm ragt, damit Uhren, die oben
 * stehen (Foto-Uhr, Foto-Face), darunter ausweichen. [restBottomPx]: Unterkante der Ruhe-Lasche in Fensterkoordinaten,
 * 0, solange keine Ruhe-Lasche zu sehen ist. Gesetzt nur von [DynamicIsland].
 */
object LiveTabInsets {
    var restBottomPx by mutableFloatStateOf(0f)
        internal set
}

/**
 * Wie weit eine Fläche oben frei lassen muss, damit ihr Inhalt unter der Ruhe-Lasche steht, in Pixeln ab ihrer eigenen
 * Oberkante, weich animiert. [gap]: Abstand unter der Lasche. Den zurückgegebenen Modifier an die Fläche hängen, damit
 * ihre Lage im Fenster bekannt ist.
 */
@Composable
fun rememberRestTabClearance(gap: Dp = 28.dp): Pair<Modifier, Float> {
    var top by remember { mutableFloatStateOf(0f) }
    val gapPx = with(LocalDensity.current) { gap.toPx() }
    val bottom = LiveTabInsets.restBottomPx
    val target = if (bottom > 0f) (bottom - top + gapPx).coerceAtLeast(0f) else 0f
    val clearance by animateFloatAsState(target, tween(700, easing = FastOutSlowInEasing), label = "restTabClearance")
    val modifier = remember { Modifier.onGloballyPositioned { top = it.positionInWindow().y } }
    return modifier to clearance
}
