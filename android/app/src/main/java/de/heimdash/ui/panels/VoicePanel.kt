package de.heimdash.ui.panels

import de.heimdash.tr
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
import de.heimdash.assistant.AutoClose
import de.heimdash.assistant.AssistantState
import de.heimdash.assistant.VoiceActivity
import de.heimdash.assistant.VoiceActivity.Phase
import de.heimdash.assistant.ai.AnswerCard
import de.heimdash.assistant.ai.open
import de.heimdash.assistant.intent.Interpretation
import de.heimdash.data.Profile
import de.heimdash.data.ProfileStore
import de.heimdash.identity.ConversationIdentity
import de.heimdash.ui.components.LocalReducedMotion
import de.heimdash.ui.components.SquircleShape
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
import de.heimdash.ui.theme.Inter

/** So weit bzw. so schnell nach oben gewischt, schließt die Blase. */
private val DismissDistance = 70.dp
private const val DismissVelocity = 900f

/** Unterkante der Sprachblase im Fenster; darunter gehören Berührungen der App, sobald eine Antwort steht. */
object VoiceCapsuleArea {
    var bottom by androidx.compose.runtime.mutableFloatStateOf(0f)
}

/** Ab diesem Zug ist die Blase ganz da und das Mikrofon geht an. */
private const val DetachAt = 0.85f

/**
 * Erst unter diesem Zug gilt die Blase wieder als gelöst. Ohne den Abstand zu [DetachAt] ließ ein leichtes Zittern
 * des Fingers um die Schwelle die Blase verschwinden und neu erscheinen, und jedes Mal startete das Zuhören neu.
 */
private const val ReleaseAt = 0.6f

/** Die Blase hängt wie die Lasche der Live-Aktivitäten direkt am oberen Rand. */
private val CapsuleGap = 0.dp
private val CapsuleRadius = 36.dp
/** Breite der nach außen gewölbten Flanken, mit denen die Blase oben in den Rand übergeht (wie [LiveTabShape]). */
private val CapsuleFlare = 38.dp
private val SymbolSize = 52.dp

/** Fläche wie die Lasche: deckend, oben schwarz wie der Displayrand. Für Karten darunter der dunkle Grundton. */
private val CapsuleFill = Color(0xFF0C0C12).copy(alpha = 0.92f)
private val CapsuleShape = de.heimdash.ui.live.LiveTabShape(CapsuleRadius, CapsuleFlare)
/** Schwarz wie die Lasche, nach unten ein Hauch heller. */
private val CapsuleBrush = Brush.verticalGradient(listOf(Color.Black, Color(0xFF111116)))
private val Placeholder = Color.White.copy(alpha = 0.42f)

/** Grad pro Sekunde, mit denen das Farbspiel bei Tempo 1 kreist. */
private const val TurnSpeed = 70f
private const val BreathPeriod = 2.2f

/** Silbentakt, mit dem das Symbol beim Antworten pulsiert (Hz). */
private const val TalkRate = 2.7f

/** Versatz, mit dem die Wörter einer Antwort nacheinander erscheinen. */
private const val WordStagger = 55L

/** Anzahl der Balken in der Wellenform. */
private const val Bars = 5

/** Warme Töne für „nicht verstanden“ und Fehler. */
private val WarnColors = longArrayOf(0xFFFF5A4F, 0xFFFF9A4F, 0xFFFF3D7F, 0xFFFFB347, 0xFFFF6B5A)

/** Kurzes grünliches Aufleuchten bei einer Bestätigung. */
private val OkColor = Color(0xFF5BE3A0)

/*
 * Phasenfarben. Der Zustand zeigt sich nur über Farbe und Bewegung der Blase, ohne Statuswort:
 * Zuhören kräftiges Cyan-Blau, Denken gedämpftes Violett, Sprechen warmes Grün, Warten auf Antwort die Zuhörfarbe
 * langsam pulsierend, Fertig neutral. Die Kapsel ist immer dunkles Glas, deshalb tragen die Farben vor hellem und
 * dunklem Hintergrund gleich; der Schimmer innen in der Kapsel macht sie auch dort sichtbar, wo der Leuchtrand vor
 * einem hellen Hintergrund verblasst.
 */

/** Zuhören: kräftiges Cyan-Blau, passend zur roten Mikrofon-Marke. */
private val ListenAccent = Color(0xFF34B8FF)
private val ListenColors = longArrayOf(0xFF1E8BFF, 0xFF2FD5FF, 0xFF5AB4FF, 0xFF00C8F0)

/** Denken: gedämpftes Violett; ein heller Bogen kreist langsam um die Kapsel. */
private val ThinkColor = Color(0xFF8A7CF0)
private val ThinkColors = longArrayOf(0x008A7CF0, 0x008A7CF0, 0x668A7CF0, 0xFFC3B8FF, 0x008A7CF0)

/** Sprechen: warmes Grün, klar getrennt vom kühlen Zuhören. */
private val SpeakColor = Color(0xFF52D68A)
private val SpeakColors = longArrayOf(0xFF3FCF7A, 0xFF9BE36A, 0xFF52D68A, 0xFF2EC48F)

/** Fertig: neutrales Weiß, ganz schwach. */
private val NeutralColor = Color(0xFFDDE3EA)

/** Dauer eines Pulsrings beim Zuhören, in Sekunden. */
private const val RipplePeriod = 1.6f

/** Langsames Pulsieren, solange nach einer Rückfrage gleich das Mikrofon aufgeht, in Sekunden. */
private const val AwaitPeriod = 1.5f

/** So lange bleibt „spricht“ stehen, wenn zwischen zwei Sätzen kurz nichts zu hören ist. */
private const val SpeakingHold = 450L

/**
 * Sprach-Overlay nach dem Vorbild von Siri auf dem Mac: Beim Herunterziehen gleitet eine dunkle Glaskapsel vom oberen
 * Rand herein, die dem Finger folgt. Ab [DetachAt] rastet sie ein und das Mikrofon geht an. Links in der Kapsel sitzt
 * eine bunte Wellenform, die mit der Stimme lebt, um die Kapsel ein leuchtender Rand; sobald klar ist, wer spricht, steht
 * links dessen Profilbild. Daneben
 * erst das Gehörte, dann die Antwort. [progress] folgt dem Finger (0 = zu, 1 = offen). Was angezeigt wird, kommt aus
 * [assistant].
 */
