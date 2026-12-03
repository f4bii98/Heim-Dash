package de.heimdash.ui.components

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

/**
 * Wahr, wenn das System keine Animationen möchte (Entwickleroptionen oder Bedienungshilfen
 * „Animationen entfernen“ setzen die Animator-Dauer auf 0). Dauerhafte Animationen stehen dann still.
 */
val LocalReducedMotion = staticCompositionLocalOf { false }

@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/**
 * Gemeinsame Bewegungs-Tokens. Dauern in Millisekunden für `tween(...)`, dazu fertige Specs.
 * - [Quick]: Rückmeldung auf Druck, Ein-/Ausblenden kleiner Teile (Pillen, Häkchen, Dialog-Abdunklung).
 * - [Standard]: Wechsel von Inhalt, Dialoge ein/aus, Farbwechsel beim Schalten.
 * - [Emphasized]: große Flächen und Vollbilder, die herein- oder hinausgleiten.
 * - [defaultSpring] / [DefaultSpring]: alles, was der Finger bewegt hat oder nachfedern soll (Auswahl, Lage, Größe).
 * Bei [LocalReducedMotion] statt Bewegung nur blenden oder springen.
 */
object HdMotion {
    const val Quick = 160
    const val Standard = 220
    const val Emphasized = 400

    /** Abbremskurve für [emphasized] (Material „emphasized decelerate“): startet zügig, läuft lange aus. */
    val EmphasizedEasing: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    fun <T> quick(): TweenSpec<T> = tween(Quick, easing = FastOutSlowInEasing)

    fun <T> standard(): TweenSpec<T> = tween(Standard, easing = FastOutSlowInEasing)

    fun <T> emphasized(): TweenSpec<T> = tween(Emphasized, easing = EmphasizedEasing)

    /** Ruhige Feder ohne sichtbares Überschwingen, dieselbe wie [SlideSpring] der Auswahl-Highlights. */
    fun <T> defaultSpring(visibilityThreshold: T? = null): SpringSpec<T> =
        spring(dampingRatio = 0.86f, stiffness = 520f, visibilityThreshold = visibilityThreshold)
}

/** Feder-Standard für Float-Werte, z. B. `animateFloatAsState(x, DefaultSpring)`. */
val DefaultSpring: SpringSpec<Float> = HdMotion.defaultSpring()
