package de.heimdash.ui.seasonal

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import de.heimdash.data.Seasonal
import de.heimdash.data.SeasonalOccasion
import de.heimdash.data.adventCandles
import de.heimdash.ui.faces.rememberNow
import kotlinx.coroutines.isActive

/**
 * Weihnachtliche Ebene über Sperrbildschirm ([lockScreen]) oder Faces: Schneefall in drei Tiefen, Schneewehe unten,
 * Schnee auf den Kacheln, Lichterkette und ab und zu Besuch. Läuft nur, solange [visible] ist (jemand da, nicht
 * abgedunkelt) und saisonale Effekte samt Weihnachten in den Einstellungen aktiv sind; sonst zeichnet sie nichts und kostet nichts.
 * Fängt keine Berührungen ab. [scrollPx] liefert die Wischposition der Faces in Pixeln: Beim Wechsel zwischen den
 * Faces wandert der Schnee mit, vordere Flocken ganz, hintere weniger (Tiefe).
 *
 * Auf dem Sperrbildschirm zeichnet diese Ebene nur den Vordergrund (nahe Flocken, Schneewehe). Was hinter die
 * Personen des Fotos gehört (Lichterkette, Besuch, ferne Flocken), malt [ChristmasBackdrop] im Foto selbst.
 */
@Composable
fun ChristmasLayer(
    visible: Boolean,
    lockScreen: Boolean,
    modifier: Modifier = Modifier,
    /** Angehalten: Die Flocken bleiben stehen und es wird nichts neu gezeichnet (siehe Aufrufer). */
    paused: Boolean = false,
    /** Ohne Ausblenden verschwinden, weil etwas darüber liegt; das Ausblenden würde nur unsichtbar Zeit kosten. */
    hideInstantly: Boolean = false,
    /** Zusätzliche Deckkraft, etwa beim Hereingleiten des Startbildschirms; nur im Zeichnen gelesen. */
    cover: () -> Float = { 1f },
    scrollPx: () -> Float = { 0f },
) {
    val context = LocalContext.current
    remember(context) { Seasonal.load(context.applicationContext) }
    val settings = Seasonal.settings
    val now by rememberNow()
    val active = visible && settings.active(SeasonalOccasion.Christmas, now.toLocalDate())
    val alpha by animateFloatAsState(
        if (active) 1f else 0f,
        if (!active && hideInstantly) androidx.compose.animation.core.snap() else tween(if (active) 1_500 else 600),
        label = "christmas",
    )
    if (!active && alpha == 0f) return

    val density = LocalDensity.current.density
    val scene = remember { WinterScene() }
    val sprite = remember { softFlake() }
    val frame = remember { mutableLongStateOf(0L) }
    scene.dp = density
    scene.snow = settings.snow
    scene.tiles = settings.snowOnTiles
    scene.visitors = settings.visitors
    scene.lockScreen = lockScreen
    val today = now.toLocalDate()
    scene.christmasEve = today.monthValue == 12 && today.dayOfMonth == 24
    scene.adventCandles = if (lockScreen && settings.advent) adventCandles(today) else 0

    val lights = lockScreen && settings.lights
    SideEffect {
        ChristmasBackdropState.scene = scene
        ChristmasBackdropState.lockScreen = lockScreen
        ChristmasBackdropState.sprite = sprite
        ChristmasBackdropState.lights = lights
        ChristmasBackdropState.alpha = alpha
    }
    DisposableEffect(scene) { onDispose { ChristmasBackdropState.scene = null } }

    LaunchedEffect(scene, paused) {
        if (paused) return@LaunchedEffect
        var last = 0L
        while (isActive) {
            withFrameNanos { nanos ->
                val dt = if (last == 0L) 0.016f else (nanos - last) / 1e9f
                last = nanos
                scene.scrollTo(scrollPx())
                scene.step(dt, demo = Seasonal.takeDemo())
                frame.longValue = nanos
                ChristmasBackdropState.frame.longValue = nanos
            }
        }
    }

    Canvas(
        modifier
            .onGloballyPositioned { scene.origin = it.positionInRoot() }
            .graphicsLayer {
                this.alpha = alpha * cover().coerceIn(0f, 1f)
                // Angehalten ist der Inhalt fest: als fertiges Bild zwischenspeichern, dann kostet das Überblenden nur
                // das Zusammensetzen. Läuft der Schnee, Transparenz je Zeichenbefehl statt über einen bildschirmgroßen
                // Zwischenpuffer, der in jedem Bild neu gerendert würde.
                compositingStrategy = if (paused) CompositingStrategy.Offscreen else CompositingStrategy.ModulateAlpha
            },
    ) {
        // Nur im Zeichnen gelesen: Jedes Bild zeichnet neu, ohne die Ebene neu zu komponieren.
        frame.longValue
        scene.width = size.width
        scene.height = size.height
        drawWinterScene(scene, sprite, showLights = lights, pass = if (lockScreen) WinterPass.Front else WinterPass.FlakesInFront)
    }
}

/** Geteilte Szene zwischen [ChristmasLayer] (steuert und malt den Vordergrund) und [ChristmasBackdrop]. */
private object ChristmasBackdropState {
    var scene by mutableStateOf<WinterScene?>(null)
    var sprite: ImageBitmap? = null
    var lights by mutableStateOf(false)
    var lockScreen by mutableStateOf(false)
    var alpha by mutableFloatStateOf(0f)
    val frame = mutableLongStateOf(0L)
}

/**
 * Hinterer Teil der Weihnachtsszene auf dem Sperrbildschirm: Lichterkette, Adventskerzen, Schlitten, Weihnachtsmann,
 * Schneemann, Pinguin, Rotkehlchen, Rentier, Polarlicht, Sternschnuppen und ferne Flocken. Gehört ins Foto zwischen Bild und freigestellte Personen, damit sie davor stehen.
 * Zeichnet nur, solange [ChristmasLayer] auf dem Sperrbildschirm läuft; Größe wie die Ebene (bildschirmfüllend).
 */
@Composable
fun ChristmasBackdrop(modifier: Modifier = Modifier) = Backdrop(lockScreen = true, modifier)

/**
 * Ferne Schneeflocken auf den Faces: gehört zwischen Hintergrundbild und Faces, damit sie hinter Kacheln und Uhren
 * fallen; die nahen zeichnet [ChristmasLayer] davor.
 */
@Composable
fun ChristmasFacesBackdrop(modifier: Modifier = Modifier) = Backdrop(lockScreen = false, modifier)

@Composable
private fun Backdrop(lockScreen: Boolean, modifier: Modifier) {
    val state = ChristmasBackdropState
    if (state.lockScreen != lockScreen) return
    val scene = state.scene ?: return
    val sprite = state.sprite ?: return
    Canvas(
        modifier.graphicsLayer {
            alpha = state.alpha
            compositingStrategy = CompositingStrategy.ModulateAlpha
        },
    ) {
        state.frame.longValue
        if (scene.width <= 0f) return@Canvas
        drawWinterScene(scene, sprite, showLights = state.lights, pass = if (lockScreen) WinterPass.Back else WinterPass.FlakesBehind)
    }
}

/** Weiche, runde Flocke als Bild: innen weiß, nach außen auslaufend. */
private fun softFlake(): ImageBitmap {
    val size = 64
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            size / 2f, size / 2f, size / 2f,
            intArrayOf(0xFFFFFFFF.toInt(), 0xEEFFFFFF.toInt(), 0x55FFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 0.3f, 0.6f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    AndroidCanvas(bitmap).drawCircle(size / 2f, size / 2f, size / 2f, paint)
    return bitmap.asImageBitmap()
}