@Composable
fun VoiceOverlay(progress: () -> Float, assistant: AssistantCoordinator, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val reducedMotion = LocalReducedMotion.current
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val view = LocalView.current
    // Eingerastet ab DetachAt, gelöst erst wieder unter ReleaseAt.
    var detached by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        snapshotFlow { progress() }.collect { p ->
            if (!detached && p >= DetachAt) detached = true
            else if (detached && p < ReleaseAt) detached = false
        }
    }
    val motion = remember { VoiceMotion() }
    // Größe und Lage der eingerasteten Kapsel. Beim Einrasten startet sie dort, wo der Finger sie hingezogen hat,
    // statt bei null: Früher sprang sie an dieser Stelle einmal ganz weg und kam dann federnd wieder.
    val content = remember { Animatable(0f) }
    // 0 = Kapsel folgt dem Finger, 1 = eingerastet. Blendet zwischen beiden, damit nichts springt.
    val settled = remember { Animatable(0f) }
    fun pull() = (progress().coerceIn(0f, 1f) / DetachAt).coerceIn(0f, 1f)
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
            // Vom gerade sichtbaren Stand aus weiter, dann leicht überschwingend einrasten.
            content.snapTo(lerp(pull(), content.value, settled.value))
            coroutineScope {
                launch { settled.animateTo(1f, if (reducedMotion) snap() else tween(180)) }
                launch {
                    content.animateTo(1f, if (reducedMotion) snap() else spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow))
                }
            }
        } else {
            if (wasDetached) assistant.cancel()
            // Zurück an den Finger, ohne Sprung.
            settled.animateTo(0f, if (reducedMotion) snap() else tween(160))
        }
    }
    // Schließt das Overlay, endet auch die Aufnahme; nichts läuft im Hintergrund weiter.
    DisposableEffect(assistant) { onDispose { assistant.cancel() } }
    val people = remember { ProfileStore.of(context) }
    // Nur eine erkannte Person ersetzt das Symbol; solange es unsicher ist, bleibt es beim Symbol.
    val speaker = (assistant.identity as? ConversationIdentity.Identified)?.let { people.byId(it.profileId) }
    // Die Lautstärke ändert sich viele Male pro Sekunde. Sie geht nur an das Symbol, der Rest sieht den
    // Zustand ohne sie und komponiert dadurch nicht bei jedem Pegel neu.
    // Eine ausblendende Blase zeigt weiter, was zuletzt stand.
    val state by remember(assistant) {
        derivedStateOf {
            assistant.state.let { if (it is AssistantState.Closing) it.shown else it }
                .let { if (it is AssistantState.Listening) it.copy(level = 0f) else it }
        }
    }
    // Hört zu, denkt, spricht, wartet auf Antwort. Zwischen zwei Sätzen einer KI-Antwort ist kurz Stille; damit
    // Farbe und Bewegung dann nicht flackern, hält „spricht“ einen Moment nach.
    val rawActivity by remember(assistant) { derivedStateOf { assistant.activity } }
    var activity by remember { mutableStateOf(rawActivity) }
    LaunchedEffect(rawActivity) {
        if (activity.phase == Phase.Speaking && rawActivity.phase == Phase.Thinking) delay(SpeakingHold)
        activity = rawActivity
    }
    val speaking = activity.phase == Phase.Speaking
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
    }
    LaunchedEffect(state::class, activity) {
        motion.settle(mood(state, activity), if (reducedMotion) snap() else tween(600))
    }
    LaunchedEffect(reducedMotion) { if (!reducedMotion) motion.run() }
    // Wer die Blase berührt (lesen, scrollen), will sie noch sehen: Das Schließen zählt dann von vorn.
    var touched by remember { mutableLongStateOf(0L) }
    // Ein Ergebnis schließt sich nach dem Ende der Sprachausgabe plus Lesezeit (AutoClose); hängt die Ausgabe, nach
    // einer großzügigen Höchstzeit trotzdem. Offen bleibt nur, was ausdrücklich auf den Menschen wartet.
    val closing by remember(assistant) {
        derivedStateOf { assistant.state.let { if (it is AssistantState.Listening) it.copy(level = 0f) else it } to assistant.active }
    }
    LaunchedEffect(closing, touched) {
        val (s, active) = closing
        delay(AutoClose.delay(s, active) ?: return@LaunchedEffect)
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
            Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.42f), 0.45f to Color.Black.copy(alpha = 0.16f), 1f to Color.Transparent)
        }
        // Nur ein schmaler Streifen oben: Die Blase ist deckend und braucht keine Abdunklung über den ganzen Bildschirm.
        Spacer(Modifier.fillMaxWidth().height(260.dp).drawBehind { drawRect(scrim, alpha = progress().coerceIn(0f, 1f)) })
        // Solange der Assistent da ist, schimmert der ganze Bildschirmrand.
        var tabBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
        ScreenGlow(motion, !reducedMotion, visible = { progress() * motion.energy.value }, tab = { tabBounds }, modifier = Modifier.fillMaxSize())
        VoiceCapsule(
            state = state,
            activity = activity,
            speaker = speaker,
            motion = motion,
            animate = !reducedMotion,
            maxTextHeight = maxHeight * 0.55f,
            onTap = ::onTap,
            onTouch = { touched = SystemClock.uptimeMillis() },
            onChoose = assistant::choose,
            onApprove = assistant::approveTool,
            onCancel = onClose,
            // Karte angetippt (z. B. Rezept): Inhalt nach vorn holen, Blase schließen.
            onCard = { card -> card.open(); onClose() },
            onTabBounds = { tabBounds = it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset { IntOffset(0, top.roundToPx()) }
                .padding(horizontal = 32.dp)
                // Antwort mit Bild: Text und Bild nebeneinander, das Querformat nutzen.
                .widthIn(max = if (state.hasAnswerImage()) 1180.dp else 760.dp)
                .graphicsLayer {
                    // Gleitet beim Ziehen vom Rand herein, rastet dann federnd ein; beim Wegwischen folgt sie dem Finger.
                    // Beide Zustände werden überblendet, damit beim Einrasten und Lösen nichts springt oder flackert.
                    val p = progress().coerceIn(0f, 1f)
                    val k = settled.value
                    val lift = ((1f - p) / (1f - DetachAt)).coerceIn(0f, 1f)
                    val shown = lerp(pull(), content.value, k)
                    alpha = (shown.coerceIn(0f, 1f) * (0.6f + 0.4f * k)).coerceIn(0f, 1f)
                    scaleX = 0.9f + 0.1f * shown
                    scaleY = 0.9f + 0.1f * shown
                    transformOrigin = TransformOrigin(0.5f, 0f)
                    translationY = -(1f - shown) * (top + 48.dp).toPx() - lift * 40.dp.toPx() * k
                },
        )
    }
}

/**
 * Wie Wellenform, Leuchtrand und Schimmer in einem Zustand wirken. [energy]: Stärke, [breath]: ruhiges Atmen,
 * [speed]: Tempo, mit dem die Farben kreisen. Die Farbanteile [listen], [think], [speak] und [warn] werden
 * überblendet; was übrig bleibt, ist neutral (fertig).
 */
private data class Mood(
    val energy: Float,
    val breath: Float,
    val speed: Float,
    /** Warme Töne für Fehler und „nicht verstanden“. */
    val warn: Float = 0f,
    /** Zuhörfarbe (Cyan-Blau). */
    val listen: Float = 0f,
    /** Denkfarbe (Violett), Wellenform als nacheinander pulsierende Punkte, kreisender Bogen am Rand. */
    val think: Float = 0f,
    /** Sprechfarbe (Grün), Rand und Schimmer atmen im Sprechtakt. */
    val speak: Float = 0f,
    /** Langsames Pulsieren der Zuhörfarbe: Gleich geht das Mikrofon auf. */
    val await: Float = 0f,
    /** Pulsierender Ring um die Kapsel: 1 = Mikrofon offen, weniger = gleich wieder offen. */
    val ripple: Float = 0f,
)

/** Wirkung je Ablauf-Phase; ein fertiges Ergebnis behält seine Stimmung (Fehler warm, sonst neutral). */
private fun mood(state: AssistantState, activity: VoiceActivity): Mood = when (activity.phase) {
    // Lebhaft und kräftig, Rand und Schimmer pulsieren mit dem Pegel.
    Phase.Listening -> Mood(energy = 1f, breath = 0f, speed = 1f, listen = 1f, ripple = 1f)
    // Gedämpft, ein heller Bogen kreist ruhig, die Punkte leuchten nacheinander auf.
    Phase.Thinking -> Mood(energy = 0.6f, breath = 0.6f, speed = 1.1f, think = 1f)
    // Warm, kaum Kreisen; das Atmen kommt aus dem Sprechtakt. Eine gesprochene Fehlermeldung bleibt warm.
    Phase.Speaking -> state.mood().warn.let { warn -> Mood(energy = 0.85f, breath = 0f, speed = 0.2f, warn = warn, speak = 1f - warn) }
    // Rückfrage gestellt: schon in der Zuhörfarbe, aber still und langsam pulsierend, der Ring kündigt das Mikrofon an.
    Phase.AwaitingReply -> Mood(energy = 0.85f, breath = 0f, speed = 0.12f, listen = 1f, await = 1f, ripple = 0.5f)
    Phase.Idle, Phase.Finished -> state.mood()
}

/** Stimmung, wenn nichts mehr läuft: neutral und ruhig, Fehler warm. */
private fun AssistantState.mood(): Mood = when (this) {
    is AssistantState.NotUnderstood, is AssistantState.Failed -> Mood(energy = 0.7f, breath = 0.3f, speed = 0.3f, warn = 1f)
    is AssistantState.Closing -> shown.mood()
    else -> Mood(energy = 0.35f, breath = 0.3f, speed = 0.15f)
}

