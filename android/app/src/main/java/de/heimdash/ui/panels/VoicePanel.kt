package de.heimdash.ui.panels

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ComposeShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import de.heimdash.assistant.AssistantCoordinator
import de.heimdash.assistant.AssistantState
import de.heimdash.assistant.intent.Interpretation
import de.heimdash.ui.components.LocalReducedMotion
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/** Ab diesem Zug ist der Leuchtrand geschlossen und das Mikrofon geht an. */
private const val DetachAt = 0.85f

/** So lange bleibt ein Ergebnis stehen, bevor sich das Overlay von selbst schließt. */
private const val CloseAfterDone = 2_000L

/** Sichtbare Tiefe des Leuchtens in Ruhe; beim Sprechen wird es fast doppelt so breit. */
private val GlowDepth = 26.dp
private val GlowRim = 1.5.dp
private val ScreenCorner = 28.dp

/** Schichten des Leuchtens: breit und schwach innen auslaufend, schmal und kräftig am Rand. */
private const val GlowLayers = 6

/** Grad pro Sekunde, mit denen die Farben bei Tempo 1 um den Rand laufen (ein Umlauf in 9 s). */
private const val TurnSpeed = 40f
private const val BreathPeriod = 1.8f

/** Weiche Kante, mit der sich das Leuchten beim Öffnen von oben um den Rahmen ausbreitet (Anteil am Umfang). */
private const val SpreadFeather = 0.08f

/** Versatz, mit dem die Wörter einer Antwort nacheinander erscheinen. */
private const val WordStagger = 55L

/** Blau, Violett, Pink, Orange, Cyan. */
private val SiriColors = listOf(
    Color(0xFF2F8BFF), Color(0xFFA35CFF), Color(0xFFFF4FA3), Color(0xFFFF9A4F), Color(0xFF34D8D0), Color(0xFF2F8BFF),
).map { it.toArgb() }.toIntArray()

/** Warme Töne für „nicht verstanden“ und Fehler. */
private val WarnColors = listOf(
    Color(0xFFFF5A4F), Color(0xFFFF9A4F), Color(0xFFFF3D7F), Color(0xFFFFB347), Color(0xFFFF5A4F),
).map { it.toArgb() }.toIntArray()

private val TextShadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 2f), 16f)

/**
 * Sprach-Overlay nach dem Vorbild von Siri auf dem Home-Bildschirm: kein Kasten, sondern ein weich leuchtender
 * Rand um den ganzen Bildschirm, der sich beim Herunterziehen von oben um den Rahmen ausbreitet. Ab [DetachAt]
 * geht das Mikrofon an. [progress] folgt dem Finger (0 = zu, 1 = offen). Text und Leuchten kommen aus [assistant].
 */
