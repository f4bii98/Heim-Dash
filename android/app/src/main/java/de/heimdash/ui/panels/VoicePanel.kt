package de.heimdash.ui.panels

import android.Manifest
import android.app.Activity
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import de.heimdash.R
import de.heimdash.assistant.AssistantCoordinator
import de.heimdash.assistant.AssistantState
import de.heimdash.assistant.intent.Interpretation
import de.heimdash.data.Profile
import de.heimdash.data.ProfileStore
import de.heimdash.identity.ConversationIdentity
import de.heimdash.ui.components.LocalReducedMotion
import de.heimdash.ui.components.glass
import de.heimdash.ui.launcher.ProfileAvatar
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Ab diesem Zug ist die Blase ganz da und das Mikrofon geht an. */
private const val DetachAt = 0.85f

/** So lange bleibt ein ausgeführter Befehl stehen, bevor sich das Overlay von selbst schließt. */
private const val CloseAfterDone = 2_000L
/** Eine kurze Auskunft („Noch 3 Minuten“) bleibt etwas länger. */
private const val CloseAfterInfo = 5_000L

/**
 * Eine KI-Antwort bleibt nach dem Vorlesen so lange stehen, dass man sie in Ruhe lesen kann: ein Sockel plus Zeit pro
 * Wort, höchstens [AnswerMax]. Jede Berührung der Blase startet die Zählung neu.
 */
private const val AnswerBase = 8_000L
private const val AnswerPerWord = 300L
private const val AnswerMax = 45_000L

private val CapsuleGap = 20.dp
private val SymbolSize = 52.dp

/** Dunkles Glas der Kapsel wie bei „Search or Ask“ auf dem Mac. */
private val CapsuleFill = Color(0xFF0C0C12).copy(alpha = 0.78f)
private val CapsuleShape = RoundedCornerShape(36.dp)
private val Placeholder = Color.White.copy(alpha = 0.42f)
private val OrbBase = Color(0xFF14141C)

/** Grad pro Sekunde, mit denen das Farbspiel bei Tempo 1 kreist. */
private const val TurnSpeed = 70f
private const val BreathPeriod = 2.2f

/** Silbentakt, mit dem das Symbol beim Antworten pulsiert (Hz). */
private const val TalkRate = 2.7f

/** Versatz, mit dem die Wörter einer Antwort nacheinander erscheinen. */
private const val WordStagger = 55L

/**
 * Weiche radiale Flecke mit Radius 1 um den Ursprung; beim Zeichnen werden sie verschoben und skaliert. So
 * entstehen pro Frame keine neuen Verläufe.
 */
private fun blobs(vararg colors: Long) = colors.map {
    val c = Color(it)
    Brush.radialGradient(0f to c, 0.45f to c.copy(alpha = 0.55f), 1f to c.copy(alpha = 0f), center = Offset.Zero, radius = 1f)
}

/** Siri-Farben: Blau, Violett, Pink, Orange, Cyan. */
private val SiriColors = longArrayOf(0xFF2F8BFF, 0xFFA35CFF, 0xFFFF4FA3, 0xFFFF9A4F, 0xFF34D8D0)

/** Warme Töne für „nicht verstanden“ und Fehler. */
private val WarnColors = longArrayOf(0xFFFF5A4F, 0xFFFF9A4F, 0xFFFF3D7F, 0xFFFFB347, 0xFFFF6B5A)

private val SiriBlobs = blobs(*SiriColors)
private val WarnBlobs = blobs(*WarnColors)

/** Ringe für das irisierende Farbspiel am Rand des Symbols, Mittelpunkt im Ursprung. */
private fun ring(colors: LongArray) = Brush.sweepGradient((colors + colors.first()).map { Color(it) }, center = Offset.Zero)
private val SiriRing = ring(SiriColors)
private val WarnRing = ring(WarnColors)

/** Kurzes grünliches Aufleuchten bei einer Bestätigung. */
private val OkBlob = blobs(0xFF5BE3A0).single()
private val Shine = Brush.radialGradient(
    listOf(Color.White.copy(alpha = 0.95f), Color.White.copy(alpha = 0f)),
    center = Offset.Zero,
    radius = 1f,
)

/** Dunkler Saum innen am Rand des Symbols, wie bei einer Glaskugel. */
private val Rim = Brush.radialGradient(
    0f to Color.Transparent, 0.62f to Color.Transparent, 0.88f to Color.Black.copy(alpha = 0.22f), 1f to Color.Black.copy(alpha = 0.5f),
    center = Offset.Zero,
    radius = 1f,
)