/** Animationswerte von Wellenform und Rand. Gelesen werden sie nur beim Zeichnen, damit pro Frame nichts neu komponiert. */
private class VoiceMotion(initial: Mood = Mood(energy = 0.35f, breath = 0.3f, speed = 0.15f), talking: Float = 0f) {
    val level = Animatable(0f)
    val talk = Animatable(talking)
    val confirm = Animatable(0f)
    val energy = Animatable(initial.energy)
    val breath = Animatable(initial.breath)
    val speed = Animatable(initial.speed)
    val warn = Animatable(initial.warn)
    val listen = Animatable(initial.listen)
    val think = Animatable(initial.think)
    val speak = Animatable(initial.speak)
    val await = Animatable(initial.await)
    val ripple = Animatable(initial.ripple)
    var spin by mutableFloatStateOf(0f)
    var clock by mutableFloatStateOf(0f)

    suspend fun settle(mood: Mood, spec: AnimationSpec<Float>) = coroutineScope {
        listOf(
            energy to mood.energy, breath to mood.breath, speed to mood.speed, warn to mood.warn, listen to mood.listen,
            think to mood.think, speak to mood.speak, await to mood.await, ripple to mood.ripple,
        ).forEach { (value, target) -> launch { value.animateTo(target, spec) } }
    }

    /** Neutraler Rest, wenn keine Phasenfarbe trägt (fertig). */
    fun neutral() = (1f - listen.value - think.value - speak.value - warn.value).coerceIn(0f, 1f)

    /**
     * Helligkeit der Zuhörfarbe 0..1. Beim Warten auf eine Antwort pulsiert sie langsam zwischen schwach und voll;
     * ohne Bewegung steht sie halb, damit sie sich trotzdem vom vollen Zuhören abhebt.
     */
    fun listenGlow(animate: Boolean): Float {
        val wait = await.value
        if (wait <= 0f) return listen.value
        val pulse = if (animate) 0.5f - 0.5f * kotlin.math.cos(clock * 2f * PI.toFloat() / AwaitPeriod) else 0.4f
        return listen.value * (1f - wait * 0.75f * (1f - pulse))
    }

    /** Phase 0..1 des Pulsrings, der von der Kante nach außen läuft. */
    fun ripplePhase() = (clock / RipplePeriod) % 1f

    /** Pseudo-Sprachpegel beim Antworten: Silbentakt mit langsamer Hüllkurve, damit es nicht maschinell wirkt. */
    fun talkPulse(): Float {
        val t = talk.value
        if (t <= 0f) return 0f
        val syllable = 0.5f + 0.5f * sin(clock * 2f * PI.toFloat() * TalkRate)
        val phrase = 0.55f + 0.45f * sin(clock * 2f * PI.toFloat() * 0.8f + 1f)
        return t * syllable * phrase
    }

    /** Stimme oder Vorlesen, 0..1. */
    fun voice() = maxOf(level.value, talkPulse() * 0.8f)

    fun breathe() = sin(clock * 2f * PI.toFloat() / BreathPeriod) * breath.value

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
 * Farbe [i] der Wellenform in der Phasenfarbe: Zuhören Cyan-Blau, Denken Violett, Sprechen Grün, Fehler warm,
 * fertig neutral; bei einer Bestätigung kurz grün.
 */
private fun waveColor(i: Int, motion: VoiceMotion): Color {
    val listen = motion.listen.value
    val think = motion.think.value
    val speak = motion.speak.value
    val warn = motion.warn.value
    val neutral = motion.neutral()
    val total = (listen + think + speak + warn + neutral).coerceAtLeast(1e-3f)
    val parts = arrayOf(
        Color(ListenColors[i % ListenColors.size]) to listen,
        ThinkColor to think,
        Color(SpeakColors[i % SpeakColors.size]) to speak,
        Color(WarnColors[i % WarnColors.size]) to warn,
        NeutralColor to neutral,
    )
    var r = 0f
    var g = 0f
    var b = 0f
    for ((c, k) in parts) {
        r += c.red * k / total
        g += c.green * k / total
        b += c.blue * k / total
    }
    return lerp(Color(r.coerceIn(0f, 1f), g.coerceIn(0f, 1f), b.coerceIn(0f, 1f)), OkColor, motion.confirm.value * 0.8f)
}

/**
 * Symbol links in der Kapsel: fünf schlanke, bunte Balken, die mit der Stimme ausschlagen – in der Mitte am
 * stärksten. Beim Nachdenken werden sie zu Punkten, die nacheinander aufleuchten; still atmen sie leicht.
 * Ersetzt die frühere Siri-Kugel. Pro Frame wird nur gezeichnet, nichts angelegt.
 */
@Composable
private fun VoiceWave(motion: VoiceMotion, modifier: Modifier = Modifier) {
    Spacer(
        modifier.drawWithCache {
            val bars = Bars
            val bw = size.width * 0.1f
            val gap = size.width * 0.075f
            val left = (size.width - (bw * bars + gap * (bars - 1))) / 2f
            val cy = size.height / 2f
            val maxH = size.height * 0.78f
            val radius = CornerRadius(bw / 2f)
            onDrawBehind {
                val voice = motion.voice()
                val t = motion.clock
                val energy = motion.energy.value
                val think = motion.think.value
                val breathe = motion.breathe()
                for (i in 0 until bars) {
                    // Mitte am höchsten, außen flacher, wie bei einer Stimme.
                    val center = 1f - kotlin.math.abs(i - (bars - 1) / 2f) / (bars / 2f)
                    val wave = 0.5f + 0.5f * sin(t * 5.2f + i * 1.1f)
                    val idle = 0.2f + 0.08f * wave + 0.06f * breathe
                    val speaking = voice * (0.35f + 0.65f * center) * (0.7f + 0.3f * wave)
                    val pulse = 0.5f + 0.5f * sin(t * 6f - i * 0.9f)
                    val fraction = lerp((idle + speaking).coerceIn(0.14f, 1f), 0.12f + 0.1f * pulse, think)
                    val h = maxOf(bw, fraction * maxH)
                    val x = left + i * (bw + gap)
                    val c = waveColor(i, motion)
                    val a = (0.55f + 0.45f * energy) * lerp(1f, 0.55f + 0.45f * pulse, think)
                    // Weicher Schein hinter dem Balken, dann der Balken selbst.
                    drawRoundRect(c, Offset(x - bw * 0.35f, cy - h / 2f - bw * 0.35f), Size(bw * 1.7f, h + bw * 0.7f), CornerRadius(bw), alpha = 0.22f * a, blendMode = BlendMode.Plus)
                    drawRoundRect(c, Offset(x, cy - h / 2f), Size(bw, h), radius, alpha = a.coerceAtMost(1f))
                }
            }
        },
    )
}

/** Verlauf des Mikrofonpegels für [LineWave]; wird nur beim Zeichnen fortgeschrieben, ohne Allokationen. */
private class HeardMeter {
    val history = FloatArray(LineBars)
    var head = 0
    var lastClock = -1f
    /** 0 = still, 1 = Stimme kommt an; steigt schnell, fällt langsam. */
    var presence by mutableFloatStateOf(0f)

