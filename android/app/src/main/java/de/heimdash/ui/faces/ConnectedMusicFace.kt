package de.heimdash.ui.faces

import de.heimdash.ui.components.SquircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import de.heimdash.ui.music.MusicWidget

@Composable
fun MusicFace(modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxSize().background(Color.Black).padding(bottom = LocalFaceSnowInset.current), contentAlignment = Alignment.Center) {
        MusicWidget(Modifier.size(minOf(maxWidth, maxHeight) * 0.9f).clip(SquircleShape(28.dp)))
    }
}