/**
 * Sprach-Overlay nach dem Vorbild von Siri auf dem Mac: Beim Herunterziehen gleitet eine dunkle Glaskapsel vom oberen
 * Rand herein, die dem Finger folgt. Ab [DetachAt] rastet sie ein und das Mikrofon geht an. Links in der Kapsel sitzt
 * das Siri-Symbol, das mit der Stimme lebt; sobald klar ist, wer spricht, steht dort dessen Profilbild. Daneben
 * erst das Gehörte, dann die Antwort. [progress] folgt dem Finger (0 = zu, 1 = offen). Was angezeigt wird, kommt aus
 * [assistant].
 */
@Composable
fun VoiceOverlay(progress: () -> Float, assistant: AssistantCoordinator, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val reducedMotion = LocalReducedMotion.current
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val view = LocalView.current
    val detached by remember { derivedStateOf { progress() >= DetachAt } }
    val motion = remember { OrbMotion() }
    // Rastet ein, wenn der Zug reicht, und verschwindet beim Zurückziehen sofort.
    val content = remember { Animatable(0f) }
    fun micAllowed() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    var askedForMic by remember { mutableStateOf(false) }
    val requestMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) assistant.start(micAllowed = true)
    }
    // Erst abbrechen, wenn die Blase schon einmal eingerastet war: Beim Öffnen durch das Wakeword läuft das Zuhören
    // bereits, bevor die Blase da ist.
    var wasDetached by remember { mutableStateOf(false) }
    // Zieht man vom obersten Rand, blendet Android kurz die Systemleisten ein. Das lässt sich ohne Kiosk-Modus
    // nicht verhindern, aber sobald das Overlay erscheint und wenn die Blase einrastet, werden sie wieder versteckt.
    fun hideSystemBars() {
        val window = generateSequence(context) { (it as? ContextWrapper)?.baseContext }.firstNotNullOfOrNull { it as? Activity }?.window ?: return
        WindowCompat.getInsetsController(window, view).hide(WindowInsetsCompat.Type.systemBars())
    }
    LaunchedEffect(Unit) { hideSystemBars() }
    LaunchedEffect(detached) {
        if (detached) {
            wasDetached = true
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            hideSystemBars()
            assistant.start(micAllowed())
        } else if (wasDetached) {
            assistant.cancel()
        }
        // Leicht überschwingende Feder, damit die Kapsel beim Einrasten nachfedert.
        content.animateTo(
            if (detached) 1f else 0f,
            if (reducedMotion) snap() else if (detached) spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow) else tween(140),
        )
    }
    // Schließt das Overlay, endet auch die Aufnahme; nichts läuft im Hintergrund weiter.
    DisposableEffect(assistant) { onDispose { assistant.cancel() } }
    val people = remember { ProfileStore.of(context) }
    // Nur eine erkannte Person ersetzt das Symbol; solange es unsicher ist, bleibt es beim Symbol.
    val speaker = (assistant.identity as? ConversationIdentity.Identified)?.let { people.byId(it.profileId) }
    // Die Lautstärke ändert sich viele Male pro Sekunde. Sie geht nur an das Symbol, der Rest sieht den
    // Zustand ohne sie und komponiert dadurch nicht bei jedem Pegel neu.
    val state by remember(assistant) {
        derivedStateOf { assistant.state.let { if (it is AssistantState.Listening) it.copy(level = 0f) else it } }
    }
    // Solange nach einem Ergebnis noch gesprochen wird, ist der Assistent aktiv.
    val speaking by remember(assistant) {
        derivedStateOf { assistant.active && assistant.state.let { it is AssistantState.Done || it is AssistantState.Answer || it is AssistantState.Choose || it is AssistantState.NotUnderstood || it is AssistantState.Failed } }
    }
    LaunchedEffect(assistant) {
        snapshotFlow { (assistant.state as? AssistantState.Listening)?.level ?: 0f }.collectLatest {
            motion.level.animateTo(it, spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium))
        }
    }
    LaunchedEffect(speaking) { motion.talk.animateTo(if (speaking) 1f else 0f, if (reducedMotion) snap() else tween(350)) }
    LaunchedEffect(state::class) {
        if (state is AssistantState.Done && !reducedMotion) launch {
            motion.confirm.snapTo(1f)
            motion.confirm.animateTo(0f, tween(900))
        }
        motion.settle(state.mood(), if (reducedMotion) snap() else tween(600))
    }
    LaunchedEffect(reducedMotion) { if (!reducedMotion) motion.run() }
    // Wer die Blase berührt (lesen, scrollen), will sie noch sehen: Das Schließen zählt dann von vorn.
    var touched by remember { mutableLongStateOf(0L) }
    LaunchedEffect(state, touched) {
        val done = state as? AssistantState.Done ?: return@LaunchedEffect
        delay(if (done.answer) CloseAfterInfo else CloseAfterDone)
        onClose()
    }
    // Erst schließen, wenn die Antwort vollständig ist und fertig vorgelesen wurde, und dann erst nach der Lesezeit.
    val answered by remember(assistant) {
        derivedStateOf { (assistant.state as? AssistantState.Answer)?.takeIf { it.finished && !assistant.active }?.text }
    }
    LaunchedEffect(answered, touched) {
        val text = answered ?: return@LaunchedEffect
        delay(readingTime(text))
        onClose()
    }
    fun onTap() {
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
            is AssistantState.Listening, is AssistantState.Working, is AssistantState.Choose, is AssistantState.Permission -> Unit
            else -> assistant.start(micAllowed())
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val top = with(density) { WindowInsets.safeDrawing.getTop(this).toDp() } + CapsuleGap
        // Leichte Abdunklung vom oberen Rand, damit die Kapsel vor jedem Hintergrund steht, auch vor einer App.
        val scrim = remember {
            Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.42f), 0.35f to Color.Black.copy(alpha = 0.16f), 1f to Color.Black.copy(alpha = 0.06f))
        }
        Spacer(Modifier.fillMaxSize().drawBehind { drawRect(scrim, alpha = progress().coerceIn(0f, 1f)) })
        VoiceCapsule(
            state = state,
            speaker = speaker,
            motion = motion,
            animate = !reducedMotion,
            maxTextHeight = maxHeight * 0.55f,
            onTap = ::onTap,
            onTouch = { touched = SystemClock.uptimeMillis() },
            onChoose = assistant::choose,
            onApprove = assistant::approveTool,
            onCancel = onClose,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset { IntOffset(0, top.roundToPx()) }
                .padding(horizontal = 32.dp)
                .widthIn(max = 760.dp)
                .graphicsLayer {
                    // Gleitet beim Ziehen vom Rand herein, rastet dann federnd ein; beim Wegwischen folgt sie dem Finger.
                    val p = progress().coerceIn(0f, 1f)
                    val pull = (p / DetachAt).coerceIn(0f, 1f)
                    val lift = ((1f - p) / (1f - DetachAt)).coerceIn(0f, 1f)
                    val v = content.value
                    val shown = if (detached || v > 0.01f) v else pull
                    alpha = (if (detached || v > 0.01f) v else pull * 0.6f).coerceIn(0f, 1f)
                    scaleX = 0.9f + 0.1f * shown
                    scaleY = 0.9f + 0.1f * shown
                    transformOrigin = TransformOrigin(0.5f, 0f)
                    translationY = -(1f - shown) * (top + 48.dp).toPx() - lift * 40.dp.toPx() * v.coerceIn(0f, 1f)
                },
        )
    }
}

