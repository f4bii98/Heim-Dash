package de.heimdash.ui.panels

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import de.heimdash.data.HomeState
import de.heimdash.ui.cameras.CameraView
import de.heimdash.ui.cameras.camera

/** So lange bleibt das Kamerabild nach dem Klingeln stehen. */
private const val ShowMs = 30_000

/**
 * Türklingel: Die Haustür-Kamera erscheint von selbst über allem, sobald es klingelt, mit Summer,
 * Türschloss und Außenlicht als Kurzbefehle. Nach 30 Sekunden verschwindet sie wieder;
 * ein Balken unten zeigt die verbleibende Zeit, das Kreuz schließt früher.
 */
@Composable
fun DoorbellView(home: HomeState, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val close by rememberUpdatedState(onClose)
    val left = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        left.animateTo(0f, tween(ShowMs, easing = LinearEasing))
        close()
    }
    Box(modifier.background(Color(0xFF0D1626)).windowInsetsPadding(WindowInsets.safeDrawing)) {
        CameraView(
            camera("door"), home,
            onClose = onClose,
            onShowAll = null,
            header = "Es klingelt · Haustür",
            footer = {
                Box(it.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.2f))) {
                    Box(Modifier.fillMaxWidth(left.value).height(5.dp).background(Color.White.copy(alpha = 0.85f)))
                }
            },
        )
    }
}