    fun push(level: Float, clock: Float) {
        if (lastClock >= 0f && clock - lastClock < LineStep) return
        lastClock = clock
        history[head] = level
        head = (head + 1) % history.size
        val target = if (level > 0.06f) 1f else 0f
        presence += (target - presence) * if (target > presence) 0.5f else 0.04f
    }
}

private const val LineBars = 56
/** Sekunden je Balken: Der Verlauf läuft gemächlich von rechts nach links. */
private const val LineStep = 0.045f

/**
 * Wellenform in der Textzeile, solange noch kein Wort erkannt ist: der Pegel der letzten Augenblicke als Balken,
 * die neuesten rechts. Blendet mit [HeardMeter.presence] ein.
 */
@Composable
private fun LineWave(motion: VoiceMotion, meter: HeardMeter, modifier: Modifier) {
    Spacer(
        modifier.drawWithCache {
            val n = LineBars
            val step = size.width / n
            val bw = (step * 0.5f).coerceAtLeast(2f)
            val cy = size.height / 2f
            val maxH = size.height * 0.62f
            val radius = CornerRadius(bw / 2f)
            onDrawBehind {
                val t = motion.clock
                meter.push(motion.level.value, t)
                val a = meter.presence
                if (a < 0.01f) return@onDrawBehind
                for (k in 0 until n) {
                    // k = 0 ist der älteste Wert (links), n-1 der neueste (rechts).
                    val v = meter.history[(meter.head + k) % n]
                    val ripple = 0.5f + 0.5f * sin(t * 7f + k * 0.6f)
                    val h = maxOf(bw, (0.06f + v.coerceIn(0f, 1f) * (0.75f + 0.25f * ripple)) * maxH)
                    val fade = (k + 1f) / n
                    val c = waveColor(k % Bars, motion)
                    drawRoundRect(c, Offset(k * step + (step - bw) / 2f, cy - h / 2f), Size(bw, h), radius, alpha = (0.25f + 0.75f * fade) * a)
                }
            }
        },
    )
}

/**
 * Glaskante und Leuchtrand der Kapsel: Eine feine helle Kante, oben heller als unten, lässt das dunkle Glas
 * dicker wirken. Darum ein weicher Farbrand in der Phasenfarbe, überblendet zwischen den Phasen:
 * Zuhören kreist kräftig in Cyan-Blau und wird mit dem Pegel heller und breiter, außen läuft ein Pulsring.
 * Denken lässt einen gedämpft violetten Bogen ruhig kreisen. Sprechen atmet grün im Sprechtakt. Wartet die Blase
 * auf eine Antwort, pulsiert die Zuhörfarbe langsam und ohne Kreisen. Fertig bleibt ein schwacher neutraler Schein.
 * Liegt außerhalb der Kapsel, wird also nicht von deren Form abgeschnitten.
 */
private fun Modifier.voiceEdge(motion: VoiceMotion, animate: Boolean): Modifier = drawWithCache {
    val hair = 1.dp.toPx()
    val cx = size.width / 2f
    val cy = size.height / 2f
    fun sweep(colors: LongArray) = android.graphics.SweepGradient(cx, cy, (colors + colors.first()).map { Color(it).toArgb() }.toIntArray(), null)
    val shaders = listOf(sweep(ListenColors), sweep(ThinkColors), sweep(SpeakColors), sweep(WarnColors))
    val (listenBrush, thinkBrush, speakBrush, warmBrush) = shaders.map { ShaderBrush(it) }
    val thinkLine = SolidColor(ThinkColor)
    val neutralLine = SolidColor(NeutralColor)
    val matrix = android.graphics.Matrix()
    // Die Ringe folgen dem Umriss der Lasche samt den Flanken oben. Je Schicht ein fester, um ihren Abstand nach außen
    // gezogener Pfad, einmal pro Größe berechnet: Mit festen Pfaden und Strichbreiten kann das Tablet die Striche
    // zwischenspeichern; die Stimme verändert nur die Deckkraft.
    val base = Path().apply {
        when (val outline = CapsuleShape.createOutline(size, layoutDirection, this@drawWithCache)) {
            is Outline.Generic -> addPath(outline.path)
            is Outline.Rounded -> addRoundRect(outline.roundRect)
            is Outline.Rectangle -> addRect(outline.rect)
        }
    }
    fun grown(o: Float): Path = Path().apply {
        addPath(base)
        transform(androidx.compose.ui.graphics.Matrix().apply {
            translate(cx, 0f)
            // Oben bleibt die Kante am Bildschirmrand, nach unten und zur Seite wächst der Ring um o.
            scale((size.width + 2 * o) / size.width, (size.height + o) / size.height)
            translate(-cx, 0f)
        })
    }
    val layers = GlowLayers.map { (spread, width, alpha) -> Triple(grown(hair * spread), Stroke(hair * width), alpha) }
    val ripplePaths = List(RippleSteps) { i -> grown(hair * (2f + 22f * i / (RippleSteps - 1))) }
    onDrawWithContent {
        drawContent()
        // Pegel beim Zuhören, Sprechtakt beim Sprechen; beim Warten ein fester Grund, auf dem das Pulsieren liegt.
        val voice = motion.voice()
        val glow = motion.energy.value * (0.3f + 0.7f * voice + 0.4f * motion.await.value + 0.12f * motion.breathe().coerceAtLeast(0f))
        if (glow <= 0.01f) return@onDrawWithContent
        matrix.setRotate(if (animate) motion.spin else 0f, cx, cy)
        shaders.forEach { it.setLocalMatrix(matrix) }
        fun ring(brush: Brush, k: Float) {
            if (k <= 0.01f) return
            // Die Oberkante der Lasche liegt am Bildschirmrand und leuchtet nicht: nur Flanken, Seiten und Unterkante.
            clipRect(top = hair * 3f) {
                layers.forEachIndexed { layer, (path, stroke, alpha) ->
                    drawPath(
                        path, brush, alpha = (alpha * k * (1f + 0.8f * voice)).coerceAtMost(1f), style = stroke,
                        blendMode = if (layer == layers.lastIndex) BlendMode.SrcOver else BlendMode.Plus,
                    )
                }
            }
        }
        val think = motion.think.value
        ring(listenBrush, glow * motion.listenGlow(animate))
        ring(thinkLine, glow * think * 0.35f)
        ring(thinkBrush, glow * think * 1.6f)
        ring(speakBrush, glow * motion.speak.value)
        ring(warmBrush, glow * motion.warn.value)
        ring(neutralLine, glow * motion.neutral() * 0.3f)
        // Mikrofon offen: ein Ring läuft immer wieder von der Kante nach außen und verblasst (in festen Stufen).
        val ripple = motion.ripple.value
        if (ripple > 0.01f) {
            val phase = if (animate) motion.ripplePhase() else 0.3f
            val step = (phase * (RippleSteps - 1)).toInt().coerceIn(0, RippleSteps - 1)
            drawPath(
                ripplePaths[step], ListenAccent,
                alpha = (ripple * 0.55f * (1f - phase) * (1f - phase)).coerceIn(0f, 1f), style = Stroke(hair * (2.5f - 1.5f * phase)),
            )
        }
    }
}

/** Stufen, in denen der Pulsring nach außen läuft; feste Pfade statt einer neuen Form pro Bild. */
private const val RippleSteps = 12

/**
 * Leuchtrand um den ganzen Bildschirm, solange der Assistent aktiv ist: ein weicher, langsam kreisender blauer Schimmer
 * (beim Denken violett, beim Sprechen grün), der mit der Stimme etwas kräftiger wird. Nur abgerundete Rechtecke mit
 * Verlaufsfarbe, also pro Bild günstig.
 */
@Composable
private fun ScreenGlow(motion: VoiceMotion, animate: Boolean, visible: () -> Float, tab: () -> androidx.compose.ui.geometry.Rect?, modifier: Modifier) {
    Spacer(
        modifier.drawWithCache {
            val cx = size.width / 2f
            val cy = size.height / 2f
            fun sweep(colors: LongArray) = android.graphics.SweepGradient(cx, cy, (colors + colors.first()).map { Color(it).toArgb() }.toIntArray(), null)
            val listen = sweep(ListenColors)
            val think = sweep(ThinkColors)
            val speak = sweep(SpeakColors)
            val brushes = listOf(ShaderBrush(listen), ShaderBrush(think), ShaderBrush(speak))
            val matrix = android.graphics.Matrix()
            val dp = 1.dp.toPx()
            val corner = 28.dp.toPx()
            val strokes = ScreenGlowLayers.associate { (width, _) -> width to Stroke(width * dp * 2f) }
            onDrawBehind {
                val v = visible().coerceIn(0f, 1f)
                if (v <= 0.01f) return@onDrawBehind
                matrix.setRotate(if (animate) motion.spin * 0.6f else 0f, cx, cy)
                listen.setLocalMatrix(matrix)
                think.setLocalMatrix(matrix)
                speak.setLocalMatrix(matrix)
                val voice = motion.voice()
                val parts = floatArrayOf(
                    (1f - motion.think.value - motion.speak.value).coerceIn(0f, 1f), motion.think.value, motion.speak.value,
                )
                val strength = v * (0.55f + 0.45f * voice)
                val t = tab()
                for (i in brushes.indices) {
                    val k = parts[i] * strength
                    if (k <= 0.01f) continue
                    // Innen nach außen: breiter weicher Schein, dann eine feine helle Kante am Rand.
                    for ((width, alpha) in ScreenGlowLayers) {
                        // Feste Breite: Dann rechnet das Tablet den Strich nur einmal; die Stimme hebt nur die Helligkeit.
                        val w = width * dp
                        // Strich mittig auf der Bildschirmkante, die äußere Hälfte liegt außerhalb. Oben im Bereich der
                        // Lasche ausgespart: Dort läuft der Rand der Lasche weiter, ihre Flanken treffen genau hier auf.
                        val cut = t?.takeIf { it.width >= 1f }
                        if (cut != null) {
                            clipRect(cut.left + CapsuleFlare.toPx() * 0.5f, -w, cut.right - CapsuleFlare.toPx() * 0.5f, cut.bottom, ClipOp.Difference) {
                                drawRoundRect(brushes[i], Offset.Zero, size, CornerRadius(corner), alpha = (alpha * k * (1f + 0.6f * voice)).coerceAtMost(1f), style = strokes.getValue(width), blendMode = BlendMode.Plus)
                            }
                        } else {
                            drawRoundRect(brushes[i], Offset.Zero, size, CornerRadius(corner), alpha = (alpha * k * (1f + 0.6f * voice)).coerceAtMost(1f), style = strokes.getValue(width), blendMode = BlendMode.Plus)
                        }
                    }
                }
            }
        },
    )
}

/** Breite in dp und Deckkraft der Schichten des Bildschirm-Leuchtrands. */
private val ScreenGlowLayers = listOf(28f to 0.07f, 14f to 0.12f, 6f to 0.22f, 2f to 0.5f)

/**
 * Farbiger Schimmer innen im Glas, hinter dem Text: Er trägt die Phasenfarbe auch dorthin, wo der Leuchtrand vor
 * einem hellen Hintergrund verblasst. Beim Zuhören geht er vom Symbol aus und pulsiert mit dem Pegel, beim Sprechen
 * atmet er im Sprechtakt, beim Denken wandert ein violetter Lichtfleck langsam hin und her. Schwach genug, dass der
 * weiße Text gut lesbar bleibt.
 */
private fun Modifier.voiceTint(motion: VoiceMotion, animate: Boolean): Modifier = drawWithCache {
    val r = CornerRadius(CapsuleRadius.toPx())
    val origin = Offset(14.dp.toPx() + SymbolSize.toPx() / 2f, 14.dp.toPx() + SymbolSize.toPx() / 2f)
    val radius = maxOf(size.width * 0.55f, 1f)
    fun from(color: Color) = Brush.radialGradient(0f to color, 1f to color.copy(alpha = 0f), center = origin, radius = radius)
    val listen = from(ListenAccent)
    val speak = from(SpeakColor)
    val warm = from(Color(WarnColors[0]))
    // Der Lichtfleck beim Denken wird nur verschoben, nicht neu angelegt.
    val spot = radius * 0.7f
    val thinkShader = android.graphics.RadialGradient(
        0f, 0f, spot, intArrayOf(ThinkColor.toArgb(), ThinkColor.copy(alpha = 0f).toArgb()), null, android.graphics.Shader.TileMode.CLAMP,
    )
    val think = ShaderBrush(thinkShader)
    val matrix = android.graphics.Matrix()
    onDrawBehind {
        val voice = motion.voice()
        fun fill(brush: Brush, k: Float) {
            // Nur ein Hauch: Die Blase bleibt schwarz wie die Lasche, die Farbe zeigt sich vor allem am Rand.
            if (k > 0.005f) drawRoundRect(brush, cornerRadius = r, alpha = (k * TintStrength).coerceAtMost(1f))
        }
        fill(listen, (0.14f + 0.2f * voice + 0.06f * motion.await.value) * motion.listenGlow(animate))
        fill(speak, (0.1f + 0.22f * voice) * motion.speak.value)
        fill(warm, 0.12f * motion.warn.value)
        val t = motion.think.value
        if (t > 0.005f) {
            val x = if (animate) size.width * (0.5f + 0.38f * sin(motion.clock * 0.9f)) else origin.x
            matrix.setTranslate(x, size.height / 2f)
            thinkShader.setLocalMatrix(matrix)
            fill(think, 0.2f * t)
        }
    }
}

/** Anteil des farbigen Schimmers im Inneren der Blase. */
private const val TintStrength = 0.3f

/** Schichten des Leuchtrands: Abstand nach außen und Breite in dp, Deckkraft. */
private val GlowLayers = listOf(Triple(5f, 8f, 0.08f), Triple(2.5f, 4f, 0.16f), Triple(0.5f, 1.5f, 0.75f))

/** Überschrift und Unterzeile je nach Zustand; auch für den Test in den Einstellungen. */
internal fun AssistantState.lines(): Pair<String, String> {
    fun quoted(t: String?) = t?.let { "„$it“" }
    return when (this) {
        AssistantState.Idle -> tr(R.string.vp_how_help) to tr(R.string.vp_listen_soon)
        AssistantState.NeedsPermission -> tr(R.string.vp_allow_mic) to tr(R.string.vp_tap_for_voice)
        is AssistantState.Unavailable ->
            if (canDownload) tr(R.string.vp_lang_missing) to tr(R.string.vp_tap_download)
            else tr(R.string.vp_stt_unavailable) to tr(R.string.vp_lang_not_offline)
        is AssistantState.Listening -> when {
            partial.isNotEmpty() -> partial to tr(R.string.vp_listening)
            // Erkenner ohne Zwischentext (Home Assistant): wenigstens zeigen, dass die Stimme ankommt.
            hearing -> tr(R.string.vp_hear_you) to (prompt ?: tr(R.string.vp_text_appears))
            prompt != null -> prompt to FollowUpHint
            else -> tr(R.string.vp_listening) to tr(R.string.vp_example)
        }
        is AssistantState.Working -> transcript to tr(R.string.vp_moment)
        is AssistantState.Done -> text to quoted(transcript)!!
        is AssistantState.Permission -> question to quoted(transcript)!!
        is AssistantState.Choose -> question to quoted(transcript)!!
        is AssistantState.NotUnderstood -> AutoClose.NotUnderstoodText to quoted(transcript)!!
        is AssistantState.Answer -> text to quoted(transcript)!!
        is AssistantState.Failed -> text to (quoted(transcript) ?: tr(R.string.vp_tap_retry))
        is AssistantState.Closing -> shown.lines()
    }
}

/** Unterzeile, solange nach einer Rückfrage das Mikrofon offen ist. */
private val FollowUpHint get() = tr(R.string.vp_follow_hint)

/**
 * Was gerade als Haupttext steht. Solange der Text dasselbe meint (das Gehörte beim Zuhören und Denken), bleiben
 * schon sichtbare Wörter stehen und nur neue blenden ein.
 */
private fun AssistantState.textKey(title: String): String = when (this) {
    is AssistantState.Listening -> when {
        partial.isNotEmpty() -> "heard"
        // Die Rückfrage bleibt stehen, auch wenn die Stimme schon ankommt.
        prompt != null -> "prompt"
        else -> "hint"
    }
    is AssistantState.Working -> "heard"
    // Die Antwort wächst mit dem Strom; schon sichtbare Wörter bleiben stehen.
    is AssistantState.Answer -> "answer"
    else -> title
}

/**
 * Dunkle Glaskapsel wie „Search or Ask“ auf dem Mac: links die Wellenform oder das Profilbild, daneben der Text mit
 * Cursor, rechts das Mikrofon. Beim Zuhören steht „Frag etwas …“ als Platzhalter, dann live das Gehörte, danach die
 * Antwort mit dem Gehörten als Unterzeile. Sie wächst und schrumpft weich mit dem Text; eine lange Antwort lässt sich
 * ab [maxTextHeight] in der Kapsel scrollen. Bei Rückfragen folgt die Auswahl.
 */
@Composable
private fun VoiceCapsule(
    state: AssistantState,
    /** Hört zu, denkt, spricht, wartet auf Antwort; bestimmt die Ansage für Screenreader und das Mikrofon-Symbol. */
    activity: VoiceActivity,
    /** Mit wem HeimDash spricht; das Haus heißt: nur allgemeine Befehle, nichts Persönliches. */
    speaker: Profile?,
    motion: VoiceMotion,
    animate: Boolean,
    maxTextHeight: Dp,
    onTap: () -> Unit,
    /** Jede Berührung der Kapsel, auch Scrollen. */
    onTouch: () -> Unit,
    onChoose: (Interpretation.Option) -> Unit,
    onApprove: (Boolean) -> Unit,
    onCancel: () -> Unit,
    onCard: (AnswerCard) -> Unit,
    modifier: Modifier,
    /** Lage der Lasche im Fenster, `null` ohne Lasche (etwa bei einer Antwortkarte); für den Leuchtrand. */
    onTabBounds: (androidx.compose.ui.geometry.Rect?) -> Unit = {},
) {
    val lines = state.lines()
    val listening = state is AssistantState.Listening
    // Nach einer Rückfrage steht beim Zuhören die Frage statt des Platzhalters.
    val prompt = (state as? AssistantState.Listening)?.prompt
    // Noch nichts gehört: Platzhalter. Ob das Mikrofon offen ist und die Stimme ankommt, zeigt die Blase selbst.
    val waiting = listening && (state as AssistantState.Listening).partial.isEmpty() && prompt == null
    // Die Unterzeile trägt nur Inhalt (das Gehörte unter der Antwort), keine Zustandswörter wie „Ich höre zu …“
    // oder „Einen Moment …“; den Zustand zeigen Farbe und Bewegung.
    val showSubtitle = !listening && state !is AssistantState.Working && state != AssistantState.Idle
    val title = if (state is AssistantState.Listening && state.partial.isEmpty() && prompt != null) prompt else lines.first
    val subtitle = lines.second
    val description = activity.description()
    // Nach oben wegwischen beendet alles, wie das X. Eine lange Antwort scrollt erst zu Ende, der Rest schiebt die Blase.
    val lift = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    fun release(velocity: Float) {
        val far = with(density) { DismissDistance.toPx() }
        scope.launch {
            if (lift.value < -far || velocity < -DismissVelocity && lift.value < 0f) {
                lift.animateTo(-far * 4, tween(180))
                onCancel()
            } else lift.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium))
        }
    }
    val drag = rememberDraggableState { dy -> scope.launch { lift.snapTo((lift.value + dy).coerceAtMost(0f)) } }
    val nested = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Zurück nach unten: erst die Blase zurückholen, dann scrollen.
                if (lift.value < 0f && available.y > 0f) {
                    val take = minOf(available.y, -lift.value)
                    scope.launch { lift.snapTo(lift.value + take) }
                    return Offset(0f, take)
                }
                return Offset.Zero
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y < 0f && source == NestedScrollSource.UserInput) {
                    scope.launch { lift.snapTo(lift.value + available.y) }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (lift.value == 0f) return Velocity.Zero
                release(available.y)
                return available
            }
        }
    }
    Column(
        modifier
            .graphicsLayer {
                translationY = lift.value
                alpha = (1f + lift.value / (DismissDistance.toPx() * 3f)).coerceIn(0f, 1f)
            }
            .nestedScroll(nested)
            .draggable(drag, Orientation.Vertical, onDragStopped = { v -> release(v) })
            .onGloballyPositioned { VoiceCapsuleArea.bottom = it.boundsInRoot().bottom }.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                onTouch()
            }
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state is AssistantState.Answer) {
            SideEffect { onTabBounds(null) }
            AnswerSheet(
                state = state,
                activity = activity,
                speaker = speaker,
                motion = motion,
                animate = animate,
                maxTextHeight = maxTextHeight,
                onTap = onTap,
                onCard = onCard,
            )
            return@Column
        }
        DisposableEffect(Unit) { onDispose { onTabBounds(null) } }
        Row(
            Modifier
                .fillMaxWidth()
                .onGloballyPositioned { onTabBounds(it.boundsInRoot()) }
                // Farbiger Rand um die Lasche; er schließt oben an den Leuchtrand des Bildschirms an (ScreenGlow).
                .voiceEdge(motion, animate)
                .then(if (animate) Modifier.animateContentSize(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) else Modifier)
                // Gefüllt statt zugeschnitten und ohne Schatten: Beides entlang der geschwungenen Form kostete bei jedem
                // Bild der Größenanimation viel Zeit, die Blase ruckelte beim Ein- und Ausblenden.
                .background(CapsuleBrush, CapsuleShape)
                .padding(horizontal = CapsuleFlare)
                .voiceTint(motion, animate)
                .clickable(interactionSource = null, indication = null, onClick = onTap)
                .padding(start = 14.dp, end = 22.dp, top = 18.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Das Symbol bleibt oben neben der ersten Zeile, wenn die Antwort lang wird.
            // Der Zustand ist nicht nur an der Farbe zu erkennen: Screenreader sagen ihn an, sobald er wechselt.
            Box(
                Modifier
                    .align(Alignment.Top)
                    .size(SymbolSize)
                    .semantics {
                        contentDescription = tr(R.string.vp_voice_assistant)
                        stateDescription = description
                        liveRegion = LiveRegionMode.Polite
                    },
            ) {
                Crossfade(speaker, animationSpec = if (animate) tween(450) else snap(), label = "who") { who ->
                    if (who != null) ProfileAvatar(who, SymbolSize) else VoiceWave(motion, Modifier.fillMaxSize())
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
                        // Sobald die Stimme ankommt, weicht der Platzhalter einer laufenden Wellenform, bis die ersten
                        // Wörter erkannt sind. So ist sofort zu sehen, dass das Tablet zuhört.
                        val heard = remember { HeardMeter() }
                        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                            Text(
                                tr(R.string.vp_ask),
                                style = TextStyle(fontFamily = Inter, fontSize = 26.sp, color = Placeholder),
                                modifier = Modifier.padding(start = 6.dp).graphicsLayer { alpha = 1f - heard.presence },
                            )
                            if (animate) LineWave(motion, heard, Modifier.fillMaxSize().padding(start = 10.dp, end = 4.dp))
                        }
                    }
                } else {
                    key(state.textKey(title)) {
                        WordReveal(
                            title,
                            animate = animate,
                            cursor = listening,
                            style = TextStyle(fontFamily = Inter, fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Medium, color = Color.White),
                        )
                    }
                }
                if (showSubtitle) {
                    Crossfade(subtitle, animationSpec = if (animate) tween(300) else snap(), label = "subtitle") {
                        Text(
                            it,
                            style = TextStyle(fontFamily = Inter, fontSize = 17.sp, color = HdColors.TextSecondary),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            // Offenes Mikrofon deutlich zeigen (Datenschutz): weiß mit pulsierendem roten Punkt. Beim Sprechen
            // durchgestrichen, damit klar ist, dass gerade niemand zuhört; vor einer Rückfrage mit offenem Ring.
            MicGlyph(
                mode = when {
                    listening -> MicMode.Live
                    activity.phase == Phase.AwaitingReply -> MicMode.Soon
                    activity.phase == Phase.Speaking || activity.phase == Phase.Thinking -> MicMode.Muted
                    else -> MicMode.Off
                },
                animate = animate,
                modifier = Modifier.align(Alignment.Top).padding(top = (SymbolSize - 26.dp) / 2),
            )
        }
        val cards = state.answerCards()
        if (cards.isNotEmpty()) AnswerCards(cards, CapsuleFill, onCard)
        if (state is AssistantState.Permission) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip(tr(R.string.cmn_allow), primary = true) { onApprove(true) }
                Chip(tr(R.string.cmn_cancel), primary = false) { onApprove(false) }
            }
        }
        if (state is AssistantState.Choose) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                state.options.forEach { option -> Chip(option.label, primary = true) { onChoose(option) } }
                Chip(tr(R.string.cmn_cancel), primary = false, onClick = onCancel)
            }
        }
    }
}