@Composable
fun VoiceOverlay(progress: () -> Float, assistant: AssistantCoordinator, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val reducedMotion = LocalReducedMotion.current
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val detached by remember { derivedStateOf { progress() >= DetachAt } }
    val content by animateFloatAsState(
        if (detached) 1f else 0f,
        if (reducedMotion) snap() else tween(if (detached) 320 else 120, delayMillis = if (detached) 120 else 0),
        label = "content",
    )
    val motion = remember { GlowMotion() }
    fun micAllowed() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    var askedForMic by remember { mutableStateOf(false) }
    val requestMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) assistant.start(micAllowed = true)
    }
    LaunchedEffect(detached) {
        if (detached) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            assistant.start(micAllowed())
            // Beim Schließen des Rahmens flammt das Leuchten einmal auf.
            if (!reducedMotion) {
                motion.ignite.snapTo(1f)
                motion.ignite.animateTo(0f, tween(900))
            }
        } else {
            assistant.cancel()
        }
    }
    // Schließt das Overlay, endet auch die Aufnahme; nichts läuft im Hintergrund weiter.
    DisposableEffect(assistant) { onDispose { assistant.cancel() } }
    // Die Lautstärke ändert sich viele Male pro Sekunde. Sie geht nur ans Leuchten, der Rest sieht den
    // Zustand ohne sie und komponiert dadurch nicht bei jedem Pegel neu.
    val state by remember(assistant) {
        derivedStateOf { assistant.state.let { if (it is AssistantState.Listening) it.copy(level = 0f) else it } }
    }
    LaunchedEffect(assistant) {
        snapshotFlow { (assistant.state as? AssistantState.Listening)?.level ?: 0f }.collectLatest {
            motion.level.animateTo(it, spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium))
        }
    }
    LaunchedEffect(state::class) { motion.settle(state.glow(), if (reducedMotion) snap() else tween(600)) }
    LaunchedEffect(reducedMotion) { if (!reducedMotion) motion.run() }
    LaunchedEffect(state) {
        if (state is AssistantState.Done) {
            delay(CloseAfterDone)
            onClose()
        }
    }
    fun onTextTap() {
        when (val s = state) {
            AssistantState.NeedsPermission ->
                // Nach einer Ablehnung zeigt Android den Dialog nicht mehr; dann zu den App-Einstellungen.
                if (!askedForMic) {
                    askedForMic = true
                    requestMic.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            is AssistantState.Unavailable -> if (s.canDownload) assistant.downloadLanguage()
            is AssistantState.Listening, is AssistantState.Working, is AssistantState.Choose -> Unit
            else -> assistant.start(micAllowed())
        }
    }

    Box(modifier.fillMaxSize()) {
        // Ohne Bewegung breitet sich das Leuchten nicht aus, es blendet nur auf.
        Spacer(
            Modifier
                .fillMaxSize()
                .edgeGlow(motion, spreads = !reducedMotion, reveal = { (progress() / DetachAt).coerceIn(0f, 1f) }),
        )
        VoiceText(
            state = state,
            animate = !reducedMotion,
            onTap = ::onTextTap,
            onChoose = assistant::choose,
            onCancel = onClose,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(start = 48.dp, end = 48.dp, bottom = 56.dp)
                .widthIn(max = 820.dp)
                .graphicsLayer {
                    alpha = content
                    translationY = (1f - content) * 16.dp.toPx()
                },
        )
    }
}

/** Wie der Rand in einem Zustand leuchtet. [breath]: Stärke des ruhigen Atmens, [speed]: Tempo der Farben. */
private data class Glow(val intensity: Float, val width: Float, val breath: Float, val speed: Float, val warn: Float = 0f)

private fun AssistantState.glow(): Glow = when (this) {
    is AssistantState.Listening -> Glow(intensity = 0.85f, width = 1f, breath = 0f, speed = 1f)
    // Denken: schmaler, ruhiges Atmen, die Farben laufen schneller.
    is AssistantState.Working -> Glow(intensity = 0.7f, width = 0.75f, breath = 1f, speed = 2.4f)
    is AssistantState.Done -> Glow(intensity = 0.9f, width = 0.9f, breath = 0.2f, speed = 0.7f)
    // Bestätigung: hell und fast still, damit die Frage im Vordergrund steht.
    is AssistantState.Choose -> Glow(intensity = 0.95f, width = 0.9f, breath = 0.5f, speed = 0.4f)
    is AssistantState.NotUnderstood, is AssistantState.Failed -> Glow(intensity = 0.85f, width = 0.85f, breath = 0.3f, speed = 0.4f, warn = 1f)
    else -> Glow(intensity = 0.7f, width = 0.8f, breath = 0.3f, speed = 0.6f)
}

/** Animationswerte des Leuchtrands. Gelesen werden sie nur beim Zeichnen, damit pro Frame nichts neu komponiert. */
private class GlowMotion {
    val level = Animatable(0f)
    val ignite = Animatable(0f)
    val intensity = Animatable(0.7f)
    val width = Animatable(0.8f)
    val breath = Animatable(0f)
    val speed = Animatable(0.6f)
    val warn = Animatable(0f)
    var angle by mutableFloatStateOf(0f)
    var clock by mutableFloatStateOf(0f)

    suspend fun settle(glow: Glow, spec: AnimationSpec<Float>) = coroutineScope {
        listOf(intensity to glow.intensity, width to glow.width, breath to glow.breath, speed to glow.speed, warn to glow.warn)
            .forEach { (value, target) -> launch { value.animateTo(target, spec) } }
    }

    /** Lässt die Farben um den Rand laufen; beim Sprechen etwas schneller. */
    suspend fun run() {
        var last = 0L
        while (true) withFrameNanos { now ->
            val dt = if (last == 0L) 0f else (now - last) / 1e9f
            last = now
            clock += dt
            angle = (angle + dt * TurnSpeed * (speed.value + 1.5f * level.value)) % 360f
        }
    }
}

