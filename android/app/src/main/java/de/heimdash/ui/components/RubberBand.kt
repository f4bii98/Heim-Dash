package de.heimdash.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * Überziehen wie bei iOS: Am Ende einer Liste gleitet der Inhalt mit wachsendem Widerstand weiter und
 * federt zurück. Androids Stretch-Effekt skaliert dagegen die gerenderte Ebene, dabei werden Text und
 * Icons unscharf. Hier wird nur um ganze Pixel verschoben, also bleibt alles scharf.
 */
/** Restschwung (px/s), ab dem ein Schwung tatsächlich am Ende angeschlagen ist und überziehen darf. */
private const val MinOvershootVelocity = 600f

object RubberBandOverscrollFactory : OverscrollFactory {
    override fun createOverscrollEffect(): OverscrollEffect = RubberBandOverscroll()
    override fun equals(other: Any?): Boolean = other === this
    override fun hashCode(): Int = javaClass.hashCode()
}

internal class RubberBandOverscroll : OverscrollEffect {
    /** Wie weit der Inhalt gerade über das Ende hinaus verschoben ist. */
    var offset by mutableStateOf(Offset.Zero)
        private set
    private var settling by mutableStateOf(false)
    // Fensterhöhe bzw. -breite der Scrollfläche; begrenzt, wie weit sich der Inhalt ziehen lässt.
    private val extentX = mutableFloatStateOf(1f)
    private val extentY = mutableFloatStateOf(1f)

    override val isInProgress: Boolean get() = offset != Offset.Zero || settling

    override fun applyToScroll(delta: Offset, source: NestedScrollSource, performScroll: (Offset) -> Offset): Offset {
        // Erst ein bestehendes Überziehen zurücknehmen, wenn der Finger zurück zieht.
        val relaxX = relax(offset.x, delta.x)
        val relaxY = relax(offset.y, delta.y)
        offset = Offset(offset.x - relaxX, offset.y - relaxY)
        val relaxed = Offset(-relaxX, -relaxY)
        val left = delta - relaxed
        val consumed = performScroll(left)
        val rest = left - consumed
        // Nur der Finger zieht über das Ende hinaus; ein Schwung endet dort und federt in applyToFling.
        if (source == NestedScrollSource.UserInput && rest != Offset.Zero) {
            offset = Offset(stretch(offset.x, rest.x, extentX.floatValue), stretch(offset.y, rest.y, extentY.floatValue))
        }
        return relaxed + consumed
    }

    /** Wie viel von [delta] das Überziehen [current] zurücknimmt (negativ zum Vorzeichen von [current]). */
    private fun relax(current: Float, delta: Float): Float {
        if (current == 0f || delta == 0f || sign(current) == sign(delta)) return 0f
        return if (abs(delta) >= abs(current)) current else -delta
    }

    /** Je weiter schon gezogen, desto zäher: höchstens ein Drittel der Fläche. */
    private fun stretch(current: Float, delta: Float, extent: Float): Float {
        if (delta == 0f) return current
        val limit = extent / 3f
        val resistance = 0.55f * (1f - abs(current) / limit).coerceIn(0.08f, 1f)
        return (current + delta * resistance).coerceIn(-limit, limit)
    }

    override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity) {
        // performFling liefert den VERBRAUCHTEN Schwung, nicht den übrigen. Früher wurde er als Rest genommen: Nach jedem
        // Auslaufen mitten in der Liste war das fast der volle Anfangsschwung, und der Inhalt federte danach hin und her.
        val left = if (offset == Offset.Zero) velocity - performFling(velocity) else velocity
        settling = true
        try {
            // Übrig gebliebener Schwung schiebt den Inhalt kurz über das Ende, dann federt er zurück. Läuft ein Schwung
            // von selbst aus, bleibt ein kleiner Rest Geschwindigkeit übrig; der darf nicht überziehen, sonst wackelt
            // der Inhalt nach jedem Auslaufen einmal, auch mitten in der Liste.
            val start = offset
            fun overshoot(v: Float) = if (abs(v) < MinOvershootVelocity) 0f else v.coerceIn(-4000f, 4000f) * 0.35f
            val vx = if (start.x != 0f) 0f else overshoot(left.x)
            val vy = if (start.y != 0f) 0f else overshoot(left.y)
            val spec = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 260f)
            if (start.x != 0f || vx != 0f) animate(start.x, 0f, vx, spec) { v, _ -> offset = offset.copy(x = v) }
            if (start.y != 0f || vy != 0f) animate(start.y, 0f, vy, spec) { v, _ -> offset = offset.copy(y = v) }
        } finally {
            settling = false
        }
    }

    override val node: DelegatableNode = object : Modifier.Node(), LayoutModifierNode {
        override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
            val placeable = measurable.measure(constraints)
            extentX.floatValue = placeable.width.coerceAtLeast(1).toFloat()
            extentY.floatValue = placeable.height.coerceAtLeast(1).toFloat()
            return layout(placeable.width, placeable.height) {
                // Erst in der Ebene gelesen: Überziehen verschiebt nur, ohne neues Layout; ganze Pixel bleiben scharf.
                placeable.placeWithLayer(0, 0) {
                    translationX = offset.x.roundToInt().toFloat()
                    translationY = offset.y.roundToInt().toFloat()
                }
            }
        }
    }
}
