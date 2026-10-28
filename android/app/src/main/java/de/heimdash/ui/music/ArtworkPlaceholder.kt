package de.heimdash.ui.music

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import de.heimdash.R

/**
 * Ersatz-Cover, wenn ein Titel kein Bild hat oder es noch lädt: ruhiger Verlauf in einer von
 * sieben Apple-artigen Farbfamilien und eine weiße Note. Die Farbe folgt fest aus [seed]
 * (meist der Titel), damit derselbe Eintrag überall gleich aussieht.
 *
 * Bewusst eigenständig gehalten, damit es sich später mit dem Ersatz-Cover der Musik-Widgets
 * zusammenführen lässt: Eingabe ist nur ein Text, Ausgabe nur eine Fläche ohne eigene Rundung.
 */
@Composable
fun ArtworkPlaceholder(seed: String, modifier: Modifier = Modifier) {
    val (light, dark) = placeholderColors(seed)
    Box(
        modifier.drawWithCache {
            val base = Brush.linearGradient(listOf(light, dark), Offset.Zero, Offset(size.width, size.height))
            val glow = Brush.radialGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent), Offset(size.width * 0.2f, size.height * 0.15f), size.maxDimension * 0.75f)
            onDrawBehind {
                drawRect(base)
                drawRect(glow)
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        // Die Note wächst mit der Fläche: 36 % der kürzeren Seite.
        Icon(
            painterResource(R.drawable.ic_music_note), null, tint = Color.White.copy(alpha = 0.88f),
            modifier = Modifier.layout { measurable, constraints ->
                val side = (minOf(constraints.maxWidth, constraints.maxHeight) * 0.36f).toInt().coerceAtLeast(1)
                val placeable = measurable.measure(constraints.copy(minWidth = side, maxWidth = side, minHeight = side, maxHeight = side))
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            },
        )
    }
}

private val families = listOf(
    Color(0xFFFF5E7E) to Color(0xFFB0244A), // Rosa
    Color(0xFFFF9F43) to Color(0xFFC2410C), // Orange
    Color(0xFFB57BFF) to Color(0xFF5B2A9E), // Violett
    Color(0xFF5AA9FF) to Color(0xFF1F4FA8), // Blau
    Color(0xFF41D1C6) to Color(0xFF0F6E78), // Türkis
    Color(0xFF7ED67A) to Color(0xFF2C7A3A), // Grün
    Color(0xFF8C93FF) to Color(0xFF34338F), // Indigo
)

/** Helle und dunkle Farbe des Ersatz-Covers; auch der Hintergrund von „Jetzt läuft“ nutzt sie ohne Cover. */
internal fun placeholderColors(seed: String): Pair<Color, Color> = families[Math.floorMod(seed.hashCode(), families.size)]
