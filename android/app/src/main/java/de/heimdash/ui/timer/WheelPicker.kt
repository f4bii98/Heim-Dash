package de.heimdash.ui.timer

import android.view.SoundEffectConstants
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.ui.theme.InterDisplay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import de.heimdash.ui.components.pressable
import kotlin.math.abs
import de.heimdash.ui.theme.Inter

/** So oft wiederholt sich die Skala; genug, dass niemand ans Ende dreht. */
private const val Loops = 400

/**
 * Drehrad wie bei Apple: endlos, rastet weich auf der mittleren Zeile ein, Haptik pro Raste. Die Zeilen
 * kippen zum Rand hin weg und blenden oben und unten aus; die Mitte ist hinterlegt. [label] steht rechts neben
 * der Mitte, z. B. „Min“. Ändert sich [value] von außen (Schnellwahl), dreht das Rad dorthin.
 */
@Composable
fun WheelPicker(
    count: Int,
    value: Int,
    onValue: (Int) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    rowHeight: Dp = 64.dp,
    visibleRows: Int = 5,
) {
    val middle = Loops / 2 * count
    val state = rememberLazyListState(initialFirstVisibleItemIndex = middle + value - visibleRows / 2)
    val rowPx = with(LocalDensity.current) { rowHeight.toPx() }
    val centered by remember(state) { derivedStateOf { state.centeredIndex() } }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val report by rememberUpdatedState(onValue)

    // Rückmeldung bei jeder überquerten Raste; den ausgewählten Wert erst nach dem Einrasten übernehmen.
    LaunchedEffect(state, count) {
        snapshotFlow { centered }.filterNotNull().distinctUntilChanged().drop(1).collect {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            view.playSoundEffect(SoundEffectConstants.CLICK)
        }
    }
    LaunchedEffect(state, count) {
        snapshotFlow { centered.takeUnless { state.isScrollInProgress } }.filterNotNull().distinctUntilChanged().collect { index ->
            report(index.mod(count))
        }
    }
    // Wert von außen: auf kürzestem Weg hindrehen.
    LaunchedEffect(value, count) {
        val current = state.centeredIndex() ?: return@LaunchedEffect
        if (current.mod(count) == value || state.isScrollInProgress) return@LaunchedEffect
        var steps = value - current.mod(count)
        if (steps > count / 2) steps -= count
        if (steps < -count / 2) steps += count
        state.animateScrollBy(steps * rowPx + state.centerError())
    }

    Box(modifier.width(132.dp).height(rowHeight * visibleRows).semantics { contentDescription = "$value $label" }, contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(rowHeight)
                .background(Color.White.copy(alpha = 0.1f), RoundedCornerShape(16.dp)),
        )
        LazyColumn(
            state = state,
            flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Center),
            modifier = Modifier
                .fillMaxWidth()
                .height(rowHeight * visibleRows)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent { fadeEdges() },
        ) {
            items(count * Loops) { index ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(rowHeight)
                        .pressable(pressedScale = 1f) {
                            scope.launch { state.animateScrollBy(state.distanceFromCenter(index)) }
                        }
                        .graphicsLayer {
                            // Abstand zur Mitte in Zeilen, erst beim Zeichnen gelesen: kein Neukomponieren beim Drehen.
                            val distance = state.distanceFromCenter(index) / rowPx
                            val d = abs(distance).coerceAtMost(visibleRows / 2f + 0.5f)
                            rotationX = (distance * -18f).coerceIn(-70f, 70f)
                            scaleX = 1f - d * 0.06f
                            scaleY = 1f - d * 0.06f
                            alpha = 1f - d * 0.28f
                            // Um die rechte Kante der Zahl verkleinern, damit alle Zahlen bündig mit dem Wert in der Box stehen.
                            if (size.width > 0f) transformOrigin = TransformOrigin(1f - NumberEnd.toPx() / size.width, 0.5f)
                        }
                        .padding(end = NumberEnd),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Text(
                        "${index.mod(count)}",
                        style = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum"),
                        fontFamily = InterDisplay,
                        fontSize = (rowHeight.value * 0.72f).sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
        Text(
            label,
            Modifier.align(Alignment.CenterEnd).padding(end = 10.dp),
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Abstand der Zahlen vom rechten Rand, Platz für die Einheit. */
private val NumberEnd = 52.dp

/** Index der Zeile, die gerade die Mitte überdeckt. */
private fun LazyListState.centeredIndex(): Int? {
    val info = layoutInfo
    val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
    return info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - center) }?.index
}

/** Wie weit die mittlere Zeile noch neben der Mitte steht, in Pixeln. */
private fun LazyListState.centerError(): Float {
    val info = layoutInfo
    val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
    val item = info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - center) } ?: return 0f
    return (item.offset + item.size / 2 - center).toFloat()
}

private fun LazyListState.distanceFromCenter(index: Int): Float {
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return 0f
    val center = (info.viewportStartOffset + info.viewportEndOffset) / 2f
    return item.offset + item.size / 2f - center
}

/** Oben und unten weich ausblenden. */
private fun ContentDrawScope.fadeEdges() {
    drawContent()
    drawRect(
        Brush.verticalGradient(
            0f to Color.Transparent,
            0.32f to Color.Black,
            0.68f to Color.Black,
            1f to Color.Transparent,
        ),
        blendMode = BlendMode.DstIn,
    )
}
