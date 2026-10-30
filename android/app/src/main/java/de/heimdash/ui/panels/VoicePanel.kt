package de.heimdash.ui.panels

import android.Manifest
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
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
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
import kotlin.math.cos
import kotlin.math.sin

/** Ab diesem Zug reißt der Tropfen vom Rand ab, wird zur Bubble und das Mikrofon geht an. */
private const val DetachAt = 0.85f

/** So lange bleibt ein Ergebnis stehen, bevor sich das Overlay von selbst schließt. */
private const val CloseAfterDone = 2_000L

private val BubbleSize = 88.dp
private val BubbleGap = 18.dp
private val CapsuleGap = 18.dp

/** Farbe von Tropfen und Kugel: fast schwarz, damit die Farben darin leuchten. */
private val Ink = Color(0xFF0E0E12)

/** Glas der Textkapsel: dunkel getönt und halbdurchsichtig, mit hellem Saum. */
private val Glass = Color(0xFF1C1C24).copy(alpha = 0.66f)
private val GlassRim = Color.White.copy(alpha = 0.14f)
private val CapsuleShape = RoundedCornerShape(32.dp)

/** Grad pro Sekunde, mit denen die Farbschichten bei Tempo 1 kreisen. */
private const val TurnSpeed = 55f
private const val BreathPeriod = 2.2f

/** Silbentakt, mit dem die Kugel beim Antworten pulsiert (Hz). */
private const val TalkRate = 2.7f

/** Versatz, mit dem die Wörter einer Antwort nacheinander erscheinen. */
private const val WordStagger = 55L

/**
 * Farbschichten der Kugel: Blau, Violett, Pink, Orange, Cyan. Jede ist ein weicher radialer Fleck mit Radius 1 um
 * den Ursprung; beim Zeichnen wird er verschoben und skaliert. So entstehen pro Frame keine neuen Verläufe.
 */
private fun blobs(vararg colors: Long) = colors.map {
    val c = Color(it)
    Brush.radialGradient(0f to c, 0.45f to c.copy(alpha = 0.55f), 1f to c.copy(alpha = 0f), center = Offset.Zero, radius = 1f)
}

private val SiriBlobs = blobs(0xFF2F8BFF, 0xFFA35CFF, 0xFFFF4FA3, 0xFFFF9A4F, 0xFF34D8D0)

/** Warme Töne für „nicht verstanden“ und Fehler. */
private val WarnBlobs = blobs(0xFFFF5A4F, 0xFFFF9A4F, 0xFFFF3D7F, 0xFFFFB347, 0xFFFF6B5A)

/** Kurzes grünliches Aufleuchten bei einer Bestätigung. */
private val OkBlob = blobs(0xFF5BE3A0).single()
private val Halo = blobs(0xFF7A6BFF).single()
private val Shine = Brush.radialGradient(
    listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0f)),
    center = Offset.Zero,
    radius = 1f,
)

/**
 * Sprach-Overlay nach dem Vorbild von Siri auf Apples Home-Bildschirm: Beim Herunterziehen löst sich vom oberen
 * Rand ein dunkler Tropfen, der dem Finger folgt. Ab [DetachAt] reißt er ab, schnappt zu einer runden Siri-Bubble
 * oben in der Mitte und das Mikrofon geht an; darunter steht in einer Glaskapsel, was gehört wurde und die Antwort.
 * Beim Schließen läuft es rückwärts: Die Bubble wird wieder vom Rand eingesogen. [progress] folgt dem Finger
 * (0 = zu, 1 = offen). Was angezeigt wird, kommt aus [assistant].
 */