/** Heller Grund der Antwortkarte, deckend statt Glas: kein Weichzeichner hinter Text, der lange stehen bleibt. */
private val SheetFill = Color(0xFFF8F8FA)
private val SheetText = Color(0xFF111114)
private val SheetSecondary = Color(0xFF6E6E73)
private val SheetPill = Color(0xFFE9E9EE)
private val SheetShape = SquircleShape(34.dp)
private val OrbSize = 44.dp
private val AnswerLine = 38.sp

/** So viele Zeilen der Antwort stehen ohne Scrollen da. */
private const val AnswerLines = 4

/**
 * Antwortkarte wie bei HomeView: heller Grund, oben links die Sprachblase klein als dunkle Kugel (mit der
 * Wellenform bzw. dem Profilbild), darunter groß die Antwort (etwa [AnswerLines] Zeilen, längere scrollen), darunter
 * graue Quellen-Pillen („Wikipedia“), darunter ein großes Bild als Squircle-Karte, wenn die KI eins zeigt, und
 * zuletzt die übrigen Karten (Rezept, App). Ersetzt die dunkle Kapsel, sobald die KI antwortet; Zuhören und Denken
 * bleiben in der Kapsel.
 */
@Composable
private fun AnswerSheet(
    state: AssistantState.Answer,
    activity: VoiceActivity,
    speaker: Profile?,
    motion: VoiceMotion,
    animate: Boolean,
    maxTextHeight: Dp,
    onTap: () -> Unit,
    onCard: (AnswerCard) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    // Weich einblenden, wenn die Kapsel zur Karte wird.
    val shown = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) }
    fun open(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = shown.value
                val k = 0.96f + 0.04f * shown.value
                scaleX = k
                scaleY = k
                transformOrigin = TransformOrigin(0.5f, 0f)
            }
            .shadow(24.dp, SheetShape, clip = false, ambientColor = Color.Black, spotColor = Color.Black)
            .then(if (animate) Modifier.animateContentSize(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) else Modifier)
            .clip(SheetShape)
            .background(SheetFill)
            .clickable(interactionSource = null, indication = null, onClick = onTap)
            .padding(start = 26.dp, end = 26.dp, top = 18.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(OrbSize)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(Color(0xFF0C0C12))
                    .semantics {
                        contentDescription = tr(R.string.vp_voice_assistant)
                        stateDescription = activity.description()
                        liveRegion = LiveRegionMode.Polite
                    },
                contentAlignment = Alignment.Center,
            ) {
                Crossfade(speaker, animationSpec = if (animate) tween(450) else snap(), label = "who") { who ->
                    if (who != null) ProfileAvatar(who, OrbSize) else VoiceWave(motion, Modifier.fillMaxSize().padding(7.dp))
                }
            }
            Spacer(Modifier.weight(1f))
            // Auch auf der hellen Karte bleibt sichtbar, ob das Mikrofon gleich wieder aufgeht (Datenschutz).
            Box(Modifier.size(OrbSize).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0xFF0C0C12)), contentAlignment = Alignment.Center) {
                MicGlyph(
                    mode = when (activity.phase) {
                        Phase.AwaitingReply -> MicMode.Soon
                        Phase.Speaking, Phase.Thinking -> MicMode.Muted
                        else -> MicMode.Off
                    },
                    animate = animate,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        val image = state.cards.filterIsInstance<AnswerCard.Image>().lastOrNull()
        val lines = with(density) { (AnswerLine * AnswerLines).toDp() }
        // Text und Quellen; die Zeilenlänge bleibt begrenzt, damit die große Schrift gut lesbar bleibt.
        val text: @Composable (Modifier) -> Unit = { m ->
            Column(m.widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.fillMaxWidth().heightIn(max = minOf(lines, maxTextHeight)).verticalScroll(rememberScrollState())) {
                    key("answer") {
                        WordReveal(
                            state.text,
                            animate = animate,
                            cursor = false,
                            style = TextStyle(fontFamily = Inter, fontSize = 30.sp, lineHeight = AnswerLine, fontWeight = FontWeight.SemiBold, color = SheetText),
                        )
                    }
                }
                // Erledigtes und Quellen als kleine graue Pillen; eine Quelle pro Website.
                val sites = remember(state.sources) {
                    state.sources.mapNotNull { s -> de.heimdash.assistant.ai.siteName(s.url)?.let { it to s.url } }.distinctBy { it.first }.take(3)
                }
                if (state.actions.isNotEmpty() || sites.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.actions.forEach { SheetPill(it, check = true) }
                        sites.forEach { (name, url) -> SheetPill(name) { open(url) } }
                    }
                }
            }
        }
        if (image != null) {
            // Querformat: Text links, Bild rechts statt untereinander.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                text(Modifier.weight(1f))
                Box(Modifier.width(440.dp)) {
                    AnswerImage(image, animate) { (image.pageUrl ?: image.imageUrl)?.let(::open) }
                }
            }
        } else text(Modifier)
        // Die App zur Antwort (Wetter, Kalender …) ist schon hinter der Blase offen; eine Karte dafür wäre doppelt.
        val others = state.cards.filter { it !is AnswerCard.Image && it !is AnswerCard.App }
        if (others.isNotEmpty()) AnswerCards(others, CardColors.Light, onCard)
    }
}