/** Lesezeit für eine Antwort nach dem Vorlesen. */
private fun readingTime(text: String): Long {
    val words = text.split(' ').count { it.isNotBlank() }
    return (AnswerBase + words * AnswerPerWord).coerceAtMost(AnswerMax)
}

/**
 * Wie das Symbol in einem Zustand wirkt. [energy]: Stärke des Farbspiels, [breath]: Stärke des ruhigen Atmens,
 * [speed]: Tempo, mit dem die Farben kreisen, [warn]: Anteil der warmen Töne.
 */
private data class Mood(val energy: Float, val breath: Float, val speed: Float, val warn: Float = 0f)

private fun AssistantState.mood(): Mood = when (this) {
    // Zuhören: lebhaft, der Pegel kommt obendrauf.
    is AssistantState.Listening -> Mood(energy = 1f, breath = 0f, speed = 1f)
    // Denken: gedämpft, langsames Kreisen und Atmen.
    is AssistantState.Working -> Mood(energy = 0.7f, breath = 1f, speed = 0.45f)
    is AssistantState.Done, is AssistantState.Answer -> Mood(energy = 0.6f, breath = 0.25f, speed = 0.6f)
    is AssistantState.Choose, is AssistantState.Permission -> Mood(energy = 0.6f, breath = 0.5f, speed = 0.4f)
    is AssistantState.NotUnderstood, is AssistantState.Failed -> Mood(energy = 0.8f, breath = 0.3f, speed = 0.4f, warn = 1f)
    else -> Mood(energy = 0.35f, breath = 0.4f, speed = 0.5f)
}

