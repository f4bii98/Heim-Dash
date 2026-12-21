package de.heimdash.ui.panels

import de.heimdash.tr
import de.heimdash.R
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.data.HomeState
import de.heimdash.ui.cameras.CameraBrowser
import de.heimdash.ui.cameras.CameraFeed
import de.heimdash.ui.cameras.CameraFreshness
import de.heimdash.ui.cameras.doorbellCamera
import kotlinx.coroutines.delay

/** So lange bleibt das Klingelbild stehen, wenn niemand es antippt. */
private const val ShowMs = 30_000L

/**
 * Türklingel wie bei HomeView: Sobald es klingelt, erscheint das Livebild der Haustür randlos über allem, oben
 * Kameraname und „Standbild · vor … s“. Antippen öffnet die Live-Ansicht mit Gegensprechen, Kurzbefehlen
 * und Ereignisliste; bleibt das Bild unberührt, verschwindet es nach 30 Sekunden von selbst.
 */
@Composable
fun DoorbellView(home: HomeState, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val close by rememberUpdatedState(onClose)
    val camera = remember { doorbellCamera() }
    var live by remember { mutableStateOf(false) }
    LaunchedEffect(live) {
        if (live) return@LaunchedEffect
        delay(ShowMs)
        close()
    }
    AnimatedContent(
        targetState = live,
        transitionSpec = { (fadeIn(tween(220)) + scaleIn(tween(260), initialScale = 1.04f)) togetherWith fadeOut(tween(160)) },
        label = "doorbell",
        modifier = modifier.fillMaxSize().background(Color.Black),
    ) { showLive ->
        if (showLive) {
            CameraBrowser(home, initial = camera.id, onClose = onClose, Modifier.windowInsetsPadding(WindowInsets.safeDrawing))
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .semantics { contentDescription = tr(R.string.bell_ringing, camera.name) }
                    .clickable(remember { MutableInteractionSource() }, indication = null) { live = true },
            ) {
                // Randlos über allem; erst die Live-Ansicht zeigt das ganze Bild mit Rändern.
                CameraFeed(camera, home, Modifier.fillMaxSize(), fit = false)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)))
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(start = 32.dp, end = 32.dp, top = 20.dp, bottom = 56.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(camera.name, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    CameraFreshness(camera, fontSize = 17.sp, color = Color.White.copy(alpha = 0.75f))
                }
            }
        }
    }
}