/** Kleine graue Pille auf der Antwortkarte: Quelle (antippbar) oder Erledigtes mit Haken. */
@Composable
private fun SheetPill(label: String, check: Boolean = false, onClick: (() -> Unit)? = null) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(SheetPill)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(start = if (check) 10.dp else 14.dp, end = 14.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (check) Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = Color(0xFF34A853), modifier = Modifier.size(16.dp))
        Text(label, fontFamily = Inter, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = SheetSecondary, maxLines = 1)
    }
}

/**
 * Großes Bild zur Antwort als Squircle-Karte. Bis es da ist, steht eine ruhige graue Fläche; findet sich keins,
 * verschwindet die Karte wieder, statt einen Fehler zu zeigen.
 */
@Composable
private fun AnswerImage(card: AnswerCard.Image, animate: Boolean, onClick: () -> Unit) {
    var failed by remember(card) { mutableStateOf(false) }
    val bitmap by androidx.compose.runtime.produceState(AnswerImages.cached(card), card) {
        if (value == null) value = AnswerImages.load(card).also { if (it == null) failed = true }
    }
    if (failed) return
    val shape = SquircleShape(28.dp)
    val image = bitmap
    val ratio = image?.let { (it.width.toFloat() / it.height).coerceIn(0.75f, 1.9f) } ?: 1.5f
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(max = 340.dp)
            .aspectRatio(ratio)
            .clip(shape)
            .background(SheetPill)
            .clickable(onClick = onClick)
            .semantics { contentDescription = card.caption ?: tr(R.string.vp_answer_image) },
    ) {
        if (image != null) {
            val alpha = remember { Animatable(if (animate) 0f else 1f) }
            LaunchedEffect(Unit) { alpha.animateTo(1f, tween(250)) }
            androidx.compose.foundation.Image(
                image,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha.value },
            )
        }
    }
}

