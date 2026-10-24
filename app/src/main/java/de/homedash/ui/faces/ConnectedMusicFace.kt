package de.homedash.ui.faces

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import de.homedash.ui.music.DirectMusicWidget

@Composable
fun MusicFace(modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        DirectMusicWidget(Modifier.size(minOf(maxWidth, maxHeight) * 0.9f).clip(RoundedCornerShape(28.dp)))
    }
}