/** Animationswerte des Symbols. Gelesen werden sie nur beim Zeichnen, damit pro Frame nichts neu komponiert. */
private class OrbMotion {
    val level = Animatable(0f)
    val talk = Animatable(0f)
    val confirm = Animatable(0f)
    val energy = Animatable(0.35f)
    val breath = Animatable(0.4f)
    val speed = Animatable(0.5f)
    val warn = Animatable(0f)
    var spin by mutableFloatStateOf(0f)
    var clock by mutableFloatStateOf(0f)

    suspend fun settle(mood: Mood, spec: AnimationSpec<Float>) = coroutineScope {
        listOf(energy to mood.energy, breath to mood.breath, speed to mood.speed, warn to mood.warn)
            .forEach { (value, target) -> launch { value.animateTo(target, spec) } }
    }

    /** Pseudo-Sprachpegel beim Antworten: Silbentakt mit langsamer Hüllkurve, damit es nicht maschinell wirkt. */
    fun talkPulse(): Float {
        val t = talk.value
        if (t <= 0f) return 0f
        val syllable = 0.5f + 0.5f * sin(clock * 2f * PI.toFloat() * TalkRate)
        val phrase = 0.55f + 0.45f * sin(clock * 2f * PI.toFloat() * 0.8f + 1f)
        return t * syllable * phrase
    }

    /** Lässt die Farben kreisen; beim Sprechen schneller. */
    suspend fun run() {
        var last = 0L
        while (true) withFrameNanos { now ->
            val dt = if (last == 0L) 0f else (now - last) / 1e9f
            last = now
            clock += dt
            spin = (spin + dt * TurnSpeed * (speed.value + 1.2f * level.value + 0.8f * talkPulse())) % 360f
        }
    }
}

/**
 * Siri-Symbol links in der Kapsel: eine kleine dunkle Glaskugel mit kreisendem Farbspiel im Inneren und einem
 * irisierenden Rand, die mit der Stimme leicht wächst. Sie bleibt an ihrem Platz; Pfade werden pro Frame nur
 * zurückgesetzt, nicht neu angelegt.
 */
@Composable
private fun SiriSymbol(motion: OrbMotion, modifier: Modifier = Modifier) {
    Spacer(
        modifier.drawWithCache {
            val sphere = Path()
            val hairline = 1.dp.toPx()
            val base = size.minDimension / 2f * 0.84f
            val cx = size.width / 2f
            val cy = size.height / 2f
            onDrawBehind {
                val level = motion.level.value
                val talk = motion.talkPulse()
                val energy = motion.energy.value
                val breathe = sin(motion.clock * 2f * PI.toFloat() / BreathPeriod) * motion.breath.value
                val confirm = motion.confirm.value
                val voice = maxOf(level, talk * 0.75f)
                val r = base * (1f + 0.12f * voice + 0.04f * breathe + 0.06f * confirm)
                sphere.reset()
                sphere.addOval(Rect(Offset(cx, cy), r))
                val warn = motion.warn.value
                clipPath(sphere) {
                    drawRect(OrbBase)
                    // Farbspiel im Inneren, vor allem beim Zuhören.
                    val spin = motion.spin * (PI.toFloat() / 180f)
                    val t = motion.clock
                    val inner = energy * (0.45f + 0.5f * voice)
                    SiriBlobs.indices.forEach { i ->
                        val dir = if (i % 2 == 0) 1f else -1f
                        val a = spin * dir * (1f + 0.23f * i) + i * 2f * PI.toFloat() / SiriBlobs.size
                        val orbit = r * (0.5f + 0.08f * sin(t * 0.9f + i))
                        val br = r * (0.62f + 0.1f * voice)
                        val bx = cx + cos(a) * orbit
                        val by = cy + sin(a) * orbit
                        if (warn < 1f) drawBlob(SiriBlobs[i], bx, by, br, inner * (1f - warn))
                        if (warn > 0f) drawBlob(WarnBlobs[i], bx, by, br, inner * warn)
                    }
                    if (confirm > 0f) drawBlob(OkBlob, cx, cy, r * 1.1f, 0.7f * confirm)
                    drawBlob(Rim, cx, cy, r, 1f, BlendMode.SrcOver)
                    // Glanzlicht oben links und ein schwacher Gegenschein unten rechts.
                    drawBlob(Shine, cx - r * 0.3f, cy - r * 0.42f, r * 0.4f, 0.7f, BlendMode.SrcOver)
                    drawBlob(Shine, cx + r * 0.32f, cy + r * 0.5f, r * 0.32f, 0.18f)
                }
                // Irisierender Rand: kreisender Farbverlauf, beim Sprechen breiter und heller.
                val ringAlpha = energy * (0.35f + 0.6f * voice + 0.12f * breathe.coerceAtLeast(0f))
                if (ringAlpha > 0.01f) withTransform({
                    translate(cx, cy)
                    rotate(motion.spin, pivot = Offset.Zero)
                }) {
                    fun rings(brush: Brush, k: Float) {
                        if (k <= 0.01f) return
                        drawCircle(brush, r + hairline * (1f + 2f * voice), Offset.Zero, alpha = 0.3f * k, style = Stroke(hairline * (2.5f + 4f * voice)), blendMode = BlendMode.Plus)
                        drawCircle(brush, r - hairline * 0.5f, Offset.Zero, alpha = 0.9f * k, style = Stroke(hairline * (1.4f + 1f * voice)), blendMode = BlendMode.Plus)
                    }
                    rings(SiriRing, ringAlpha * (1f - warn))
                    rings(WarnRing, ringAlpha * warn)
                }
            }
        },
    )
}