/** Zustand in Worten, für Screenreader; sichtbar ist er nur über Farbe und Bewegung der Blase. */
internal fun VoiceActivity.description(): String = when (phase) {
    Phase.Idle -> tr(R.string.vp_ready)
    Phase.Listening -> if (followUp) tr(R.string.vp_hears_reply) else tr(R.string.vp_listens)
    Phase.Thinking -> tr(R.string.vp_thinking)
    Phase.Speaking -> if (followUp) tr(R.string.vp_asks_back) else tr(R.string.vp_speaking)
    Phase.AwaitingReply -> tr(R.string.vp_hears_soon)
    Phase.Finished -> tr(R.string.cmn_done)
}

/** Blinkender Textcursor; das Blinken wird nur in der Ebene gelesen. Ohne [animate] steht er still und kostet keine Frames. */
@Composable
private fun Cursor(animate: Boolean) {
    val blink = if (animate) {
        rememberInfiniteTransition(label = "cursor").animateFloat(
            1f, 0f,
            infiniteRepeatable(tween(530, easing = LinearEasing), RepeatMode.Reverse),
            label = "blink",
        )
    } else {
        null
    }
    Box(
        Modifier
            .width(2.dp)
            .height(30.dp)
            .then(if (blink != null) Modifier.graphicsLayer { alpha = (blink.value * 2f).coerceAtMost(1f) } else Modifier)
            .background(Color.White, RoundedCornerShape(1.dp)),
    )
}