/**
 * Leuchtender Bildschirmrand aus mehreren abgerundeten Strichen mit rotierendem Farbverlauf, außen kräftig und
 * nach innen auslaufend. Kein Weichzeichner: Pro Frame sind es ein paar Striche entlang des Rands.
 */
private fun Modifier.edgeGlow(motion: GlowMotion, spreads: Boolean, reveal: () -> Float) = drawWithCache {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val colors = SweepGradient(cx, cy, SiriColors, null)
    val warn = SweepGradient(cx, cy, WarnColors, null)
    val turn = Matrix()
    // Die Maske beginnt oben in der Mitte, wo der Finger den Rand herunterzieht.
    val fromTop = Matrix().apply { setRotate(-90f, cx, cy) }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    val bounds = RectF(0f, 0f, size.width, size.height)
    val corner = ScreenCorner.toPx()
    val depth = GlowDepth.toPx()
    val rim = GlowRim.toPx()
    // Unten etwas dunkler, damit der Text auf jedem Hintergrund lesbar bleibt.
    val shade = Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f))
    onDrawBehind {
        val r = reveal()
        if (r <= 0f) return@onDrawBehind
        drawRect(Color.Black, alpha = 0.16f * r)
        drawRect(shade, alpha = r)

        val level = motion.level.value
        val ignite = motion.ignite.value
        val breathe = sin(motion.clock * 2f * PI.toFloat() / BreathPeriod) * motion.breath.value
        val fade = if (spreads) (r * 2.5f).coerceAtMost(1f) else r
        val strength = (motion.intensity.value + 0.35f * level + 0.18f * breathe + 0.45f * ignite).coerceIn(0f, 1.3f) * fade
        val width = depth * motion.width.value * (1f + 0.9f * level + 0.12f * breathe + 0.4f * ignite)
        turn.setRotate(motion.angle, cx, cy)
        colors.setLocalMatrix(turn)
        warn.setLocalMatrix(turn)
        val mask = if (spreads && r < 0.999f) spreadMask(cx, cy, r, fromTop) else null
        val warnK = motion.warn.value
        drawIntoCanvas { canvas ->
            val c = canvas.nativeCanvas
            fun glow(shader: Shader, k: Float) {
                paint.shader = mask?.let { ComposeShader(shader, it, PorterDuff.Mode.DST_IN) } ?: shader
                for (i in 0 until GlowLayers) {
                    // Der Strich liegt mittig auf der Bildschirmkante, sichtbar ist seine innere Hälfte.
                    paint.strokeWidth = 2f * width * (1f - i.toFloat() / GlowLayers)
                    paint.alpha = (255f * k * (0.1f + 0.05f * i)).toInt().coerceIn(0, 255)
                    c.drawRoundRect(bounds, corner, corner, paint)
                }
                paint.strokeWidth = 2f * rim * (1f + level)
                paint.alpha = (255f * k * 0.9f).toInt().coerceIn(0, 255)
                c.drawRoundRect(bounds, corner, corner, paint)
            }
            if (warnK < 1f) glow(colors, strength * (1f - warnK))
            if (warnK > 0f) glow(warn, strength * warnK)
        }
    }
}

/**
 * Winkelmaske, die von oben in der Mitte nach beiden Seiten aufgeht: bei [r] = 0 nichts, bei 1 der ganze Rand.
 * Entsteht nur während des Öffnens und Schließens neu.
 */
private fun spreadMask(cx: Float, cy: Float, r: Float, fromTop: Matrix): Shader {
    val edge = (r * (0.5f + SpreadFeather)).coerceIn(0f, 0.5f)
    val solid = (r * (0.5f + SpreadFeather) - SpreadFeather).coerceIn(0f, edge)
    val on = android.graphics.Color.WHITE
    val off = android.graphics.Color.TRANSPARENT
    return SweepGradient(
        cx, cy,
        intArrayOf(on, on, off, off, on, on),
        floatArrayOf(0f, solid, edge, 1f - edge, 1f - solid, 1f),
    ).apply { setLocalMatrix(fromTop) }
}

