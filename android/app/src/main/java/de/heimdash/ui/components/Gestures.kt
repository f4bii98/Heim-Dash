package de.heimdash.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.abs

enum class Edge { Top, Bottom }

/**
 * Wischen vom oberen oder unteren Rand zur Bildmitte. Läuft vor den Kindern (Initial-Pass),
 * damit Scrollflächen und Pager die Geste nicht abfangen, sobald sie als Randgeste erkannt ist.
 * [accept] entscheidet beim Aufsetzen, ob die Geste übernommen wird. Oben beginnt die Zone erst nach [topInset].
 */
fun Modifier.edgeSwipe(
    key: Any?,
    zone: Dp,
    topInset: Dp = 0.dp,
    accept: (Edge, Offset) -> Boolean,
    onDrag: (dy: Float) -> Unit,
    onEnd: (velocityY: Float) -> Unit,
): Modifier = pointerInput(key) {
    val zonePx = zone.toPx()
    val insetPx = topInset.toPx()
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val edge = when {
            down.position.y < insetPx -> return@awaitEachGesture
            down.position.y < insetPx + zonePx -> Edge.Top
            down.position.y > size.height - zonePx -> Edge.Bottom
            else -> return@awaitEachGesture
        }
        val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }

        // Erst übernehmen, wenn der Finger eindeutig vom Rand weg zur Mitte zieht.
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                ?: return@awaitEachGesture
            if (!change.pressed) return@awaitEachGesture
            tracker.addPosition(change.uptimeMillis, change.position)
            val d = change.position - down.position
            val inward = if (edge == Edge.Top) d.y else -d.y
            // Unten greift auch ein schräger Wisch aus der Ecke, wie man ihn am Wandtablet mit dem Daumen macht.
            // Oben bleibt es streng, sonst bekäme das Panel waagrechte Wische über die Faces.
            val sideways = if (edge == Edge.Bottom) 2.5f * abs(d.y) else abs(d.y)
            if (abs(d.x) > slop && abs(d.x) > sideways) return@awaitEachGesture
            if (inward < -slop) return@awaitEachGesture
            if (inward > slop) {
                if (!accept(edge, down.position)) return@awaitEachGesture
                change.consume()
                break
            }
        }

        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
            tracker.addPosition(change.uptimeMillis, change.position)
            change.consume()
            if (!change.pressed) break
            onDrag(change.position.y - change.previousPosition.y)
        }
        onEnd(tracker.calculateVelocity().y)
    }
}

/**
 * Waagrechtes Wischen nach links, das ein Pager am Ende nicht mehr verwerten kann.
 * Übernimmt die Berührung vor den Kindern, wenn [active] beim Überschreiten der Schwelle wahr ist.
 */
fun Modifier.swipePastEnd(
    active: () -> Boolean,
    onDrag: (dx: Float) -> Unit,
    onEnd: (velocityX: Float) -> Unit,
): Modifier = pointerInput(Unit) {
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                ?: return@awaitEachGesture
            if (!change.pressed || change.isConsumed) return@awaitEachGesture
            tracker.addPosition(change.uptimeMillis, change.position)
            val d = change.position - down.position
            if (abs(d.y) > slop && abs(d.y) > abs(d.x)) return@awaitEachGesture
            if (d.x > slop) return@awaitEachGesture
            if (d.x < -slop) {
                if (!active()) return@awaitEachGesture
                change.consume()
                break
            }
        }
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
            tracker.addPosition(change.uptimeMillis, change.position)
            change.consume()
            if (!change.pressed) break
            onDrag(change.position.x - change.previousPosition.x)
        }
        onEnd(tracker.calculateVelocity().x)
    }
}

/**
 * Merkt sich, wann zuletzt ein Element einen langen Druck selbst ausgewertet hat (z. B. eine Kachel,
 * die ihren Vollbild-Regler öffnet). [longPressAnywhere] lässt solchen Berührungen dann den Vortritt.
 */
object LongPressClaims {
    var lastClaim = 0L
        private set

    fun claim() {
        lastClaim = SystemClock.uptimeMillis()
    }
}

/**
 * Langer Druck irgendwo auf der Fläche, auch über antippbaren Kacheln.
 * Nach dem Auslösen gehört der Rest der Berührung dieser Geste. Hat ein Kind den langen Druck schon
 * beansprucht ([LongPressClaims]), bleibt die Geste still.
 */
fun Modifier.longPressAnywhere(enabled: Boolean, onLongPress: () -> Unit): Modifier =
    if (!enabled) this else pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            // Ergebnis null heißt: Zeit abgelaufen, ohne dass der Finger losgelassen oder bewegt wurde.
            // Etwas länger als der System-Wert, damit Kinder mit eigenem langen Druck zuerst dran sind.
            val cancelled = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis + 150) {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    val moved = (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                    if (!change.pressed || change.isConsumed || moved) break
                }
                true
            }
            if (cancelled != null || LongPressClaims.lastClaim >= down.uptimeMillis) return@awaitEachGesture
            onLongPress()
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }

/**
 * Setzt den Wert sofort, ohne auf den nächsten Frame zu warten. So gehen bei
 * mehreren Fingerbewegungen pro Frame keine Schritte verloren.
 */
fun Animatable<Float, AnimationVector1D>.snapNow(scope: CoroutineScope, value: Float) {
    scope.launch(start = CoroutineStart.UNDISPATCHED) { snapTo(value) }
}