@Composable
fun VoiceOverlay(progress: () -> Float, assistant: AssistantCoordinator, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val reducedMotion = LocalReducedMotion.current
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val detached by remember { derivedStateOf { progress() >= DetachAt } }
    val motion = remember { OrbMotion() }
    // Kapsel erscheint erst, wenn die Bubble abgerissen ist, und verschwindet beim Zurückziehen sofort.
    val content = remember { Animatable(0f) }
    fun micAllowed() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    var askedForMic by remember { mutableStateOf(false) }
    val requestMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) assistant.start(micAllowed = true)
    }
    // Erst abbrechen, wenn die Blase schon einmal abgerissen war: Beim Öffnen durch das Wakeword läuft das Zuhören
    // bereits, bevor die Blase da ist.
    var wasDetached by remember { mutableStateOf(false) }
    LaunchedEffect(detached) {
        if (detached) {
            wasDetached = true
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            assistant.start(micAllowed())
        } else if (wasDetached) {
            assistant.cancel()
        }
        launch {
            // Leicht überschwingende Feder, damit die Bubble nach dem Abreißen nachfedert.
            motion.detach.animateTo(
                if (detached) 1f else 0f,
                if (reducedMotion) snap() else if (detached) spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow) else tween(260),
            )
        }
        content.animateTo(
            if (detached) 1f else 0f,
            if (reducedMotion) snap() else tween(if (detached) 320 else 120, delayMillis = if (detached) 140 else 0),
        )
    }
    // Schließt das Overlay, endet auch die Aufnahme; nichts läuft im Hintergrund weiter.
    DisposableEffect(assistant) { onDispose { assistant.cancel() } }
    // Die Lautstärke ändert sich viele Male pro Sekunde. Sie geht nur an die Kugel, der Rest sieht den
    // Zustand ohne sie und komponiert dadurch nicht bei jedem Pegel neu.
    val state by remember(assistant) {
        derivedStateOf { assistant.state.let { if (it is AssistantState.Listening) it.copy(level = 0f) else it } }
    }
    // Solange nach einem Ergebnis noch gesprochen wird, ist der Assistent aktiv.
    val speaking by remember(assistant) {
        derivedStateOf { assistant.active && assistant.state.let { it is AssistantState.Done || it is AssistantState.Choose || it is AssistantState.NotUnderstood || it is AssistantState.Failed } }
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
    LaunchedEffect(state) {
        if (state is AssistantState.Done) {
            delay(CloseAfterDone)
            onClose()
        }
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
            is AssistantState.Listening, is AssistantState.Working, is AssistantState.Choose -> Unit
            else -> assistant.start(micAllowed())
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val insetTop = with(density) { WindowInsets.safeDrawing.getTop(this).toDp() }
        val bubbleTop = insetTop + BubbleGap
        // Beim Wegwischen nach oben folgt die Bubble ein Stück dem Finger, bevor sie eingesogen wird.
        fun lift() = ((1f - progress()) / (1f - DetachAt)).coerceIn(0f, 1f)

        Spacer(Modifier.fillMaxSize().liquidOrb(motion, progress, bubbleTop))
        if (detached) Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset { IntOffset(0, bubbleTop.roundToPx()) }
                .size(BubbleSize)
                .clickable(interactionSource = null, indication = null, onClick = ::onTap),
        )
        VoiceCapsule(
            state = state,
            animate = !reducedMotion,
            onTap = ::onTap,
            onChoose = assistant::choose,
            onCancel = onClose,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset { IntOffset(0, (bubbleTop + BubbleSize + CapsuleGap).roundToPx()) }
                .padding(horizontal = 32.dp)
                .widthIn(max = 680.dp)
                .graphicsLayer {
                    // Wächst aus der Bubble heraus nach unten.
                    val v = content.value
                    alpha = v
                    scaleX = 0.88f + 0.12f * v
                    scaleY = 0.88f + 0.12f * v
                    transformOrigin = TransformOrigin(0.5f, 0f)
                    translationY = -(1f - v) * 20.dp.toPx() - lift() * BubbleSize.toPx() * 0.5f
                },
        )
    }
}

/**
 * Wie die Kugel in einem Zustand wirkt. [energy]: Leuchtkraft der Farben, [breath]: Stärke des ruhigen Atmens,
 * [speed]: Tempo, mit dem die Schichten kreisen, [warn]: Anteil der warmen Töne.
 */
private data class Mood(val energy: Float, val breath: Float, val speed: Float, val warn: Float = 0f)

