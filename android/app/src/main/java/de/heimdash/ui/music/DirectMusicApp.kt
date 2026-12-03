package de.heimdash.ui.music

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import de.heimdash.R

/**
 * Cover von YouTube Music, Spotify oder Music Assistant; ohne Bild (fehlt, lädt noch, Fehler) zeigt es [fallback]
 * oder eine Note. Laden, Verkleinern und Zwischenspeichern übernimmt [CoverArt].
 */
@Composable
internal fun DirectArtwork(url: String?, modifier: Modifier, fallback: (@Composable () -> Unit)? = null) {
    val sharp = url?.let(CoverArt::sharper)
    val artwork by produceState(sharp?.let { CoverArt.cached(it, CoverSize.Large) }, sharp) {
        value = sharp?.let { CoverArt.cached(it, CoverSize.Large) ?: CoverArt.load(it, CoverSize.Large) ?: url?.let { u -> CoverArt.load(u, CoverSize.Large) } }
    }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF292239)), contentAlignment = Alignment.Center) {
        artwork?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: fallback?.invoke()
            ?: Icon(painterResource(R.drawable.ic_music_note), null, tint = Color.White.copy(alpha = 0.4f))
    }
}
