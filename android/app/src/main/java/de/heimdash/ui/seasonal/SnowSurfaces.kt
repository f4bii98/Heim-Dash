package de.heimdash.ui.seasonal

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned

/**
 * Flächen, auf denen Schnee liegen bleiben kann (die Kacheln der Faces), in Koordinaten des Fensters. Die
 * Schnee-Ebene liest sie in jedem Bild; Compose-Zustand ist das bewusst nicht, damit Verschieben keine Neukomposition
 * auslöst. Alles auf dem Hauptthread.
 */
internal object SnowSurfaces {
    class Surface(val key: Any, var rect: Rect, val corner: Float)

    val all = LinkedHashMap<Any, Surface>()

    /** Letzte Berührung im Fenster und wann (uptimeMillis); die Schnee-Ebene schüttelt dort den Schnee ab. */
    var pokeAt: Offset? = null
        private set
    var pokeTime = 0L
        private set

    fun poke(position: Offset, time: Long) {
        pokeAt = position
        pokeTime = time
    }

    fun put(key: Any, rect: Rect, corner: Float) {
        val existing = all[key]
        if (existing == null) all[key] = Surface(key, rect, corner) else existing.rect = rect
    }

    fun remove(key: Any) {
        all.remove(key)
    }
}

/**
 * Meldet diese Fläche als Kachel, auf deren Oberkante Schnee liegen bleiben kann. [cornerFraction]: Eckenradius als
 * Anteil der kürzeren Seite, damit der Schnee an den runden Ecken ausläuft.
 */
fun Modifier.snowSurface(cornerFraction: Float = 0.2f): Modifier = composed {
    val key = remember { Any() }
    DisposableEffect(key) { onDispose { SnowSurfaces.remove(key) } }
    onGloballyPositioned { coordinates ->
        val bounds = coordinates.boundsInRoot()
        if (bounds.width < 1f || bounds.height < 1f) SnowSurfaces.remove(key)
        else SnowSurfaces.put(key, bounds, minOf(bounds.width, bounds.height) * cornerFraction)
    }
}
