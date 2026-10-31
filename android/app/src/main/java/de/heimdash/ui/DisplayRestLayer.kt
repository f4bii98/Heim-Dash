package de.heimdash.ui

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.heimdash.data.AmbientLight
import de.heimdash.data.DisplayRest
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Regelt die Fensterhelligkeit: im Schwarz-Fenster auf das Minimum, mit Auto-Helligkeit nach [AmbientLight], sonst
 * wie vom System eingestellt. Die Helligkeit gleitet in kleinen Schritten, damit kein Sprung auffällt.
 */
@Composable
fun ScreenBrightness(black: Boolean) {
    val activity = LocalActivity.current ?: return
    val context = LocalContext.current
    val auto = DisplayRest.settings.autoBrightness
    LifecycleResumeEffect(auto) {
        AmbientLight.listen(context, auto)
        onPauseOrDispose { AmbientLight.listen(context, false) }
    }
    var applied by remember { mutableFloatStateOf(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) }
    LaunchedEffect(activity, black, auto) {
        snapshotFlow {
            when {
                black -> 0f
                auto -> AmbientLight.level ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                else -> WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }.collect { target ->
            fun set(value: Float) {
                applied = value
                activity.window.attributes = activity.window.attributes.apply { screenBrightness = value }
            }
            // Zurück zur Systemhelligkeit oder in die Nacht: sofort; sonst sanft nachführen.
            if (target < 0f || applied < 0f || black) {
                set(target)
                return@collect
            }
            while (abs(applied - target) > 0.005f) {
                set(applied + (target - applied).coerceIn(-BrightnessStep, BrightnessStep))
                delay(40)
            }
            set(target)
        }
    }
}

private const val BrightnessStep = 0.02f

/** Schwarzes Bild im Ruhe-Fenster; der Bildschirm bleibt an, die erste Berührung weckt nur auf. */
@Composable
fun BlackoutLayer(black: Boolean) {
    val alpha by animateFloatAsState(if (black) 1f else 0f, tween(if (black) 3_000 else 250), label = "blackout")
    if (alpha > 0f) Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }.background(Color.Black))
}
