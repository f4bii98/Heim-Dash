package de.heimdash.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Jede interne App lässt sich am oberen Fensterrand greifen und nach unten schließen.
 * [onPull] meldet, wie weit das Fenster heruntergezogen ist (Anteil der Höhe), damit dahinter etwas erscheinen kann.
 */
fun Modifier.appPullDown(onPull: (Float) -> Unit = {}, onClose: () -> Unit): Modifier = composed {
    val close by rememberUpdatedState(onClose)
    val pull by rememberUpdatedState(onPull)
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var height by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(offset) { snapshotFlow { offset.value / height }.collect { pull(it) } }
    // Pointer-Koordinaten bleiben außerhalb der verschobenen Grafik und folgen damit dem Finger 1:1.
    onSizeChanged { height = it.height.toFloat().coerceAtLeast(1f) }.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.position.y > 128.dp.toPx()) return@awaitEachGesture
            val velocity = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
            val slop = viewConfiguration.touchSlop
            var distance = offset.value
            var dragging = false
            var released = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                velocity.addPointerInputChange(change)
                if (!dragging) {
                    if (!change.pressed || change.isConsumed) break
                    val delta = change.position - down.position
                    if (delta.y < -slop || (abs(delta.x) > slop && abs(delta.x) > delta.y)) break
                    if (delta.y <= slop) continue
                    dragging = true
                    distance = (delta.y - slop).coerceAtLeast(0f)
                } else if (!change.pressed) {
                    change.consume()
                    released = true
                    break
                } else {
                    distance = (distance + change.position.y - change.previousPosition.y).coerceAtLeast(0f)
                }
                change.consume()
                val position = distance
                scope.launch { offset.snapTo(position) }
            }
            if (dragging) {
                val speed = velocity.calculateVelocity().y
                val dismiss = released && (distance > 90.dp.toPx() || (distance > 24.dp.toPx() && speed > 650f))
                scope.launch {
                    if (dismiss) {
                        offset.animateTo(size.height.toFloat(), spring(stiffness = 500f))
                        close()
                    } else offset.animateTo(0f, spring())
                }
            }
        }
    }.graphicsLayer { translationY = offset.value }
}