/** Überschrift und Unterzeile je nach Zustand; auch für den Test in den Einstellungen. */
internal fun AssistantState.lines(): Pair<String, String> {
    fun quoted(t: String?) = t?.let { "„$it“" }
    return when (this) {
        AssistantState.Idle -> "Wie kann ich helfen?" to "Ich höre gleich zu …"
        AssistantState.NeedsPermission -> "Mikrofon erlauben" to "Tippen, um Sprachbefehle zu nutzen"
        is AssistantState.Unavailable ->
            if (canDownload) "Deutsch fehlt noch" to "Tippen, um das Sprachpaket zu laden"
            else "Spracherkennung nicht verfügbar" to "Deutsch ist auf diesem Gerät nicht offline verfügbar"
        is AssistantState.Listening ->
            if (partial.isEmpty()) "Ich höre zu …" to "Zum Beispiel „Licht im Wohnzimmer an“" else partial to "Ich höre zu …"
        is AssistantState.Working -> transcript to "Einen Moment …"
        is AssistantState.Done -> text to quoted(transcript)!!
        is AssistantState.Choose -> question to quoted(transcript)!!
        is AssistantState.NotUnderstood -> "Das kann ich noch nicht" to quoted(transcript)!!
        is AssistantState.Failed -> text to (quoted(transcript) ?: "Tippen zum Wiederholen")
    }
}

/**
 * Was gerade als Haupttext steht. Solange der Text dasselbe meint (das Gehörte beim Zuhören und Denken), bleiben
 * schon sichtbare Wörter stehen und nur neue blenden ein.
 */
private fun AssistantState.textKey(title: String): String = when (this) {
    is AssistantState.Listening -> if (partial.isEmpty()) "hint" else "heard"
    is AssistantState.Working -> "heard"
    else -> title
}

/** Freistehender Text unten mittig: Unterzeile, Haupttext Wort für Wort, bei Rückfragen die Auswahl. */
@Composable
private fun VoiceText(
    state: AssistantState,
    animate: Boolean,
    onTap: () -> Unit,
    onChoose: (Interpretation.Option) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier,
) {
    val (title, subtitle) = state.lines()
    Column(
        modifier.clickable(interactionSource = null, indication = null, onClick = onTap),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Crossfade(subtitle, animationSpec = if (animate) tween(300) else snap(), label = "subtitle") {
            Text(
                it,
                style = TextStyle(fontSize = 17.sp, color = HdColors.TextSecondary, textAlign = TextAlign.Center, shadow = TextShadow),
                maxLines = 1,
            )
        }
        key(state.textKey(title)) {
            WordReveal(
                title,
                animate = animate,
                style = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.SemiBold, color = Color.White, shadow = TextShadow),
            )
        }
        if (state is AssistantState.Choose) {
            Row(
                Modifier
                    .padding(top = 8.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                state.options.forEach { option -> Chip(option.label, primary = true) { onChoose(option) } }
                Chip("Abbrechen", primary = false, onClick = onCancel)
            }
        }
    }
}

/**
 * Text, dessen Wörter nacheinander weich einblenden. Kommt ein Text auf einmal (eine Antwort), laufen sie
 * gestaffelt ein; wächst er beim Zuhören, blendet nur das jeweils neue Wort ein.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordReveal(text: String, animate: Boolean, style: TextStyle) {
    val words = remember(text) { text.split(' ').filter { it.isNotEmpty() } }
    val start = remember { SystemClock.uptimeMillis() }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally),
        maxLines = 4,
    ) {
        words.forEachIndexed { i, word ->
            key(i) {
                val shown = remember(word) { Animatable(if (animate) 0f else 1f) }
                LaunchedEffect(shown) {
                    if (shown.value < 1f) {
                        delay((i * WordStagger - (SystemClock.uptimeMillis() - start)).coerceAtLeast(0L))
                        shown.animateTo(1f, tween(280))
                    }
                }
                Text(
                    word,
                    style = style,
                    modifier = Modifier.graphicsLayer {
                        val v = shown.value
                        alpha = v
                        translationY = (1f - v) * 8.dp.toPx()
                    },
                )
            }
        }
    }
}

@Composable
private fun Chip(label: String, primary: Boolean, onClick: () -> Unit) {
    Text(
        label,
        fontSize = 18.sp,
        fontWeight = FontWeight.Medium,
        color = if (primary) Color.White else HdColors.TextSecondary,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = if (primary) 0.2f else 0.1f))
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    )
}
