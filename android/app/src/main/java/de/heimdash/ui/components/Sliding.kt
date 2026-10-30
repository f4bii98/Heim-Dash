package de.heimdash.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.launch

/** Feder für gleitende Auswahl: zügig, ohne Nachschwingen. */
val SlideSpring: AnimationSpec<Rect> = spring(dampingRatio = 0.86f, stiffness = 520f)

/**
 * Gleitende Auswahl hinter dem Inhalt, wie bei Apple: Das Highlight wandert weich vom alten zum neuen Ziel,
 * statt zu springen. [target] rechnet das Zielrechteck aus der eigenen Größe aus (null = nichts gewählt, das
 * Highlight blendet aus); es wird neu gefragt, wenn sich [key] oder die Größe ändert. Größenwechsel springen.
 * Gezeichnet wird nur im Zeichenschritt, die Animation löst keine Neuzusammensetzung aus.
 */
@Composable
fun Modifier.slidingHighlight(
    key: Any?,
    color: Color,
    radius: Dp,
    spec: AnimationSpec<Rect> = SlideSpring,
    target: Density.(IntSize) -> Rect?,
): Modifier {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val rect = remember { Animatable(Rect.Zero, Rect.VectorConverter) }
    val alpha = remember { Animatable(0f) }
    val lastSize = remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    LaunchedEffect(key, size) {
        if (size == IntSize.Zero) return@LaunchedEffect
        val t = density.target(size)
        val resized = lastSize.value != size
        lastSize.value = size
        when {
            t == null -> alpha.animateTo(0f, tween(160))
            alpha.value == 0f || resized -> {
                rect.snapTo(t)
                alpha.animateTo(1f, tween(160))
            }
            else -> {
                launch { alpha.animateTo(1f, tween(160)) }
                rect.animateTo(t, spec)
            }
        }
    }
    return this
        .onSizeChanged { size = it }
        .drawBehind {
            val a = alpha.value
            if (a == 0f) return@drawBehind
            val r = rect.value
            drawRoundRect(color.copy(alpha = color.alpha * a), r.topLeft, r.size, CornerRadius(radius.toPx()))
        }
}

/**
 * Segment-Umschalter mit gleitendem Highlight. [item] zeichnet jede Option selbst und bekommt, ob sie aktiv ist.
 * Wird app-weit genutzt (Einstellungen, Musik, Faces), damit alle Umschalter gleich gleiten.
 */
@Composable
fun SlidingSegmented(
    count: Int,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    track: Color = Color.White.copy(alpha = 0.08f),
    indicator: Color = HdColors.TileOn,
    gap: Dp = 4.dp,
    item: @Composable (index: Int, active: Boolean) -> Unit,
) {
    val bounds = remember(count) { mutableStateListOf<Rect?>().apply { repeat(count) { add(null) } } }
    Row(
        modifier
            .clip(CircleShape)
            .drawBehind { drawRect(track) }
            .padding(4.dp)
            .slidingHighlight(selected to bounds.getOrNull(selected), indicator, radius = 999.dp) { bounds.getOrNull(selected) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { i ->
            if (i > 0) Box(Modifier.padding(start = gap))
            Box(
                Modifier
                    .onGloballyPositioned { bounds[i] = it.boundsInParent() }
                    .clip(CircleShape)
                    .pressable(onClick = { onSelect(i) }),
                contentAlignment = Alignment.Center,
            ) { item(i, i == selected) }
        }
    }
}

/** Textsegmente im Standardstil: helle Kapsel für die gewählte Option, die beim Wechsel gleitet. */
@Composable
fun SegmentedControl(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    SlidingSegmented(options.size, selected, onSelect, modifier) { i, active ->
        val ink by animateColorAsState(if (active) HdColors.TextOnLight else Color.White, tween(200), label = "segInk")
        Text(options[i], Modifier.padding(horizontal = 18.dp, vertical = 10.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ink)
    }
}