private fun AssistantState.mood(): Mood = when (this) {
    // Zuhören: lebhaft, der Pegel kommt obendrauf.
    is AssistantState.Listening -> Mood(energy = 1f, breath = 0f, speed = 1f)
    // Denken: gedämpft, langsames Kreisen und Atmen.
    is AssistantState.Working -> Mood(energy = 0.7f, breath = 1f, speed = 0.45f)
    is AssistantState.Done -> Mood(energy = 0.85f, breath = 0.25f, speed = 0.6f)
    is AssistantState.Choose -> Mood(energy = 0.85f, breath = 0.5f, speed = 0.4f)
    is AssistantState.NotUnderstood, is AssistantState.Failed -> Mood(energy = 0.85f, breath = 0.3f, speed = 0.4f, warn = 1f)
    else -> Mood(energy = 0.55f, breath = 0.4f, speed = 0.5f)
}

/** Animationswerte der Kugel. Gelesen werden sie nur beim Zeichnen, damit pro Frame nichts neu komponiert. */
private class OrbMotion {
    /** 0 = Tropfen hängt am Rand, 1 = abgerissene Bubble; federt über 1 hinaus. */
    val detach = Animatable(0f)
    val level = Animatable(0f)
    val talk = Animatable(0f)
    val confirm = Animatable(0f)
    val energy = Animatable(0.55f)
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

    /** Lässt die Schichten kreisen; beim Sprechen schneller. */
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
 * Tropfen und Siri-Kugel in einem Zeichenschritt: ein Hals aus Bezier-Kurven, der vom oberen Rand bis in die Kugel
 * reicht, und die Kugel selbst mit kreisenden Farbschichten, die per [BlendMode.Plus] ineinander leuchten. Kein
 * Weichzeichner; Pfad und Kreis-Clip werden pro Frame nur zurückgesetzt, nicht neu angelegt.
 */
private fun Modifier.liquidOrb(motion: OrbMotion, progress: () -> Float, bubbleTop: Dp) = drawWithCache {
    val neck = Path()
    val sphere = Path()
    val radius = BubbleSize.toPx() / 2f
    val restCy = bubbleTop.toPx() + radius
    val cx = size.width / 2f
    // Abdunklung vom oberen Rand: oben kräftig, nach unten auslaufend.
    val scrim = Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.6f), 0.5f to Color.Black.copy(alpha = 0.32f), 1f to Color.Black.copy(alpha = 0.2f))
    onDrawBehind {
        val p = progress()
        if (p <= 0.001f) return@onDrawBehind
        drawRect(scrim, alpha = p)

        val pull = (p / DetachAt).coerceIn(0f, 1f)
        val e = 1f - (1f - pull) * (1f - pull)
        val d = motion.detach.value
        val dc = d.coerceIn(0f, 1f)
        // Der Hals reißt früh im Schnappen und zieht sich dann nach oben in den Rand zurück.
        val torn = (d * 1.6f).coerceIn(0f, 1f)
        val lift = ((1f - p) / (1f - DetachAt)).coerceIn(0f, 1f)

        // Hängend wird der Tropfen mit dem Zug größer und schwerer, abgerissen schnappt er an seinen Platz.
        val hangCy = lerp(-radius * 0.4f, restCy + radius * 0.35f, e)
        val hangR = radius * lerp(0.4f, 0.82f, e)
        val cy = lerp(hangCy, restCy - lift * radius * 0.5f, d)
        val r0 = lerp(hangR, radius, d.coerceAtMost(1.1f))

        val level = motion.level.value
        val talk = motion.talkPulse()
        val energy = motion.energy.value
        val breathe = sin(motion.clock * 2f * PI.toFloat() / BreathPeriod) * motion.breath.value
        val confirm = motion.confirm.value
        val voice = maxOf(level, talk * 0.75f)
        val r = r0 * (1f + (0.14f * voice + 0.05f * breathe + 0.06f * confirm) * dc)
        val show = lerp(0.45f * e, 1f, dc)

        // Leuchten um die Kugel, stärker beim Sprechen.
        drawBlob(Halo, cx, cy, r * 1.7f, (0.22f + 0.4f * voice + 0.15f * confirm) * show * energy)

        if (torn < 1f) {
            val base = r0 * lerp(2.4f, 3.2f, e) * (1f - torn)
            val waist = r0 * lerp(1.5f, 0.5f, e) * (1f - torn)
            val bottom = lerp(cy, 0f, torn)
            val tip = waist * 0.6f
            neck.reset()
            neck.moveTo(cx - base / 2f, -1f)
            neck.cubicTo(cx - waist / 2f - (base - waist) * 0.08f, bottom * 0.3f, cx - waist / 2f, bottom * 0.55f, cx - waist / 2f, bottom)
            neck.cubicTo(cx - waist / 2f, bottom + tip, cx + waist / 2f, bottom + tip, cx + waist / 2f, bottom)
            neck.cubicTo(cx + waist / 2f, bottom * 0.55f, cx + waist / 2f + (base - waist) * 0.08f, bottom * 0.3f, cx + base / 2f, -1f)
            neck.close()
            drawPath(neck, Ink)
        }
        drawCircle(Ink, r, Offset(cx, cy))

        sphere.reset()
        sphere.addOval(Rect(Offset(cx, cy), r))
        clipPath(sphere) {
            val warn = motion.warn.value
            val spin = motion.spin * (PI.toFloat() / 180f)
            val t = motion.clock
            SiriBlobs.indices.forEach { i ->
                // Jede Schicht kreist mit eigenem Tempo und eigener Richtung und atmet leicht in der Größe.
                val dir = if (i % 2 == 0) 1f else -1f
                val a = spin * dir * (1f + 0.23f * i) + i * 2f * PI.toFloat() / SiriBlobs.size
                val orbit = r * (0.24f + 0.07f * sin(t * 0.9f + i) + 0.18f * voice)
                val bx = cx + cos(a) * orbit
                val by = cy + sin(a) * orbit * 0.85f
                val br = r * (0.66f + 0.08f * sin(t * 1.3f + i * 1.7f) + 0.1f * voice)
                val alpha = 0.9f * energy * show
                if (warn < 1f) drawBlob(SiriBlobs[i], bx, by, br, alpha * (1f - warn))
                if (warn > 0f) drawBlob(WarnBlobs[i], bx, by, br, alpha * warn)
            }
            if (confirm > 0f) drawBlob(OkBlob, cx, cy, r * 1.1f, 0.8f * confirm)
            // Glanzlicht oben links, wie auf einer Glaskugel.
            drawBlob(Shine, cx - r * 0.32f, cy - r * 0.38f, r * 0.55f, 0.5f * show)
        }
        drawCircle(Color.White.copy(alpha = 0.16f * show), r, Offset(cx, cy), style = Stroke(1.dp.toPx()))
    }
}