/** Zustand des Mikrofon-Symbols. */
private enum class MicMode {
    /** Offen: weiß, roter Punkt pulsiert. */
    Live,
    /** Gleich wieder offen (Rückfrage gestellt): weiß, roter Ring atmet. */
    Soon,
    /** Zu, während gesprochen oder nachgedacht wird: gedimmt und durchgestrichen. */
    Muted,
    /** Fertig: gedimmt. */
    Off,
}

/** Mikrofon-Symbol, gezeichnet statt als Icon-Bibliothek. Wechsel zwischen den Zuständen werden weich überblendet. */
@Composable
private fun MicGlyph(mode: MicMode, animate: Boolean, modifier: Modifier = Modifier) {
    val pulse = if ((mode == MicMode.Live || mode == MicMode.Soon) && animate) rememberInfiniteTransition(label = "mic").animateFloat(
        1f, 0.35f,
        infiniteRepeatable(tween(if (mode == MicMode.Live) 700 else 1100, easing = LinearEasing), RepeatMode.Reverse),
        label = "micPulse",
    ) else null
    val spec = if (animate) tween<Float>(300) else snap()
    val bright by androidx.compose.animation.core.animateFloatAsState(if (mode == MicMode.Live || mode == MicMode.Soon) 1f else 0f, spec, label = "micBright")
    val slash by androidx.compose.animation.core.animateFloatAsState(if (mode == MicMode.Muted) 1f else 0f, spec, label = "micSlash")
    val dot by androidx.compose.animation.core.animateFloatAsState(if (mode == MicMode.Live) 1f else 0f, spec, label = "micDot")
    val ring by androidx.compose.animation.core.animateFloatAsState(if (mode == MicMode.Soon) 1f else 0f, spec, label = "micRing")
    Canvas(modifier.size(26.dp)) {
        val w = size.width
        val line = 1.8.dp.toPx()
        val color = lerp(Placeholder, Color.White, bright)
        drawRoundRect(color, Offset(w * 0.35f, w * 0.04f), Size(w * 0.3f, w * 0.52f), CornerRadius(w * 0.15f))
        drawArc(color, 0f, 180f, false, Offset(w * 0.2f, w * 0.2f), Size(w * 0.6f, w * 0.52f), style = Stroke(line, cap = StrokeCap.Round))
        drawLine(color, Offset(w / 2f, w * 0.72f), Offset(w / 2f, w * 0.94f), line, cap = StrokeCap.Round)
        if (slash > 0.01f) {
            // Strich wächst von oben links nach unten rechts, mit dunklem Rand, damit er sich vom Mikrofon abhebt.
            val from = Offset(w * 0.12f, w * 0.06f)
            val to = Offset(lerp(from.x, w * 0.88f, slash), lerp(from.y, w * 0.94f, slash))
            drawLine(CapsuleFill.copy(alpha = 1f), from, to, line * 2.6f, cap = StrokeCap.Round)
            drawLine(color, from, to, line, cap = StrokeCap.Round)
        }
        val a = pulse?.value ?: 1f
        if (dot > 0.01f) drawCircle(MicLive, radius = w * 0.13f, center = Offset(w * 0.9f, w * 0.1f), alpha = dot * a)
        if (ring > 0.01f) drawCircle(MicLive, radius = w * 0.11f, center = Offset(w * 0.9f, w * 0.1f), alpha = ring * a, style = Stroke(line))
    }
}

/** Roter Punkt am Mikrofon, solange es offen ist. */
private val MicLive = Color(0xFFFF453A)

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

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

// --- Vorschauen: ein Bild pro Ablauf-Phase, jeweils vor dunklem und hellem Hintergrund ---

/**
 * Kapsel in [state] und [activity], mit eingeschwungener Bewegung, aber ohne Animation (wie bei reduzierter
 * Bewegung); oben vor dunklem, unten vor hellem Hintergrund. Ohne Statuswort muss die Phase hier allein an Farbe,
 * Rand und Symbol erkennbar sein.
 */
@Composable
private fun CapsulePreview(state: AssistantState, activity: VoiceActivity) {
    Column(Modifier.width(820.dp)) {
        for (light in listOf(false, true)) key(light) {
            val motion = remember { VoiceMotion(mood(state, activity), talking = if (activity.phase == Phase.Speaking) 1f else 0f) }
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(if (light) Color(0xFFD9E4EA) else Color(0xFF0E1F26))
                    .padding(32.dp),
            ) {
                VoiceCapsule(
                    state = state,
                    activity = activity,
                    speaker = null,
                    motion = motion,
                    animate = false,
                    maxTextHeight = 400.dp,
                    onTap = {},
                    onTouch = {},
                    onChoose = {},
                    onApprove = {},
                    onCancel = {},
                    onCard = {},
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private val PreviewChoose = AssistantState.Choose(
    "Licht an", "In welchem Raum?",
    listOf(
        Interpretation.Option("Küche", de.heimdash.assistant.intent.Command.SetPower(listOf("l1"), true)),
        Interpretation.Option("Büro", de.heimdash.assistant.intent.Command.SetPower(listOf("l2"), true)),
    ),
)

@Preview(name = "1 Hört zu")
@Composable
private fun PreviewListening() = CapsulePreview(AssistantState.Listening(partial = "Mach das Licht in der"), VoiceActivity(Phase.Listening))

@Preview(name = "1 Hört zu, noch nichts gehört")
@Composable
private fun PreviewListeningEmpty() = CapsulePreview(AssistantState.Listening(), VoiceActivity(Phase.Listening))

@Preview(name = "2 Denkt")
@Composable
private fun PreviewThinking() = CapsulePreview(AssistantState.Working("Wie wird das Wetter morgen?"), VoiceActivity(Phase.Thinking))

@Preview(name = "3 Spricht")
@Composable
private fun PreviewSpeaking() = CapsulePreview(
    AssistantState.Answer("Wie wird das Wetter morgen?", "Morgen wird es sonnig bei bis zu 18 Grad.", finished = true),
    VoiceActivity(Phase.Speaking),
)

@Preview(name = "4a Stellt Rückfrage")
@Composable
private fun PreviewAsking() = CapsulePreview(PreviewChoose, VoiceActivity(Phase.Speaking, followUp = true))

@Preview(name = "4b Wartet auf Antwort")
@Composable
private fun PreviewAwaitingReply() = CapsulePreview(PreviewChoose, VoiceActivity(Phase.AwaitingReply, followUp = true))

@Preview(name = "4c Hört Antwort zu")
@Composable
private fun PreviewReplyListening() = CapsulePreview(AssistantState.Listening(prompt = "In welchem Raum?"), VoiceActivity(Phase.Listening, followUp = true))

@Preview(name = "5 Fertig")
@Composable
private fun PreviewFinished() = CapsulePreview(AssistantState.Done("Licht aus", "Küche aus"), VoiceActivity(Phase.Finished))

@Preview(name = "6 Nicht verstanden")
@Composable
private fun PreviewNotUnderstood() = CapsulePreview(AssistantState.NotUnderstood("Mach mal was Schönes"), VoiceActivity(Phase.Finished))

private fun AssistantState.hasAnswerImage() = this is AssistantState.Answer && cards.any { it is AnswerCard.Image }

/**
 * Karten unter der Antwort aus Tool-Ergebnissen der KI (Rezept, Bild …). Die App zum Thema ist bereits hinter der
 * Blase aufgegangen, dafür gibt es keine eigene Karte mehr: Sie wäre doppelt.
 */
private fun AssistantState.answerCards(): List<AnswerCard> = when (this) {
    is AssistantState.Answer -> cards.filter { it !is AnswerCard.App }
    else -> emptyList()
}