/** Zeichnet einen der Einheitsflecke an ([x], [y]) mit Radius [r]. */
private fun DrawScope.drawBlob(brush: Brush, x: Float, y: Float, r: Float, alpha: Float, blend: BlendMode = BlendMode.Plus) {
    if (alpha <= 0.003f || r <= 0f) return
    withTransform({
        translate(x, y)
        scale(r, r, pivot = Offset.Zero)
    }) {
        drawCircle(brush, radius = 1f, center = Offset.Zero, alpha = alpha.coerceAtMost(1f), blendMode = blend)
    }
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
        is AssistantState.Permission -> question to quoted(transcript)!!
        is AssistantState.Choose -> question to quoted(transcript)!!
        is AssistantState.NotUnderstood -> "Das kann ich noch nicht" to quoted(transcript)!!
        is AssistantState.Answer -> text to quoted(transcript)!!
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
    // Die Antwort wächst mit dem Strom; schon sichtbare Wörter bleiben stehen.
    is AssistantState.Answer -> "answer"
    else -> title
}

/**
 * Dunkle Glaskapsel wie „Search or Ask“ auf dem Mac: links das Siri-Symbol oder das Profilbild, daneben der Text mit
 * Cursor, rechts das Mikrofon. Beim Zuhören steht „Frag etwas …“ als Platzhalter, dann live das Gehörte, danach die
 * Antwort mit dem Gehörten als Unterzeile. Sie wächst und schrumpft weich mit dem Text; eine lange Antwort lässt sich
 * ab [maxTextHeight] in der Kapsel scrollen. Bei Rückfragen folgt die Auswahl.
 */