/** Zeichnet einen der Einheitsflecke an ([x], [y]) mit Radius [r]. */
private fun DrawScope.drawBlob(brush: Brush, x: Float, y: Float, r: Float, alpha: Float) {
    if (alpha <= 0.003f || r <= 0f) return
    withTransform({
        translate(x, y)
        scale(r, r, pivot = Offset.Zero)
    }) {
        drawCircle(brush, radius = 1f, center = Offset.Zero, alpha = alpha.coerceAtMost(1f), blendMode = BlendMode.Plus)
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

/**
 * Glaskapsel unter der Bubble: live das Gehörte, danach die Antwort, darunter die Unterzeile. Sie wächst und
 * schrumpft weich mit dem Text; bei Rückfragen folgt die Auswahl.
 */
@Composable
private fun VoiceCapsule(
    state: AssistantState,
    animate: Boolean,
    onTap: () -> Unit,
    onChoose: (Interpretation.Option) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier,
) {
    val (title, subtitle) = state.lines()
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            Modifier
                .then(if (animate) Modifier.animateContentSize(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) else Modifier)
                .clip(CapsuleShape)
                .background(Glass)
                .border(1.dp, GlassRim, CapsuleShape)
                .clickable(interactionSource = null, indication = null, onClick = onTap)
                .padding(horizontal = 28.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            key(state.textKey(title)) {
                WordReveal(
                    title,
                    animate = animate,
                    style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Color.White, textAlign = TextAlign.Center),
                )
            }
            Crossfade(subtitle, animationSpec = if (animate) tween(300) else snap(), label = "subtitle") {
                Text(
                    it,
                    style = TextStyle(fontSize = 15.sp, color = HdColors.TextSecondary, textAlign = TextAlign.Center),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
        maxLines = 6,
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
            .background(Glass)
            .border(1.dp, GlassRim, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    )
}

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
