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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.heimdash.data.AmbientLight
import de.heimdash.data.DisplayRest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs

/**
 * Regelt die Fensterhelligkeit: im Schwarz-Fenster auf das Minimum, mit Auto-Helligkeit nach [AmbientLight] samt
 * Versatz des Reglers, sonst nach dem Regler oder wie vom System eingestellt.
 *
 * Neue Ziele der Automatik blendet sie über mehrere Sekunden über (immer langsamer zum Ziel hin), damit kein Sprung
 * auffällt; dem Regler folgt sie sofort. Das Fenster wird dabei höchstens alle [FadeTickMs] angefasst und nur, solange
 * sich etwas ändert.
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
    // Die Uhrzeit fließt in die Kurve ein; einmal pro Minute genügt. Nur im snapshotFlow gelesen, also ohne Neukomposition.
    val minute = produceState(AmbientLight.nowMinute()) {
        while (true) {
            delay(60_000L - System.currentTimeMillis() % 60_000L)
            value = AmbientLight.nowMinute()
        }
    }
    var applied by remember { mutableFloatStateOf(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) }
    LaunchedEffect(activity, black, auto) {
        var fromBlack = applied == 0f
        snapshotFlow {
            when {
                black -> 0f
                else -> AmbientLight.target(auto, minute.value)
            }
        }.collectLatest { target ->
            fun set(value: Float) {
                applied = value
                activity.window.attributes = activity.window.attributes.apply { screenBrightness = value }
            }
            // Systemhelligkeit, ins oder aus dem Schwarz-Fenster und beim Ziehen am Regler: sofort.
            if (target < 0f || applied < 0f || black || fromBlack || AmbientLight.userActive()) {
                fromBlack = black
                set(target)
                return@collectLatest
            }
            while (abs(applied - target) > FadeDone) {
                val d = target - applied
                val step = maxOf(abs(d) * FadeTickMs / FadeTauMs, FadeMinStep).coerceAtMost(abs(d))
                set(applied + if (d > 0f) step else -step)
                delay(FadeTickMs)
            }
            set(target)
        }
    }
}

private const val FadeTickMs = 50L
/** Zeitkonstante des Überblendens: nach etwa 1,5 s ist knapp zwei Drittel geschafft, nach 5–8 s alles. */
private const val FadeTauMs = 1_500f
private const val FadeMinStep = 0.002f
private const val FadeDone = 0.5f / 255f

/** Schwarzes Bild im Ruhe-Fenster; der Bildschirm bleibt an, die erste Berührung weckt nur auf. */
@Composable
fun BlackoutLayer(black: Boolean) {
    val alpha by animateFloatAsState(if (black) 1f else 0f, tween(if (black) 3_000 else 250), label = "blackout")
    if (alpha > 0f) Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }.background(Color.Black))
}