@Composable
private fun VoiceCapsule(
    state: AssistantState,
    /** Mit wem HeimDash spricht; das Haus heißt: nur allgemeine Befehle, nichts Persönliches. */
    speaker: Profile?,
    motion: OrbMotion,
    animate: Boolean,
    maxTextHeight: Dp,
    onTap: () -> Unit,
    /** Jede Berührung der Kapsel, auch Scrollen. */
    onTouch: () -> Unit,
    onChoose: (Interpretation.Option) -> Unit,
    onApprove: (Boolean) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier,
) {
    val (title, subtitle) = state.lines()
    val listening = state is AssistantState.Listening
    val waiting = listening && (state as AssistantState.Listening).partial.isEmpty()
    Column(
        modifier.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                onTouch()
            }
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .shadow(24.dp, CapsuleShape, ambientColor = Color.Black, spotColor = Color.Black)
                .then(if (animate) Modifier.animateContentSize(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) else Modifier)
                .glass(CapsuleShape, fill = CapsuleFill)
                .clickable(interactionSource = null, indication = null, onClick = onTap)
                .padding(start = 14.dp, end = 22.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Das Symbol bleibt oben neben der ersten Zeile, wenn die Antwort lang wird.
            Box(Modifier.align(Alignment.Top).size(SymbolSize)) {
                Crossfade(speaker, animationSpec = if (animate) tween(450) else snap(), label = "who") { who ->
                    if (who != null) ProfileAvatar(who, SymbolSize) else SiriSymbol(motion, Modifier.fillMaxSize())
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = SymbolSize, max = maxTextHeight)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            ) {
                if (waiting) {
                    Row(Modifier.height(SymbolSize), verticalAlignment = Alignment.CenterVertically) {
                        Cursor(animate)
                        Text("Frag etwas …", style = TextStyle(fontSize = 26.sp, color = Placeholder), modifier = Modifier.padding(start = 6.dp))
                    }
                } else {
                    key(state.textKey(title)) {
                        WordReveal(
                            title,
                            animate = animate,
                            cursor = listening,
                            style = TextStyle(fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Medium, color = Color.White),
                        )
                    }
                }
                if (!listening) {
                    Crossfade(subtitle, animationSpec = if (animate) tween(300) else snap(), label = "subtitle") {
                        Text(
                            it,
                            style = TextStyle(fontSize = 17.sp, color = HdColors.TextSecondary),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            MicGlyph(if (listening) Color.White else Placeholder, Modifier.align(Alignment.Top).padding(top = (SymbolSize - 26.dp) / 2))
        }
        // Was die KI ausgeführt hat, als ruhige Marken unter der Antwort.
        if (state is AssistantState.Answer && state.actions.isNotEmpty()) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                state.actions.forEach { ActionTag(it) }
            }
        }
        if (state is AssistantState.Answer && state.sources.isNotEmpty()) {
            val context = LocalContext.current
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                state.sources.forEach { source ->
                    Chip(source.title, primary = false) {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(source.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                }
            }
        }
        if (state is AssistantState.Permission) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip("Erlauben", primary = true) { onApprove(true) }
                Chip("Abbrechen", primary = false) { onApprove(false) }
            }
        }
        if (state is AssistantState.Choose) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                state.options.forEach { option -> Chip(option.label, primary = true) { onChoose(option) } }
                Chip("Abbrechen", primary = false, onClick = onCancel)
            }
        }
    }
}

/** Blinkender Textcursor; das Blinken wird nur in der Ebene gelesen. */
@Composable
private fun Cursor(animate: Boolean) {
    val blink = rememberInfiniteTransition(label = "cursor").animateFloat(
        1f, 0f,
        infiniteRepeatable(tween(530, easing = LinearEasing), RepeatMode.Reverse),
        label = "blink",
    )
    Box(
        Modifier
            .width(2.dp)
            .height(30.dp)
            .graphicsLayer { alpha = if (animate) (blink.value * 2f).coerceAtMost(1f) else 1f }
            .background(Color.White, RoundedCornerShape(1.dp)),
    )
}

/** Mikrofon-Symbol, gezeichnet statt als Icon-Bibliothek. */
@Composable
private fun MicGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(26.dp)) {
        val w = size.width
        val line = 1.8.dp.toPx()
        drawRoundRect(color, Offset(w * 0.35f, w * 0.04f), Size(w * 0.3f, w * 0.52f), CornerRadius(w * 0.15f))
        drawArc(color, 0f, 180f, false, Offset(w * 0.2f, w * 0.2f), Size(w * 0.6f, w * 0.52f), style = Stroke(line, cap = StrokeCap.Round))
        drawLine(color, Offset(w / 2f, w * 0.72f), Offset(w / 2f, w * 0.94f), line, cap = StrokeCap.Round)
    }
}

/**
 * Text, dessen Wörter nacheinander weich einblenden. Kommt ein Text auf einmal (eine Antwort), laufen sie
 * gestaffelt ein; wächst er beim Zuhören, blendet nur das jeweils neue Wort ein. [cursor]: Cursor am Ende.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordReveal(text: String, animate: Boolean, cursor: Boolean, style: TextStyle) {
    val words = remember(text) { text.split(' ').filter { it.isNotEmpty() } }
    val start = remember { SystemClock.uptimeMillis() }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.Center,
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
                        translationY = (1f - v) * 6.dp.toPx()
                    },
                )
            }
        }
        if (cursor) Box(Modifier.align(Alignment.CenterVertically)) { Cursor(animate) }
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
            .background(CapsuleFill)
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    )
}

/** Erledigte Aktion mit Haken, nicht antippbar. */
@Composable
private fun ActionTag(label: String) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(CapsuleFill)
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(50))
            .padding(start = 14.dp, end = 18.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = HdColors.Lock, modifier = Modifier.size(18.dp))
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Color.White, maxLines = 1)
    }
}

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
