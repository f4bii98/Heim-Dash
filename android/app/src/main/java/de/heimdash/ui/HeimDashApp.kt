package de.heimdash.ui

import de.heimdash.tr
import de.heimdash.ui.components.WallpaperChoice
import de.heimdash.ui.components.SquircleShape
import androidx.activity.compose.BackHandler
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.animation.EnterExitState
import de.heimdash.data.FaceKind
import de.heimdash.ui.components.WindowCover
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.input.pointer.PointerEventPass
import de.heimdash.data.TimerAlarm
import de.heimdash.ui.components.GlassFrame
import de.heimdash.ui.components.LocalLiquidBackdrop
import de.heimdash.ui.components.LocalGlassFrame
import de.heimdash.ui.components.LocalReducedMotion
import de.heimdash.ui.components.glassFrame
import de.heimdash.ui.components.rememberReducedMotion
import de.heimdash.ui.faces.MusicFace
import de.heimdash.ui.faces.PhotoFace
import de.heimdash.ui.faces.SculptedFace
import de.heimdash.ui.faces.StackedFace
import de.heimdash.ui.timer.TimerApp
import de.heimdash.ui.timer.TimerOverlay
import de.heimdash.ui.faces.WorldClockApp
import de.heimdash.ui.home.LevelHost
import de.heimdash.ui.panels.DoorbellView
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import de.heimdash.ui.components.WallpaperRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import de.heimdash.R
import de.heimdash.data.HomeAssistant
import de.heimdash.data.HomeState
import de.heimdash.data.HostedWidgets
import de.heimdash.data.NativeApps
import de.heimdash.ui.components.BackdropHost
import de.heimdash.ui.components.Edge
import de.heimdash.ui.components.edgeSwipe
import de.heimdash.ui.components.GlassCloseButton
import de.heimdash.ui.components.LiveLens
import de.heimdash.ui.components.liveLensSource
import de.heimdash.ui.components.rememberLiveLens
import de.heimdash.ui.components.frostedBackground
import de.heimdash.ui.components.longPressAnywhere
import de.heimdash.ui.components.pressable
import de.heimdash.ui.components.rememberBackdrop
import de.heimdash.ui.components.snapNow
import de.heimdash.ui.faces.AnalogFace
import de.heimdash.ui.faces.CalendarFace
import de.heimdash.ui.faces.DigitalFace
import de.heimdash.ui.faces.ModularFace
import de.heimdash.ui.faces.WeatherFace
import de.heimdash.ui.faces.rememberNow
import de.heimdash.ui.home.HomeScreen
import de.heimdash.ui.launcher.AppGrid
import de.heimdash.ui.launcher.AppId
import de.heimdash.ui.launcher.ComingSoon
import de.heimdash.ui.weather.WeatherApp
import de.heimdash.ui.panels.ControlCenter
import de.heimdash.ui.panels.ControlCenterActions
import de.heimdash.ui.panels.VoiceOverlay
import de.heimdash.ui.panels.appId
import de.heimdash.ui.panels.prepare
import de.heimdash.assistant.AssistantState
import de.heimdash.ui.panels.VoiceCapsuleArea
import de.heimdash.assistant.stt.SherpaSpeechToText
import de.heimdash.assistant.AndroidVoiceOutput
import de.heimdash.assistant.tts.NaturalVoice
import de.heimdash.assistant.tts.PiperTts
import de.heimdash.assistant.AssistantCoordinator
import de.heimdash.assistant.VoicePrefs
import de.heimdash.assistant.ai.AiAssistant
import de.heimdash.assistant.ai.AiPrefs
import de.heimdash.assistant.ai.AiToolbox
import de.heimdash.assistant.intent.Command
import de.heimdash.data.WeatherService
import de.heimdash.ui.music.AssistantMusic
import java.time.LocalDateTime
import de.heimdash.assistant.wake.WakeWordEngine
import de.heimdash.assistant.wake.MicroWakeWord
import de.heimdash.assistant.VoiceMode
import de.heimdash.satellite.HaSatellite
import de.heimdash.satellite.SatelliteHost
import de.heimdash.identity.ConversationIdentity
import de.heimdash.identity.FaceIdentity
import de.heimdash.identity.Nearness
import de.heimdash.identity.PersonIdentity
import de.heimdash.identity.Proximity
import de.heimdash.data.AmbientPhotos
import de.heimdash.data.DropTarget
import de.heimdash.data.FacePhotos
import de.heimdash.data.PhotoDrop
import de.heimdash.data.WallpaperPhotos
import de.heimdash.data.DisplayPhase
import de.heimdash.data.DisplayRest
import de.heimdash.data.DisplayScene
import de.heimdash.data.sceneFor
import de.heimdash.ui.faces.AmbientPhotoView
import de.heimdash.ui.faces.rememberSlideshow
import de.heimdash.data.ProfileStore
import de.heimdash.data.SignInSource
import de.heimdash.identity.voice.SpeakerIdentity
import de.heimdash.ui.components.appPullDown
import de.heimdash.ui.components.PrivacyIndicator
import de.heimdash.data.PrivacySensor
import de.heimdash.data.PrivacyState
import de.heimdash.ui.settings.AppPicker
import de.heimdash.ui.settings.SettingsApp
import de.heimdash.data.AppUpdate
import de.heimdash.ui.settings.SetupPrefs
import de.heimdash.ui.launcher.CoachMarks
import de.heimdash.ui.settings.SetupScreen
import kotlinx.coroutines.launch
import androidx.compose.runtime.key
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.Velocity
import de.heimdash.data.FaceConfig
import de.heimdash.data.FaceStore
import de.heimdash.ui.calendar.CalendarApp
import de.heimdash.ui.cameras.CameraBrowser
import de.heimdash.ui.cameras.LocalCamerasLive
import de.heimdash.ui.faces.AddFaceSheet
import de.heimdash.ui.faces.FaceContent
import de.heimdash.ui.faces.FaceEditor
import de.heimdash.ui.faces.FaceGalleryControls
import de.heimdash.ui.faces.isLight
import de.heimdash.ui.music.MusicApp
import de.heimdash.ui.faces.PresenceBadge
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs

/** Ohne Berührung: nach dieser Zeit schließen Apps und Panels, die Faces kommen zurück. */
private const val ReturnAfterMs = 120_000L
/** So lange bleibt eine App, die zu einer Sprachantwort aufging, ohne Bedienung offen. */
private const val VoiceAppCloseMs = 120_000L
/** So lange nach der letzten Berührung gilt eine offene App als „in Benutzung“ und wird nicht verdeckt. */
private const val BusyWithAppMs = 30_000L
/** Mikrofon und Kamera starten erst kurz nach dem Fortsetzen, damit die Rückkehr-Animation nicht ruckelt. */
private const val ResumeMediaDelayMs = 400L

/** Leichter Versatz im abgedunkelten Zustand, jede Minute ein Schritt, damit keine Pixel dauerhaft gleich leuchten. */
private val BurnInShift = listOf(0 to 0, 3 to 2, 0 to 4, -3 to 2)

/**
 * Nachtmodus gegen Einbrennen: Farben werden über [dim] (0..1) entsättigt und abgedunkelt,
 * wie bei HouseView, wo die Uhr nach einer Minute zu weichem Grau auf Schwarz wechselt.
 */
private fun nightFilter(dim: Float): androidx.compose.ui.graphics.RenderEffect {
    val matrix = android.graphics.ColorMatrix().apply {
        setSaturation(1f - dim)
        val k = 1f - 0.6f * dim
        postConcat(android.graphics.ColorMatrix().apply { setScale(k, k, k, 1f) })
    }
    return android.graphics.RenderEffect
        .createColorFilterEffect(android.graphics.ColorMatrixColorFilter(matrix))
        .asComposeRenderEffect()
}

/** Woher der Startbildschirm kommt: von unten hochgewischt oder seitlich hinter dem letzten Face. */
private enum class Axis { Vertical, Horizontal }

private enum class TopPanel { Voice, Controls }

/** So lange nach dem Loslassen bekommen Gesten Zeit, ihr Ziel selbst anzusteuern, bevor das Sicherheitsnetz nachhilft. */
private const val SettleCheckMs = 80L

/** Ab diesem Tempo (px/s) zählt ein Wisch als Flick in seine Richtung, egal wie kurz er war. */
private const val FlingVelocity = 300f

/** Bis dahin ist die Öffnen-Animation einer App sicher vorbei; danach verdeckt sie alles darunter. */
private const val AppSettleMs = 700L

/** Fingerstrecke (Anteil der Höhe), die beim Hochziehen einer App einer Einheit von appDismiss entspricht. */
private const val DismissTravel = 0.4f
/** Bis zu dieser Strecke (in Einheiten von appDismiss) ist die Übersicht hinter einer weggezogenen App wieder scharf. */
private const val HomeRevealTravel = 0.9f
/** Dasselbe beim Herunterziehen von oben, als Anteil der Fensterhöhe. */
private const val HomePullRevealTravel = 0.6f

/** Randzone, in der Wischgesten vom oberen oder unteren Rand beginnen. */
private val EdgeZone = 56.dp

/** So weit unten parkt der geschlossene Startbildschirm, außerhalb jedes Bildschirms. */
private const val ParkedOffset = 100_000

/**
 * Höhe der rechten oberen Ecke, aus der das Kontrollzentrum kommt. Die Geste beginnt auch direkt an der Kante; blendet
 * Android dabei kurz seine Leisten ein, nimmt HeimDash sie gleich wieder weg (siehe MainActivity).
 */
private val ControlsCorner = 220.dp

/**
 * Oberste Ebene nach dem Vorbild von HomeView:
 * - Faces links/rechts wischen, über das letzte Face hinaus folgt der Startbildschirm
 * - nach oben wischen öffnet den Startbildschirm, in einer App führt Wischen vom unteren Rand zurück
 * - von oben herunterziehen öffnet die Sprachsteuerung, von der rechten oberen Ecke das Kontrollzentrum
 * - langer Druck auf ein Face öffnet die Face-Auswahl
 * Alle Übergänge folgen direkt dem Finger.
 */
@Composable
fun HeimDashApp(homePresses: Int = 0) {
    CompositionLocalProvider(LocalReducedMotion provides rememberReducedMotion()) { HeimDashContent(homePresses) }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun HeimDashContent(homePresses: Int) {
    val home = remember { HomeState() }
    // Mit gespeichertem Zugang füllt Home Assistant das Zuhause, sonst bleibt die Demo.
    DisposableEffect(home) {
        HomeAssistant.attach(home)
        onDispose { HomeAssistant.detach(home) }
    }
    val nativeApps = rememberNativeApps()
    val widgets = rememberHostedWidgets()
    var pickingApps by remember { mutableStateOf(false) }
    val appContext = LocalContext.current.applicationContext
    // Beim allerersten Start: alle Freigaben auf einmal, danach fragt nichts mehr nach.
    var showSetup by remember { mutableStateOf(!SetupPrefs.isDone(appContext)) }
    // Face-Editor, Auswahl zum Hinzufügen und Kamera-Vollansicht liegen ebenfalls über allem.
    var customizing by remember { mutableStateOf<FaceConfig?>(null) }
    var addingFace by remember { mutableStateOf(false) }
    var cameraId by remember { mutableStateOf<String?>(null) }
    // Als State, damit Gesten mit festem Schlüssel immer den aktuellen Wert lesen.
    val overlayOpen by remember { derivedStateOf { pickingApps || showSetup || customizing != null || addingFace || cameraId != null } }
    // Nach der allerersten Einrichtung einmal die wichtigsten Gesten zeigen.
    var coaching by remember { mutableStateOf(false) }
    fun closeSetup() {
        SetupPrefs.markDone(appContext)
        showSetup = false
        coaching = !SetupPrefs.isCoached(appContext)
    }
    val reducedMotion = LocalReducedMotion.current
    val backdrop = rememberBackdrop()
    // Gewählter Hintergrund aus den Einstellungen; ein Wechsel rechnet Hintergrund und Unschärfe neu (BackdropHost).
    remember { WallpaperChoice.load(appContext) }
    // Hell und dunkel: Nacht nach Sonnenauf- und -untergang aus dem Wetter, jede Minute geprüft.
    val wallClock by rememberNow()
    LaunchedEffect(wallClock) { WallpaperChoice.isNight = WeatherService.current(wallClock).night }
    LaunchedEffect(WallpaperChoice.kind, WallpaperChoice.dimmed) {
        backdrop.kind = WallpaperChoice.kind
        backdrop.dimmed = WallpaperChoice.dimmed
    }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    // Die KI öffnet Apps über diesen Wunsch; ausgeführt weiter unten, wo `open` bekannt ist.
    var appFromAssistant by remember { mutableStateOf<AssistantAppRequest?>(null) }
    fun showBehindVoice(app: AppId?) {
        app?.let { appFromAssistant = AssistantAppRequest(it, behindAnswer = true) }
    }
    remember {
        de.heimdash.data.recipes.RecipeImages.init(appContext)
        de.heimdash.data.recipes.RecipeHub.init(
            appContext, home.timers,
            de.heimdash.data.recipes.VisionReader(
                openAiKey = { AiPrefs.openAiKey(appContext) },
                anthropicKey = { AiPrefs.key(appContext) },
                anthropicModel = { AiPrefs.model(appContext).takeIf { !it.isOpenAi && !it.isLocal }?.id ?: de.heimdash.assistant.ai.AiModel.Haiku.id },
                openAiModel = de.heimdash.assistant.ai.AiModel.OpenAi.id,
            ),
        )
    }
    val assistant = remember {
        AssistantMusic.init(appContext)
        AssistantCoordinator(
            home,
            SherpaSpeechToText.of(appContext),
            scope,
            hereRoomId = { VoicePrefs.hereRoom(appContext) },
            output = AndroidVoiceOutput(
                appContext, mode = { VoicePrefs.feedback(appContext) }, voiceName = { VoicePrefs.voice(appContext) }, startTone = { VoicePrefs.startTone(appContext) },
                natural = { attributes ->
                    NaturalVoice({ VoicePrefs.tts(appContext) }, PiperTts.of(appContext), attributes)
                },
                tempo = { VoicePrefs.tts(appContext).tempo },
            ),
            identify = { PersonIdentity.resolve(appContext) },
            onExecuted = { command -> showBehindVoice(de.heimdash.assistant.AnswerApps.forCommand(command)?.appId()) },
            onAnswerApp = { app -> showBehindVoice(app.prepare()) },
            local = { text -> de.heimdash.data.recipes.RecipeVoice.handle(text) },
            weather = { WeatherService.current(LocalDateTime.now()) },
            music = AssistantMusic,
            ai = { who ->
                AiPrefs.provider(appContext)?.let { provider ->
                    val model = AiPrefs.model(appContext)
                    AiAssistant(
                        provider,
                        toolbox = AiToolbox(
                            home,
                            hereRoomId = { VoicePrefs.hereRoom(appContext) },
                            weather = { place -> if (place == null) WeatherService.current(LocalDateTime.now()).also { WeatherService.endVisit() } else WeatherService.lookup(place) },
                            music = AssistantMusic,
                            extra = de.heimdash.assistant.ai.AssistantExtensions(home,
                                calendar = de.heimdash.assistant.ai.DeviceAssistantCalendar(appContext, (who as? ConversationIdentity.Identified)?.profileId)),
                            apps = AssistantApps.associate { it.name.lowercase() to it.label },
                            openApp = { key -> appFromAssistant = AssistantApps.firstOrNull { it.name.lowercase() == key }?.let { AssistantAppRequest(it) } },
                            showApp = { key -> showBehindVoice(de.heimdash.assistant.AnswerApp.of(key)?.prepare() ?: AssistantApps.firstOrNull { it.name.lowercase() == key }) },
                            recipes = de.heimdash.assistant.ai.RecipeTools(),
                        ),
                        speaker = { (who as? ConversationIdentity.Identified)?.let { ProfileStore.of(appContext).byId(it.profileId)?.displayName } },
                        onUsage = { AiPrefs.record(appContext, model, it) },
                        webSearch = AiPrefs.webSearch(appContext),
                        extraContext = { de.heimdash.data.recipes.RecipeHub.contextLine() },
                    )
                }
            },
        )
    }
    val faceStore = remember { FaceStore(appContext) }
    val faces = faceStore.faces
    var editingFaces by remember { mutableStateOf(false) }
    // Beim Bearbeiten steht am Ende eine Karte „Neu“ zum Hinzufügen, wie bei der Apple Watch.
    val pager = rememberPagerState { faces.size + if (editingFaces) 1 else 0 }
    // Etwas straffer als StiffnessMediumLow: Startbildschirm und Panels rasten zügig ein, ohne nachzuschwingen.
    val settleSpec = spring<Float>(dampingRatio = 0.86f, stiffness = 600f)

    val launcher = remember { Animatable(0f) }
    var launcherAxis by remember { mutableStateOf(Axis.Vertical) }
    var openApp by remember { mutableStateOf<AppId?>(null) }
    // Strecke, um die eine App beim Wisch von unten hochgezogen ist, in Anteilen von [DismissTravel] der Höhe; ohne Anschlag.
    val appDismiss = remember { Animatable(0f) }
    // Per Wisch geschlossen: Die App fliegt weg statt über die geteilten Grenzen zurück ins Icon.
    var flyAway by remember { mutableStateOf(false) }
    // Beim Öffnen fährt die App von unten herein, gespiegelt zum Herunterziehen: 1 = ganz unten, 0 = an ihrem Platz.
    // Nur eine Verschiebung der fertigen Ebene, kein neues Anordnen.
    val appEnter = remember { Animatable(0f) }
    val launcherFrame = remember { GlassFrame() }
    // Ist eine App ganz geöffnet und liegt still, verdeckt sie Faces und Startbildschirm vollständig. Die bleiben dann
    // mit Deckkraft 0 im Baum: Der Grafikchip überspringt sie, ihre fertig aufgezeichneten Ebenen bleiben aber erhalten.
    // Gar nicht zu zeichnen verwarf diese Ebenen; beim Wegziehen der App war dahinter dann erst einmal alles schwarz.
    var appSettled by remember { mutableStateOf(false) }
    LaunchedEffect(openApp) {
        appSettled = false
        if (openApp != null) {
            delay(AppSettleMs)
            appSettled = true
        }
    }
    // Wie weit die offene App von oben heruntergezogen ist (Anteil der Höhe).
    var appPull by remember { mutableFloatStateOf(0f) }
    val appCovers by remember {
        derivedStateOf { appSettled && openApp != null && appDismiss.value == 0f && appPull == 0f && appEnter.value == 0f && launcher.value > 0.999f }
    }
    // Die Faces-Ebene malt den Bildschirm mit dem Hintergrund deckend, außer eine offene App verdeckt sie ganz (dann
    // ist sie unsichtbar). Solange sie deckt, braucht MainActivity keine Grundfarbe darunter.
    // Das Ruhefoto deckt gerade alles ab (gesetzt vom Foto selbst, siehe AmbientPhotoView unten).
    var ambientCovers by remember { mutableStateOf(false) }
    val screenCovered = backdrop.sharp != null && backdrop.blurred != null && !appCovers
    SideEffect { WindowCover.opaque = screenCovered }
    DisposableEffect(Unit) { onDispose { WindowCover.opaque = false } }
    // Unschärfe hinter einer weggezogenen App, ohne sie je Frame zu rechnen: Steht eine App still, wird die App-Übersicht
    // einmal abgezeichnet und einmal weichgezeichnet. Beim Wegziehen werden nur diese zwei fertigen Bilder von
    // unscharf nach scharf überblendet, erst danach erscheint die echte Übersicht. Skalieren oder eine Live-Unschärfe
    // der Übersicht ließen dagegen die Glasränder je Frame neu rendern (auf dem Tablet ~1 fps).
    val gridLayer = rememberGraphicsLayer()
    var gridShot by remember { mutableStateOf<Pair<ImageBitmap, ImageBitmap>?>(null) }
    var revealFromApp by remember { mutableStateOf(false) }
    // 0 = Übersicht noch ganz unscharf, 1 = scharf (echte Übersicht).
    val homeReveal by remember {
        derivedStateOf {
            if (!revealFromApp) 1f
            else maxOf(appDismiss.value / HomeRevealTravel, appPull / HomePullRevealTravel).coerceIn(0f, 1f)
        }
    }
    val showGridShot by remember { derivedStateOf { gridShot != null && homeReveal < 1f && !appCovers } }
    val panel = remember { Animatable(0f) }
    var panelKind by remember { mutableStateOf(TopPanel.Controls) }
    var activeEdge by remember { mutableStateOf(Edge.Top) }
    // Strecke des Wischs von unten auf dem Startbildschirm
    var bottomTravel by remember { mutableFloatStateOf(0f) }
    var rootWidth by remember { mutableFloatStateOf(1f) }
    var rootHeight by remember { mutableFloatStateOf(1f) }
    val controlsCornerPx = with(LocalDensity.current) { ControlsCorner.toPx() }
    // Aus der rechten oberen Ecke kommt das Kontrollzentrum, sonst die Sprachsteuerung.
    // Ist die Sprachsteuerung aus, kommt von oben immer das Kontrollzentrum.
    fun topPanelAt(start: Offset) =
        if (VoicePrefs.mode(appContext) == VoiceMode.Off || (start.x > rootWidth * 0.66f && start.y < controlsCornerPx)) TopPanel.Controls
        else TopPanel.Voice

    // Vollbild-Regler (Halten auf Licht oder Rollladen) und Türklingel
    var levelId by remember { mutableStateOf<String?>(null) }
    var ringing by remember { mutableStateOf(false) }
    var lastTouch by remember { mutableLongStateOf(0L) }
    var dimmed by remember { mutableStateOf(false) }
    // Ruhezustand aus den Einstellungen; im Nacht-Fenster wird statt abgedunkelt ganz schwarz.
    remember(appContext) { DisplayRest.apply { load(appContext) } }
    val restNow by rememberNow()
    val black = dimmed && DisplayRest.settings.isNight(restNow.toLocalTime())

    val launcherVisible by remember { derivedStateOf { launcher.value > 0.001f } }
    // Siehe Startbildschirm unten: wird einmal vorab aufgebaut, damit das erste Hochwischen sofort reagiert.
    var launcherWarm by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(4_000)
        launcherWarm = true
    }
    // Ob das App-Raster gerade scrollt; nur in der Ebene des Startbildschirms gelesen, komponiert also nichts neu.
    var gridScrolling by remember { mutableStateOf(false) }
    val onHomeScreen by remember { derivedStateOf { launcher.value > 0.999f && openApp == null } }
    val panelVisible by remember { derivedStateOf { panel.value > 0.001f } }
    // Steht die Antwort in der Sprachblase, gehören Berührungen außerhalb der Blase wieder der App darunter: lesen,
    // scrollen, tippen, ohne die Blase erst wegzutippen. Sie schließt sich dabei, sobald fertig gesprochen ist.
    val voiceResting by remember {
        derivedStateOf {
            panelKind == TopPanel.Voice && assistant.state.let {
                it is AssistantState.Answer || it is AssistantState.Done || it is AssistantState.Failed || it is AssistantState.NotUnderstood
            }
        }
    }
    val edit by animateFloatAsState(if (editingFaces) 1f else 0f, spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow), label = "edit")
    val dim by animateFloatAsState(
        if (dimmed) 1f else 0f,
        if (reducedMotion) snap() else tween(if (dimmed) 2_000 else 300),
        label = "dim",
    )
    val burnInStep by produceState(0, dimmed) {
        value = 0
        while (dimmed) {
            delay(60_000)
            value++
        }
    }
    val timers = home.timers

    fun Animatable<Float, AnimationVector1D>.settle(target: Float, velocity: Float = 0f) {
        scope.launch { animateTo(target, settleSpec, initialVelocity = velocity) }
    }

    // Sicherheitsnetz nach dem Loslassen: Jede Geste setzt ihr Ziel selbst. Wurde sie unterbrochen (Neustart des
    // Gestenerkenners, abgebrochener Fling), bleibt sonst eine Fläche zwischen zwei Zuständen stehen.
    fun settleLeftovers() {
        fun Animatable<Float, AnimationVector1D>.half() = !isRunning && value > 0f && value < 1f
        if (launcher.half()) launcher.settle(if (launcher.value > 0.5f) 1f else 0f)
        if (panel.half()) panel.settle(if (panel.value > 0.5f) 1f else 0f)
        // Nach dem Schließen einer App bleibt appDismiss bewusst stehen: Sie fliegt aus dem verkleinerten Zustand weg.
        if (openApp != null && !appDismiss.isRunning && appDismiss.value > 0f) appDismiss.settle(0f)
    }

    // Die offene App kam als Hintergrund einer Sprachantwort; dann schließt sie sich ohne Bedienung wieder.
    var appBehindVoice by remember { mutableStateOf(false) }
    // Die App, die vor einer Sprachantwort offen war; nach der Antwort-App kehrt HeimDash dorthin zurück.
    var appBeforeVoice by remember { mutableStateOf<AppId?>(null) }
    // Letzte echte Berührung mit dem Finger (lastTouch zählt auch Bewegung vor der Kamera und Sprache).
    var fingerAt by remember { mutableLongStateOf(0L) }
    var appFromFace by remember { mutableStateOf(false) }
    // Ganz geöffnet liegt der unscharfe Hintergrund der Faces-Ebene deckend und deckungsgleich unter der Scheibe des
    // Startbildschirms. Als abgeleiteter Wert, damit die Scheibe nur beim Umschalten neu zeichnet, nicht bei jedem Frame der Geste.
    val gridOverBlur by remember { derivedStateOf { launcher.value >= 0.999f && !(appFromFace && openApp != null) } }
    fun open(app: AppId) {
        appDismiss.snapNow(scope, 0f)
        flyAway = false
        appPull = 0f
        revealFromApp = false
        gridShot = null
        appEnter.snapNow(scope, 1f)
        scope.launch { appEnter.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = 300f)) }
        openApp = app
        appBehindVoice = false
    }

    // Aus einem Face geöffnete Apps schließen direkt zurück zu genau diesem Face.
    fun closeApp() {
        if (appFromFace) {
            // Die App ist beim Herunterziehen bereits aus dem Bild: kein Raster und keine zweite Launcher-Animation.
            launcher.snapNow(scope, 0f)
            appFromFace = false
        }
        // Ohne laufende Geste (Schließen per X): kein Hervortreten, sonst bliebe das unscharfe Bild stehen.
        if (appDismiss.value == 0f && appPull == 0f) revealFromApp = false
        openApp = null
        appBehindVoice = false
        appBeforeVoice = null
    }
    // Antwort-App ohne Bedienung wieder weg: zurück zur App, die davor offen war, sonst schließen.
    fun leaveVoiceApp() {
        val back = appBeforeVoice
        if (back != null && back != openApp) open(back) else closeApp()
        appBeforeVoice = null
    }
    // Eine abgebrochene Geste federt zurück; danach beginnt das nächste Hervortreten wieder von vorn.
    LaunchedEffect(appCovers) { if (appCovers) revealFromApp = false }
    fun openFromFace(app: AppId) {
        open(app)
        appFromFace = true
        launcherAxis = Axis.Vertical
        launcher.settle(1f)
    }
    // Steht eine aus der Übersicht geöffnete App still, die Übersicht einmal abzeichnen und weichzeichnen.
    LaunchedEffect(appSettled) {
        if (!appSettled || openApp == null || appFromFace) return@LaunchedEffect
        val sharp = runCatching { gridLayer.toImageBitmap() }.getOrNull() ?: return@LaunchedEffect
        val soft = withContext(Dispatchers.Default) {
            runCatching { WallpaperRenderer.blurredLayer(sharp.asAndroidBitmap(), scale = 10, radius = 5).also { it.prepareToDraw() } }.getOrNull()
        } ?: return@LaunchedEffect
        gridShot = sharp to soft.asImageBitmap()
    }
    // Von der KI gewünscht: wie aus einem Face öffnen, wenn der Startbildschirm gerade nicht zu sehen ist. Eine App
    // zur Antwort ersetzt keine App, die man selbst geöffnet hat.
    LaunchedEffect(appFromAssistant) {
        appFromAssistant?.let { request ->
            val current = openApp
            when {
                // Im schwarzen Nacht-Fenster bleibt es dunkel; die Karte in der Blase holt die App bei Bedarf.
                request.behindAnswer && black -> Unit
                current == request.app -> if (!request.behindAnswer) appBehindVoice = false
                // Eine selbst geöffnete App, mit der gerade jemand arbeitet, bleibt vorn. Ruht sie seit einer Weile
                // (z. B. Rezept beim Kochen), zeigt HeimDash die Antwort-App und kehrt danach zu ihr zurück.
                request.behindAnswer && current != null && !appBehindVoice && SystemClock.uptimeMillis() - fingerAt < BusyWithAppMs ->
                    if (request.app == AppId.Weather) WeatherService.endVisit()
                request.behindAnswer && current != null && !appBehindVoice -> {
                    open(request.app)
                    appBehindVoice = true
                    appBeforeVoice = current
                }
                else -> {
                    if (launcher.value > 0.999f) open(request.app) else openFromFace(request.app)
                    appBehindVoice = request.behindAnswer
                }
            }
            appFromAssistant = null
        }
    }
    // Erst zählen, wenn die Sprachblase zu ist und niemand mehr spricht; jede Berührung fängt von vorn an.
    LaunchedEffect(appBehindVoice, openApp, lastTouch, assistant.active, panelVisible) {
        if (appBehindVoice && openApp != null && !assistant.active && !panelVisible) {
            delay(VoiceAppCloseMs)
            leaveVoiceApp()
        }
    }
    LaunchedEffect(openApp) {
        if (openApp != AppId.Weather) WeatherService.endVisit()
        if (openApp == null) appBehindVoice = false
    }

    // Auf der ersten Seite des Startbildschirms nach unten ziehen schließt ihn, dem Finger folgend.
    val launcherPull = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Schon halb zugezogen und der Finger geht wieder hoch: erst den Startbildschirm zurückholen.
                if (source != NestedScrollSource.UserInput || available.y >= 0f || launcher.value >= 1f) return Offset.Zero
                launcher.snapNow(scope, (launcher.value - available.y / (rootHeight * 0.6f)).coerceIn(0f, 1f))
                return Offset(0f, available.y)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                launcherAxis = Axis.Vertical
                launcher.snapNow(scope, (launcher.value - available.y / (rootHeight * 0.6f)).coerceIn(0f, 1f))
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (launcher.value >= 1f) return Velocity.Zero
                val vy = available.y
                val target = when {
                    vy > FlingVelocity -> 0f
                    vy < -FlingVelocity -> 1f
                    else -> if (launcher.value > 0.5f) 1f else 0f
                }
                // Im eigenen Scope, nicht im Fling des Rasters: Den bricht schon die nächste Berührung ab, und der
                // Startbildschirm blieb dann halb geschlossen stehen.
                launcher.settle(target, -vy / (rootHeight * 0.6f))
                return available
            }
        }
    }

    // Wakeword: hört nur, solange HeimDash sichtbar ist (auch abgedunkelt) und der Assistent nicht selbst zuhört.
    val wake = remember { WakeWordEngine(appContext) }
    DisposableEffect(wake) { onDispose { wake.release() } }
    // Schon beim Pausieren freigeben (Übersichts-Geste, Benachrichtigungen): onStop käme erst nach der Animation.
    // Das Starten kommt kurz verzögert, damit es die Rückkehr-Animation nicht stört. Nach den Android-Einstellungen
    // prüft setVisible die Mikrofonfreigabe mit.
    LifecycleResumeEffect(wake) {
        val start = scope.launch {
            delay(ResumeMediaDelayMs)
            wake.setVisible(true)
        }
        onPauseOrDispose {
            start.cancel()
            wake.setVisible(false)
        }
    }
    LaunchedEffect(wake, assistant) { snapshotFlow { assistant.active || HaSatellite.busy }.collect(wake::setAssistantBusy) }
    // Gegensprechen nimmt über den einen Wakeword-Recorder auf, statt ein zweites Mikrofon zu öffnen.
    LaunchedEffect(wake) { de.heimdash.intercom.Intercom.capture = wake::capture }
    // Wakeword in Home Assistant: hört erst, sobald die Verbindung steht.
    LaunchedEffect(wake) { snapshotFlow { de.heimdash.data.HomeAssistant.status }.collect { wake.refresh() } }
    // Für /info im Entwickler-Log: die Einstellungen, nach denen man bei Fehlern als Erstes fragt.
    LaunchedEffect(wake) {
        de.heimdash.data.DevLog.extraInfo = {
            val w = wake.settings
            val speech = VoicePrefs.speech(appContext)
            mapOf(
                "wakeword" to if (w.enabled) "${w.label} · ${w.sensitivity.label}" else tr(R.string.cmn_off_lc),
                "wakeListening" to wake.listening.toString(),
                "voiceMode" to VoicePrefs.mode(appContext).name,
                "speech" to speech.model.label,
                "tts" to VoicePrefs.tts(appContext).piper.name,
                "homeAssistant" to de.heimdash.data.HomeAssistant.status.name,
            )
        }
    }
    // HeimDash-Erkennung: Modell schon beim Start laden, damit das erste Wakeword nicht darauf wartet.
    LaunchedEffect(Unit) {
        if (VoicePrefs.mode(appContext) == VoiceMode.Local) {
            SherpaSpeechToText.of(appContext).prepare()
            PiperTts.of(appContext).prepare()
        }
    }
    // Sprechererkennung: bekommt die Wakeword-Äußerung aus dem Ringpuffer, kein eigener Recorder.
    LaunchedEffect(wake) { wake.onWakeAudio = SpeakerIdentity.of(appContext)::onWakeAudio }
    // Erkanntes Wort: sofort zuhören, mit dem Audio ab dem Treffer, und parallel das Overlay öffnen. Dessen eigener
    // Start ändert am laufenden Zuhören nichts.
    wake.onWake = { feed ->
        lastTouch = SystemClock.uptimeMillis()
        if (HaSatellite.enabled) {
            // Als Sprachsatellit führt Home Assistant das Gespräch; die Blase öffnet der Host unten.
            HaSatellite.onWake(feed, wake.lastPhrase)
        } else {
            assistant.startFromWake(feed, wake.lastPhrase)
            if (panelKind != TopPanel.Voice || panel.value < 0.999f) {
                panelKind = TopPanel.Voice
                panel.settle(1f)
            }
        }
    }
    // Sprachsatellit für Home Assistant (ESPHome-Protokoll): Gespräche und Durchsagen erscheinen in der Sprachblase.
    LaunchedEffect(Unit) { HaSatellite.init(appContext, de.heimdash.BuildConfig.VERSION_NAME) }
    // Nur noch Satellit: Auch das Herunterziehen der Sprachblase hört über Home Assistant zu.
    LaunchedEffect(assistant) { snapshotFlow { HaSatellite.enabled }.collect { on -> assistant.external = if (on) HaSatellite::listen else null } }
    HaSatellite.host = SatelliteHost { feed, block ->
        lastTouch = SystemClock.uptimeMillis()
        assistant.runExternal(feed, block)
        if (panelKind != TopPanel.Voice || panel.value < 0.999f) {
            panelKind = TopPanel.Voice
            panel.settle(1f)
        }
    }
    LaunchedEffect(wake) {
        HaSatellite.wakeWords = {
            MicroWakeWord.entries.map { it.satelliteId to it.label } to wake.settings.microWord.satelliteId
        }
        HaSatellite.onSelectWakeWord = { id ->
            MicroWakeWord.entries.firstOrNull { it.satelliteId == id }?.let { word ->
                scope.launch { if (wake.settings.microWord != word) wake.update(wake.settings.copy(microWord = word)) }
            }
        }
    }

    // Rezepte-App: Knöpfe fragen die KI wie per Sprache, und die KI öffnet die App, wenn sie etwas zeigt.
    de.heimdash.data.recipes.RecipeHub.open = { appFromAssistant = AssistantAppRequest(AppId.Recipes) }
    // Karte in der Sprachblase angetippt: die App zur Antwort nach vorn, sie schließt sich dann nicht mehr von selbst.
    de.heimdash.assistant.ai.AnswerCardActions.openApp = { app -> appFromAssistant = AssistantAppRequest(app.prepare()) }
    // Ein Rezept aus der Antwort liegt hinter der Blase; die Rezept-Karte darin holt es nach vorn.
    de.heimdash.data.recipes.RecipeHub.peek = { showBehindVoice(AppId.Recipes) }
    // Laufender Kochschritt als Pille oben, solange man nicht im Kochmodus ist.
    // Dazu der Saugroboter, solange er reinigt; aufgeklappt mit Pause/Fortsetzen und „Zur Station“, und ein Paket,
    // solange es zugestellt wird.
    de.heimdash.data.LiveActivities.local = { now ->
        listOfNotNull(de.heimdash.data.recipes.RecipeHub.liveActivity(now), de.heimdash.data.Parcels.liveActivity(now), de.heimdash.data.Car.liveActivity(now)) +
            de.heimdash.data.VacuumLive.activities(home.devices) +
            listOfNotNull(de.heimdash.data.WasherLive.activity(now))
    }
    // „Paket kommt“ öffnet beim Antippen die Pakete-App.
    de.heimdash.data.LiveLinks.opener = { id ->
        if (id == de.heimdash.data.ParcelLiveId) {
            openFromFace(AppId.Parcels)
            true
        } else if (id == de.heimdash.data.CarLiveId) {
            openFromFace(AppId.Car)
            true
        } else false
    }
    de.heimdash.data.VacuumLive.command = { id, command ->
        scope.launch { runCatching { home.vacuumCommand(id, command) } }
    }
    // „Frage stellen“ in der Rezepte-App: Sprachblase öffnen und zuhören, wie beim Herunterziehen.
    de.heimdash.data.recipes.RecipeHub.listen = {
        lastTouch = SystemClock.uptimeMillis()
        if (panelKind != TopPanel.Voice || panel.value < 0.999f) {
            panelKind = TopPanel.Voice
            panel.settle(1f)
        } else assistant.start(
            androidx.core.content.ContextCompat.checkSelfPermission(appContext, android.Manifest.permission.RECORD_AUDIO) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED,
        )
    }
    de.heimdash.data.recipes.RecipeHub.askQuiet = { text ->
        lastTouch = SystemClock.uptimeMillis()
        assistant.askText(text)
    }
    // Antworten der KI, während ein Rezept offen ist, erscheinen dort als Zwischenfragen.
    LaunchedEffect(assistant) {
        snapshotFlow { assistant.state }.collect { s ->
            val hub = de.heimdash.data.recipes.RecipeHub
            when (s) {
                // Die Antwort, die das Rezept erst geöffnet hat („Hier ist …“), ist keine Frage zum Rezept.
                is AssistantState.Answer -> if (s.cards.none { it is de.heimdash.assistant.ai.AnswerCard.Recipe }) {
                    hub.noteAnswer(s.transcript, s.text, s.finished, failed = false, fromAi = true)
                }
                is AssistantState.Done -> hub.noteAnswer(s.transcript, s.text, finished = true, failed = false, fromAi = false)
                is AssistantState.Failed -> hub.noteAnswer(s.transcript.orEmpty(), s.text, finished = true, failed = true, fromAi = false)
                is AssistantState.NotUnderstood -> hub.noteAnswer(s.transcript, tr(R.string.app_not_understood), finished = true, failed = true, fromAi = false)
                else -> Unit
            }
        }
    }
    de.heimdash.data.recipes.RecipeHub.ask = { text ->
        lastTouch = SystemClock.uptimeMillis()
        assistant.askText(text)
        if (panelKind != TopPanel.Voice || panel.value < 0.999f) {
            panelKind = TopPanel.Voice
            panel.settle(1f)
        }
    }
    // Laufende Kochschritte gelten auch bei geschlossener App als fertig, sobald ihr Timer gestoppt ist.
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000)
            de.heimdash.data.recipes.RecipeHub.tick()
        }
    }

    // Gesichtserkennung: Kamera nur, solange HeimDash sichtbar ist; abgedunkelt pausiert sie nach einer Weile.
    val identity = remember { FaceIdentity.of(appContext) }
    LaunchedEffect(Unit) { PrivacyState.watch(appContext) }
    LifecycleResumeEffect(identity) {
        val start = scope.launch {
            delay(ResumeMediaDelayMs)
            identity.setVisible(true)
        }
        onPauseOrDispose {
            start.cancel()
            identity.setVisible(false)
        }
    }
    LaunchedEffect(identity) { snapshotFlow { dimmed }.collect(identity::setDimmed) }

    // Ruhe: erst zurück zu den Faces, dann abdunkeln. Jede Berührung und jede Bewegung vor der Kamera startet die
    // Zählung neu.
    LaunchedEffect(DisplayRest.motionAt) { if (DisplayRest.motionAt > 0L) lastTouch = DisplayRest.motionAt }
    LaunchedEffect(lastTouch, DisplayRest.settings) {
        dimmed = false
        identity.nudge()
        if (openApp != null || launcherVisible || panelVisible || editingFaces || levelId != null || overlayOpen) {
            delay(ReturnAfterMs)
            panel.settle(0f)
            customizing = null
            addingFace = false
            cameraId = null
            editingFaces = false
            levelId = null
            // Eine selbst geöffnete App bleibt offen; nur Apps zu einer Sprachantwort und der Startbildschirm gehen zu.
            if (appBehindVoice && appBeforeVoice != null) leaveVoiceApp()
            else if (openApp == null || appBehindVoice) {
                closeApp()
                launcher.settle(0f)
            }
        }
        // „Nie“ abdunkeln gilt nur außerhalb des Nacht-Fensters; dort wird nach einer Minute schwarz.
        val rest = DisplayRest.settings
        delay(rest.dimAfterMin.coerceAtLeast(1) * 60_000L)
        while (rest.dimAfterMin == 0 && !rest.isNight(LocalTime.now())) delay(30_000)
        // Beim Kochen bleibt die Anzeige hell, auch wenn niemand mit nassen Händen tippt.
        while (openApp == AppId.Recipes && de.heimdash.data.recipes.RecipeHub.session != null) delay(15_000)
        // Solange die Kamera jemanden im Raum sieht, bleibt die Anzeige in Farbe.
        while (Proximity.state.nearness != Nearness.Away) delay(5_000)
        if (!ringing) dimmed = true
    }

    // Die Demo-Musik läuft weiter, egal welche Ansicht gerade offen ist.
    LaunchedEffect(home.music.playing) {
        while (home.music.playing) {
            delay(1000)
            home.music.tick()
        }
    }

    // Timer laufen unabhängig von der Anzeige, überstehen Neustarts und klingeln über TimerAlarm.
    DisposableEffect(timers) {
        TimerAlarm.attach(appContext, timers)
        onDispose { TimerAlarm.detach(timers) }
    }
    // Ein abgelaufener Timer weckt die abgedunkelte Anzeige.
    val timerRinging by remember { derivedStateOf { timers.entries.any { it.phase == de.heimdash.data.TimerPhase.Ringing } } }
    LaunchedEffect(timerRinging) {
        if (timerRinging) lastTouch = SystemClock.uptimeMillis()
    }

    // Als Startbildschirm gibt es kein „dahinter“: Zurück auf den Faces bewirkt nichts.
    BackHandler {}

    // Tipp auf die Update-Benachrichtigung: Einstellungen öffnen, dort steht das Update unter „System“.
    LaunchedEffect(AppUpdate.openRequests) {
        if (AppUpdate.openRequests == 0) return@LaunchedEffect
        launcher.settle(1f)
        open(AppId.Settings)
    }

    // Home-Knopf bei geöffnetem HeimDash: alles schließen, zurück zu den Faces.
    LaunchedEffect(homePresses) {
        if (homePresses == 0) return@LaunchedEffect
        // Wie bei Apple: aus einer App erst zum Startbildschirm, von dort zu den Faces.
        val inApp = launcherVisible && (openApp != null || pickingApps)
        pickingApps = false
        customizing = null
        addingFace = false
        cameraId = null
        panel.settle(0f)
        editingFaces = false
        levelId = null
        closeApp()
        if (!inApp) launcher.settle(0f)
    }

    BackHandler(enabled = overlayOpen || ringing || levelId != null || panelVisible || editingFaces || openApp != null || launcherVisible) {
        when {
            // Die Einrichtung endet nur über „Los geht's“; Zurück blättert darin.
            showSetup -> Unit
            pickingApps -> pickingApps = false
            customizing != null -> customizing = null
            addingFace -> addingFace = false
            cameraId != null -> cameraId = null
            ringing -> ringing = false
            levelId != null -> levelId = null
            panelVisible -> panel.settle(0f)
            editingFaces -> editingFaces = false
            openApp != null -> closeApp()
            else -> launcher.settle(0f)
        }
    }

    BackdropHost(
        backdrop,
        // Die Faces-Ebene zeichnet den Hintergrund selbst (mit Nachtfilter); ein zweites Mal darunter kostete nur Füllrate.
        drawSharp = false,
        modifier = Modifier
            .fillMaxSize()
            // Jede Berührung zählt als Aktivität. Im abgedunkelten Zustand weckt die erste Berührung nur auf,
            // damit kein Licht aus Versehen schaltet.
            .pointerInput(Unit) {
                var touching = false
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    lastTouch = down.uptimeMillis
                    fingerAt = down.uptimeMillis
                    de.heimdash.ui.seasonal.SnowSurfaces.poke(down.position, down.uptimeMillis)
                    touching = true
                    if (voiceResting && panelVisible && !assistant.active && down.position.y > VoiceCapsuleArea.bottom) panel.settle(0f)
                    if (dimmed) {
                        down.consume()
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                    } else {
                        // Final-Pass: Die Gesten darunter haben das Loslassen schon ausgewertet.
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Final)
                        } while (event.changes.any { it.pressed })
                    }
                    touching = false
                    scope.launch {
                        delay(SettleCheckMs)
                        if (!touching) settleLeftovers()
                    }
                }
            }
            .onSizeChanged {
                rootWidth = it.width.toFloat().coerceAtLeast(1f)
                rootHeight = it.height.toFloat().coerceAtLeast(1f)
            }
            .edgeSwipe(
                key = Unit,
                zone = EdgeZone,
                accept = { edge, start ->
                    when {
                        editingFaces || panelVisible || levelId != null || ringing || overlayOpen -> false
                        // Bei geöffneter App gehört der obere Rand der Fenster-Schließgeste.
                        edge == Edge.Top && openApp != null -> false
                        edge == Edge.Top -> {
                            panelKind = topPanelAt(start)
                            activeEdge = Edge.Top
                            true
                        }
                        openApp != null -> {
                            activeEdge = Edge.Bottom
                            if (appCovers) revealFromApp = true
                            true
                        }
                        // Vom Startbildschirm wie die Home-Geste zurück zu den Faces; im Kiosk fehlt die Systemgeste.
                        launcherVisible -> {
                            activeEdge = Edge.Bottom
                            bottomTravel = 0f
                            true
                        }
                        else -> false
                    }
                },
                onDrag = { dy ->
                    if (activeEdge == Edge.Top) {
                        panel.snapNow(scope, (panel.value + dy / (rootHeight * 0.45f)).coerceIn(0f, 1f))
                    } else if (openApp != null) {
                        // Ohne Anschlag: Das verkleinerte Fenster folgt dem Finger frei.
                        appDismiss.snapNow(scope, (appDismiss.value - dy / (rootHeight * DismissTravel)).coerceAtLeast(0f))
                    } else {
                        bottomTravel -= dy
                    }
                },
                onEnd = { vy ->
                    if (activeEdge == Edge.Top) {
                        val target = when {
                            vy > 600f -> 1f
                            vy < -600f -> 0f
                            else -> if (panel.value > 0.4f) 1f else 0f
                        }
                        panel.settle(target, vy / (rootHeight * 0.45f))
                    } else if (openApp == null) {
                        if (vy < -600f || bottomTravel > rootHeight * 0.08f) launcher.settle(0f)
                    } else if (vy < -600f || (vy < 600f && appDismiss.value > 0.3f)) {
                        // Wie bei iOS: Mit dem Schwung des Fingers weiter nach oben und hinten, dabei blendet sie aus.
                        flyAway = true
                        closeApp()
                        scope.launch {
                            appDismiss.animateTo(
                                appDismiss.value + 1.6f,
                                spring(stiffness = Spring.StiffnessLow),
                                initialVelocity = (-vy / (rootHeight * DismissTravel)).coerceAtLeast(2f),
                            )
                        }
                    } else {
                        appDismiss.settle(0f, -vy / (rootHeight * DismissTravel))
                    }
                },
            )
            // Ohne Schlüssel: Ein Neustart mitten in der Geste ließe Startbildschirm oder Panel halb offen stehen.
            // Ob die Geste gilt, entscheidet sich deshalb erst beim Start.
            .pointerInput(Unit) {
                val tracker = VelocityTracker()
                // Auf den Faces nach unten gewischt: Sprach-Overlay bzw. aus der rechten oberen Ecke das
                // Kontrollzentrum statt Startbildschirm. Entschieden beim ersten Schritt.
                var voice: Boolean? = null
                var tracking = false
                var start = Offset.Zero
                detectVerticalDragGestures(
                    onDragStart = {
                        tracker.resetTracking()
                        voice = null
                        start = it
                        tracking = openApp == null && !editingFaces && levelId == null && !ringing && !overlayOpen &&
                            !panelVisible
                    },
                    onVerticalDrag = { change, dy ->
                        if (!tracking) return@detectVerticalDragGestures
                        // Ein kurzer Flick liefert nach der Touch-Schwelle nur wenige Punkte; ohne den Punkt davor
                        // und die Zwischenpunkte unterschätzt der Tracker das Tempo, und die Geste verpufft.
                        if (voice == null) tracker.addPosition(change.previousUptimeMillis, change.previousPosition)
                        tracker.addPointerInputChange(change)
                        change.consume()
                        val toVoice = voice ?: (dy > 0f && !launcherVisible).also {
                            voice = it
                            if (it) panelKind = topPanelAt(start) else launcherAxis = Axis.Vertical
                        }
                        if (toVoice) {
                            panel.snapNow(scope, (panel.value + dy / (size.height * 0.45f)).coerceIn(0f, 1f))
                        } else {
                            launcher.snapNow(scope, (launcher.value - dy / (size.height * 0.6f)).coerceIn(0f, 1f))
                        }
                    },
                    onDragEnd = {
                        if (!tracking) return@detectVerticalDragGestures
                        val vy = tracker.calculateVelocity().y
                        if (voice == true) {
                            val target = when {
                                vy > 600f -> 1f
                                vy < -600f -> 0f
                                else -> if (panel.value > 0.4f) 1f else 0f
                            }
                            panel.settle(target, vy / (size.height * 0.45f))
                            return@detectVerticalDragGestures
                        }
                        val target = when {
                            vy < -FlingVelocity -> 1f
                            vy > FlingVelocity -> 0f
                            else -> if (launcher.value > 0.5f) 1f else 0f
                        }
                        launcher.settle(target, -vy / (size.height * 0.6f))
                    },
                    onDragCancel = {
                        if (!tracking) return@detectVerticalDragGestures
                        if (voice == true) panel.settle(if (panel.value > 0.5f) 1f else 0f)
                        else launcher.settle(if (launcher.value > 0.5f) 1f else 0f)
                    },
                )
            }
    ) {
        // Hinter dem Kontrollzentrum wird alles unscharf, wie bei iOS.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val radius = if (panelKind == TopPanel.Controls) panel.value * 40.dp.toPx() else 0f
                    renderEffect = if (radius > 0.5f) BlurEffect(radius, radius, TileMode.Clamp) else null
                    // Liegt die Sprachblase darüber, steht alles hier still: als fertiges Bild zwischenspeichern, statt
                    // bei jedem Bild ihrer Animation alle Kacheln neu zu zeichnen. Das kostete die GPU gut 20 ms pro Bild.
                    compositingStrategy = if (panel.value > 0.001f && panelKind == TopPanel.Voice) CompositingStrategy.Offscreen
                    else CompositingStrategy.Auto
                },
        ) {
            // Hinter dem Startbildschirm gehen die Faces in den vorab unscharf gerechneten Hintergrund über.
            // Eine Live-Unschärfe der Faces wäre bei jedem Frame der Geste und beim Scrollen zu teuer.
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        renderEffect = if (dim > 0.01f && launcher.value < 0.001f) nightFilter(dim) else null
                        alpha = if (appCovers) 0f else 1f
                    }
                    .drawWithContent {
                        // Unter dem Ruhefoto: nur Schwarz statt Hintergrund, Faces und Glas. Schwarz, weil das Foto gegen
                        // Einbrennen leicht wandert und an den Rändern sonst durchschaute, was darunter liegt.
                        if (ambientCovers) {
                            drawRect(Color.Black)
                            return@drawWithContent
                        }
                        val p = if (appFromFace && openApp != null) 0f else launcher.value
                        // Ganz geöffnet verdeckt der Startbildschirm die Faces samt scharfem Hintergrund: dann gar nicht erst zeichnen.
                        if (p < 0.999f) {
                            // Ein Foto-Face malt den ganzen Bildschirm selbst schwarz und mit Foto. Steht es still vorne, liegt
                            // der Hintergrund nur unsichtbar darunter: weglassen, das spart eine Bildschirmfläche GPU pro Frame.
                            // Beim Wischen, Bearbeiten, Abdunkeln (Einbrennschutz verschiebt das Face) oder Hochziehen bleibt er.
                            val photoCovers = p == 0f && !dimmed && edit == 0f && pager.currentPageOffsetFraction == 0f &&
                                faces.getOrNull(pager.currentPage)?.kind == FaceKind.Photos
                            if (!photoCovers) backdrop.sharp?.let { drawImage(it, dstSize = IntSize(size.width.toInt(), size.height.toInt())) }
                            drawContent()
                        }
                        if (p > 0f) {
                            backdrop.blurred?.let { drawImage(it, dstSize = IntSize(size.width.toInt(), size.height.toInt()), alpha = p.coerceAtMost(1f)) }
                            // Nicht abgedunkelt: Um die Glasscheibe des Startbildschirms bleibt der Hintergrund hell wie bei Apple.
                        }
                    }
                    .longPressAnywhere(enabled = !editingFaces && !launcherVisible) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        editingFaces = true
                    },
            ) {
                // Weihnachten: Die fernen Flocken fallen hinter Kacheln und Uhren, die nahen davor (ChristmasLayer).
                de.heimdash.ui.seasonal.ChristmasFacesBackdrop(Modifier.fillMaxSize())
                // Kein Liquid Glass auf den Faces: Die Kacheln nehmen das vorberechnete Milchglas (glass()). Liquid Glass
                // rechnete für jede Kachel Unschärfe und Lichtbrechung als Shader, bei jeder Bewegung neu; auf dem Honor Pad
                // war das der größte GPU-Posten. Das Milchglas zeigt denselben unscharfen Hintergrund, nur ohne Brechung am Rand.
                CompositionLocalProvider(LocalLiquidBackdrop provides null) {
                HorizontalPager(
                    state = pager,
                    userScrollEnabled = !launcherVisible,
                    // Nachbarn bleiben komponiert, damit sie im Bearbeiten-Modus hervorschauen können.
                    beyondViewportPageCount = 1,
                    // Ohne Overscroll: Das Einrasten endet mit Restschwung, den der Pager an den Overscroll-Effekt
                    // weiterreicht. Der schob danach alle Faces noch einmal ~30 px weiter und federte zurück.
                    overscrollEffect = null,
                    // Gegen Einbrennen wandert nur der Inhalt; der Hintergrund bleibt stehen, sonst blitzt
                    // am Rand ein ungefilterter Streifen des Hintergrunds hervor.
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        val (dx, dy) = if (dimmed) BurnInShift[burnInStep % BurnInShift.size] else 0 to 0
                        // Hochwischen zum Startbildschirm: Das Face dahinter weicht angedeutet nach oben zurück und blendet aus.
                        val lift = if (launcherAxis == Axis.Vertical && !(appFromFace && openApp != null)) launcher.value else 0f
                        translationX = dx.dp.toPx()
                        translationY = dy.dp.toPx() - lift * size.height * 0.06f
                        alpha = 1f - lift
                        // Beim Ausblenden als fertiges Bild überblenden: Ohne eigene Ebene rechnete Android alle Kacheln in
                        // jedem Bild in einen bildschirmgroßen Zwischenpuffer neu (gemessen bis 22 ms pro Bild).
                        compositingStrategy = if (lift > 0f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                    },
                ) { page ->
                    Box(Modifier.fillMaxSize()) {
                        val shape = SquircleShape(44.dp)
                        // Beim Bearbeiten rücken die Nachbarn heran und schauen links und rechts hervor.
                        fun Modifier.carousel() = graphicsLayer {
                            val s = 1f - 0.34f * edit
                            val offset = page - pager.currentPage - pager.currentPageOffsetFraction
                            scaleX = s
                            scaleY = s
                            translationX = -offset * size.width * 0.29f * edit
                            alpha = 1f - 0.35f * edit * abs(offset).coerceAtMost(1f)
                            clip = edit > 0f
                            this.shape = shape
                        }
                        if (page >= faces.size) {
                            NewFaceCard(onClick = { addingFace = true }, Modifier.fillMaxSize().carousel())
                            return@Box
                        }
                        Box(
                            Modifier
                                .fillMaxSize()
                                .carousel()
                                .then(if (edit > 0f) Modifier.border(2.dp, Color.White.copy(alpha = 0.5f * edit), shape) else Modifier)
                                .windowInsetsPadding(WindowInsets.safeDrawing),
                        ) {
                            faces.getOrNull(page)?.let { config ->
                                // Kamerabilder laden nur nach, solange dieses Face zu sehen und der Bildschirm nicht abgedunkelt ist.
                                val camerasLive = page == pager.settledPage && !dimmed && !launcherVisible && !overlayOpen && openApp == null
                                // Dauerhafte Animationen (Wetterhimmel, Lüfter, Leuchten) laufen nur im sichtbaren Face. Sonst zeichnet
                                // jedes verdeckte oder benachbarte Face weiter und hält den ganzen Bildschirm im 60-Hz-Takt.
                                val still = reducedMotion || page != pager.settledPage || dimmed || launcherVisible || overlayOpen
                                CompositionLocalProvider(LocalCamerasLive provides camerasLive, LocalReducedMotion provides still) {
                                    FaceContent(config, home, onOpenLevel = { levelId = it }, onOpenCamera = { cameraId = it }, onOpenApp = ::openFromFace, onConfigChange = faceStore::update)
                                }
                            }
                        }
                        if (editingFaces) {
                            // Antippen wählt das Face; Wischen bleibt beim Pager.
                            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { editingFaces = false } })
                        }
                    }
                }
                }
                val now by rememberNow()
                val current = faces.getOrNull(pager.currentPage)
                val dark = current?.isLight(now) == true && !editingFaces
                if (editingFaces) {
                    FaceGalleryControls(
                        config = current,
                        canRemove = faces.size > 1,
                        onCustomize = { current?.let { customizing = it } },
                        onRemove = { current?.let { faceStore.remove(it.id) } },
                        onAdd = { addingFace = true },
                        onDone = { editingFaces = false },
                        modifier = Modifier.graphicsLayer { alpha = edit },
                    )
                }
                // Die Punkte erscheinen nur beim Wischen und Bearbeiten und blenden danach ruhig aus.
                var dotsShown by remember { mutableStateOf(true) }
                LaunchedEffect(pager.currentPage, pager.isScrollInProgress, editingFaces) {
                    dotsShown = true
                    if (!pager.isScrollInProgress && !editingFaces) {
                        delay(1800)
                        dotsShown = false
                    }
                }
                val dotsAlpha by animateFloatAsState(if (dotsShown && faces.size > 1) 1f else 0f, tween(if (dotsShown) 200 else 700), label = "dots")
                PageDots(
                    count = faces.size + if (editingFaces) 1 else 0,
                    current = pager.currentPage,
                    color = if (dark) Color(0xFF1D2B53) else Color.White,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp).graphicsLayer { alpha = dotsAlpha },
                )
                // Von der Kamera erkannt und noch da: kleines Profilbild oben rechts.
                val people = remember { ProfileStore.of(appContext) }
                val seen = identity.present?.takeIf { it == people.active.id && people.source == SignInSource.Face && !dimmed && !editingFaces }
                PresenceBadge(seen?.let(people::byId))
            }

            // Der Startbildschirm wird einmal kurz nach dem Start aufgebaut und bleibt danach bereit, solange er zu ist
            // außerhalb des Bildschirms geparkt (nicht gezeichnet, nicht antippbar). Ihn erst beim Hochwischen
            // aufzubauen kostete auf dem Tablet ein Bild von rund 400 ms, der Startbildschirm erschien spürbar verzögert.
            if (launcherVisible || launcherWarm) {
                Box(
                    Modifier
                        .fillMaxSize()
                        // Liest nur „offen/zu“ (abgeleiteter Zustand), nicht den Fortschritt: sonst würde er bei jedem Bild neu platziert.
                        .offset { if (launcherVisible) IntOffset.Zero else IntOffset(0, ParkedOffset) }
                        .graphicsLayer {
                            val p = launcher.value
                            alpha = (p * 1.6f).coerceAtMost(1f)
                            // Der Weg entspricht genau der Fingerstrecke der Geste (60 % von Breite bzw. Höhe),
                            // so klebt der Startbildschirm am Finger.
                            if (launcherAxis == Axis.Horizontal) {
                                translationX = (1f - p) * size.width * 0.6f
                            } else {
                                translationY = (1f - p) * size.height * 0.6f
                            }
                            // Als zwischengespeicherte Textur verschieben und überblenden statt jedes Frame neu zu zeichnen.
                            // Die Ebene bleibt auch in Ruhe bestehen: Sie bei jedem Anhalten ab- und beim nächsten Ziehen
                            // wieder aufzubauen, kostete jeweils einen schweren Frame, der als Nachruckeln auffiel.
                            // Direkt zeichnet der Startbildschirm unter offenen Apps und solange das Raster scrollt: Dann
                            // ändert sich ohnehin jedes Frame alles, und die Ebene kostete nur einen zusätzlichen
                            // bildschirmgroßen Durchgang (erst hinein rendern, dann auf den Bildschirm), der das Scrollen
                            // auf dem Tablet über 16 ms pro Frame hob. Nach dem Scrollen entsteht sie in Ruhe neu.
                            compositingStrategy = if (openApp == null && !gridScrolling && p > 0.001f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                        }
                        // Glas misst hier statt am Bildschirm: Das Einfahren verschiebt nur die fertige Ebene.
                        .glassFrame(launcherFrame)
                        // Tippen auf leere Flächen nicht an die Faces darunter durchreichen.
                        .pointerInput(Unit) { detectTapGestures { } },
                ) {
                    SharedTransitionLayout { CompositionLocalProvider(LocalGlassFrame provides launcherFrame) {
                        Box(Modifier.fillMaxSize()) {
                            // Die tatsächliche Herkunft bleibt unter dem Fenster sichtbar, statt erst beim Schließen einzublenden.
                            AnimatedVisibility(
                                visible = !appFromFace,
                                enter = androidx.compose.animation.EnterTransition.None,
                                exit = androidx.compose.animation.ExitTransition.None,
                            ) {
                                AppGrid(
                                    home = home, onOpen = ::open, pull = launcherPull,
                                    nativeApps = nativeApps, widgets = widgets, onAddApps = { pickingApps = true },
                                    sharedScope = this@SharedTransitionLayout, animatedScope = this@AnimatedVisibility,
                                    onScrolling = { gridScrolling = it },
                                    backdropBelow = { gridOverBlur },
                                    modifier = Modifier
                                        // Nur an oder aus, nie halb: Halbtransparenz kostete je Frame einen Zwischenpuffer.
                                        .graphicsLayer { alpha = if (appCovers || showGridShot) 0f else 1f }
                                        // Für den Schnappschuss mitschneiden; kostet nichts extra, solange sich nichts ändert.
                                        .drawWithContent {
                                            gridLayer.record { this@drawWithContent.drawContent() }
                                            drawLayer(gridLayer)
                                        }
                                        .windowInsetsPadding(WindowInsets.safeDrawing),
                                )
                            }
                            if (!appFromFace) {
                                Box(
                                    Modifier.fillMaxSize().drawBehind {
                                        if (!showGridShot) return@drawBehind
                                        val (sharp, soft) = gridShot ?: return@drawBehind
                                        val r = homeReveal
                                        val full = IntSize(size.width.toInt(), size.height.toInt())
                                        // Das scharfe Bild kommt erst spät dazu: Die Unschärfe bleibt länger stehen.
                                        drawImage(soft, dstSize = full, alpha = 1f - r)
                                        drawImage(sharp, dstSize = full, alpha = r * r)
                                    },
                                )
                            }
                            AnimatedContent(
                                targetState = openApp,
                                // Hereinfahren übernimmt appEnter; Einblenden zusätzlich ließe die App halb durchsichtig starten.
                                // Ohne Größenanimation: Sonst wüchse die App von 0 aus der oberen linken Ecke auf.
                                transitionSpec = {
                                    (androidx.compose.animation.EnterTransition.None togetherWith fadeOut(tween(120))).using(null)
                                },
                                label = "app",
                            ) { app ->
                                if (app != null) {
                                    val appFrame = remember { GlassFrame() }
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                val d = appDismiss.value
                                                // Die Unterkante bleibt unter dem Finger, das Fenster schrumpft weich gegen 40 %.
                                                val s = 1f - 0.6f * d / (d + 0.6f)
                                                scaleX = s
                                                scaleY = s
                                                transformOrigin = TransformOrigin(0.5f, 1f)
                                                translationY = -d * size.height * DismissTravel + appEnter.value * size.height
                                                clip = d > 0f
                                                shape = SquircleShape(48.dp * d.coerceAtMost(1f))
                                            }
                                            .glassFrame(appFrame)
                                            .appPullDown(
                                                onPull = { pull ->
                                                    if (pull > 0f && appCovers) revealFromApp = true
                                                    appPull = pull
                                                },
                                                onClose = { closeApp() },
                                            )
                                            .frostedBackground()
                                            // Unten reichen die Apps bis an den Rand; AppScaffold rechnet die Leiste selbst ein.
                                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)),
                                    ) {
                                      CompositionLocalProvider(LocalGlassFrame provides appFrame) {
                                        val bottomInset = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                                        // Apps mit eigenem Hintergrund werden mitgeschnitten, damit das Schließen-Glas ihren Inhalt bricht.
                                        val ownBackground = app in OwnBackgroundApps
                                        val lens = rememberLiveLens()
                                        Box(Modifier.fillMaxSize().then(if (ownBackground) Modifier.liveLensSource(lens) else Modifier)) {
                                            when (app) {
                                                AppId.Home -> HomeScreen(home, bottomInset, onOpenLevel = { levelId = it })
                                                AppId.Weather -> WeatherApp()
                                                AppId.Parcels -> de.heimdash.ui.parcels.ParcelsApp()
                                                AppId.Car -> de.heimdash.ui.car.CarApp()
                                                AppId.Fuel -> de.heimdash.ui.car.FuelApp(bottomInset)
                                                AppId.Settings -> SettingsApp(nativeApps, widgets, home, assistant, wake, onAddApps = { pickingApps = true }, onOpenSetup = { showSetup = true })
                                                AppId.Timer -> TimerApp(timers)
                                                AppId.Music -> MusicApp()
                                                AppId.Calendar -> CalendarApp()
                                                AppId.Recipes -> de.heimdash.ui.recipes.RecipesApp()
                                                AppId.WorldClock -> WorldClockApp()
                                                AppId.Cameras -> CameraBrowser(home, initial = null, onClose = { closeApp() }, bottomInset)
                                                else -> ComingSoon(app, bottomInset)
                                            }
                                        }
                                        // Die Kamera-App hat oben eigene Knöpfe.
                                        if (app != AppId.Cameras) AppChrome(onClose = { closeApp() }, light = app == AppId.Calendar, lens = lens.takeIf { ownBackground })
                                        }
                                    }
                                }
                            }
                        }
                    } }
                }
            }

            AnimatedVisibility(
                visible = levelId != null,
                enter = fadeIn(tween(180)) + scaleIn(spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.9f),
                exit = fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.95f),
            ) {
                // Beim Ausblenden ist levelId schon null: das zuletzt gezeigte Gerät bleibt bis zum Ende stehen.
                var shown by remember { mutableStateOf<String?>(null) }
                if (levelId != null) shown = levelId
                shown?.let { LevelHost(home, it, onClose = { levelId = null }, onOpenDevice = { id -> levelId = id }) }
            }

            AnimatedVisibility(
                visible = cameraId != null,
                enter = fadeIn(tween(200)) + scaleIn(spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.94f),
                exit = fadeOut(tween(200)),
            ) {
                var shown by remember { mutableStateOf("door") }
                cameraId?.let { shown = it }
                CameraBrowser(home, initial = shown, onClose = { cameraId = null }, Modifier.windowInsetsPadding(WindowInsets.safeDrawing))
            }

            if (addingFace) {
                AddFaceSheet(
                    home = home,
                    screen = with(LocalDensity.current) { DpSize(rootWidth.toDp(), rootHeight.toDp()) },
                    onPick = { kind ->
                        addingFace = false
                        val index = faceStore.add(kind, pager.currentPage + 1)
                        scope.launch { pager.animateScrollToPage(index) }
                    },
                    onDismiss = { addingFace = false },
                )
            }

            AnimatedVisibility(
                visible = customizing != null,
                enter = fadeIn(tween(200)) + scaleIn(tween(250), initialScale = 1.05f),
                exit = fadeOut(tween(180)),
            ) {
                var shown by remember { mutableStateOf<FaceConfig?>(null) }
                customizing?.let { shown = it }
                shown?.let { config ->
                    key(config.id) {
                        FaceEditor(
                            config, home,
                            onDone = {
                                faceStore.update(it)
                                customizing = null
                            },
                            onCancel = { customizing = null },
                        )
                    }
                }
            }

            if (pickingApps) {
                AppPicker(nativeApps, widgets, onDone = { pickingApps = false }, Modifier.windowInsetsPadding(WindowInsets.safeDrawing))
            }

            if (showSetup) {
                SetupScreen(
                    onDone = ::closeSetup,
                    Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
                    wake = wake,
                    home = home,
                    // Nach der Einrichtung startet HeimDash im App-Raster; es liegt beim Aufdecken schon darunter.
                    onReveal = {
                        closeApp()
                        launcher.settle(1f)
                    },
                )
            }

        }

        if (panelVisible) {
            val controls = panelKind == TopPanel.Controls
            // Steht die Antwort, fängt die Fläche keine Berührungen mehr ab, damit die App darunter bedienbar ist.
            // Das Sprach-Overlay selbst muss aber im Baum bleiben: Verlässt es ihn, bricht es den Assistenten ab
            // (keine Ansage), und beim Wiedereinblenden hört es von vorn zu (leere Blase).
            val resting = panelKind == TopPanel.Voice && voiceResting
            Box(
                Modifier
                    .fillMaxSize()
                    .then(if (controls) Modifier.drawBehind { drawRect(Color.Black.copy(alpha = 0.35f * panel.value)) } else Modifier)
                    .then(if (resting) Modifier else Modifier.pointerInput(Unit) { detectTapGestures { panel.settle(0f) } }.pointerInput(Unit) {
                        val tracker = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = { tracker.resetTracking() },
                            onVerticalDrag = { change, dy ->
                                tracker.addPointerInputChange(change)
                                change.consume()
                                panel.snapNow(scope, (panel.value + dy / (size.height * 0.45f)).coerceIn(0f, 1f))
                            },
                            onDragEnd = {
                                val vy = tracker.calculateVelocity().y
                                val target = when {
                                    vy > 600f -> 1f
                                    vy < -600f -> 0f
                                    else -> if (panel.value > 0.6f) 1f else 0f
                                }
                                panel.settle(target, vy / (size.height * 0.45f))
                            },
                            onDragCancel = { panel.settle(if (panel.value > 0.5f) 1f else 0f) },
                        )
                    })
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(24.dp),
            ) {
                if (controls) Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .widthIn(max = 1240.dp)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val p = panel.value
                            alpha = p
                            scaleX = 0.92f + 0.08f * p
                            scaleY = 0.92f + 0.08f * p
                            translationY = -(1f - p) * 120.dp.toPx()
                            transformOrigin = TransformOrigin(1f, 0f)
                        },
                    // Tippen ins Panel schließt es nicht, daneben schon: Das regelt ControlCenter selbst, damit auch die
                    // freie Fläche unter den Modulen schließt.
                ) {
                    ControlCenter(
                        home,
                        remember {
                            ControlCenterActions(
                                onOpenSettings = {
                                    panel.settle(0f)
                                    editingFaces = false
                                    launcher.settle(1f)
                                    open(AppId.Settings)
                                },
                                onEditFaces = {
                                    panel.settle(0f)
                                    closeApp()
                                    launcher.settle(0f)
                                    editingFaces = true
                                },
                                onRingDoorbell = {
                                    panel.settle(0f)
                                    ringing = true
                                    lastTouch = SystemClock.uptimeMillis()
                                },
                                onIntercom = {
                                    panel.settle(0f)
                                    editingFaces = false
                                    // Durchsage als Overlay (IntercomOverlay), nicht die Platzhalter-App.
                                    de.heimdash.intercom.Intercom.open(de.heimdash.intercom.Intercom.Preset.Everywhere)
                                },
                                onSleep = {
                                    panel.settle(0f)
                                    dimmed = true
                                },
                                onOpenDevice = { id ->
                                    panel.settle(0f)
                                    levelId = id
                                },
                            )
                        },
                        Modifier.fillMaxSize(),
                    )
                }
            }
            // Das Sprach-Overlay zeichnet Tropfen, Bubble und Abdunklung selbst. Es liegt oben, damit Kapsel und
            // Auswahlknöpfe Taps bekommen; alles andere geht an die Fläche darunter (Tippen schließt).
            if (!controls) VoiceOverlay(progress = { panel.value }, assistant = assistant, onClose = { panel.settle(0f) })
        }

        // Szenen je Zustand (Einstellungen → Anzeige): abgedunkelt, jemand im Raum, jemand nah dran. Gewechselt wird nur,
        // wenn gerade nichts anderes offen ist; eine selbst geöffnete App oder ein Panel bleibt unangetastet.
        LaunchedEffect(Unit) {
            while (true) {
                AmbientPhotos.refresh(appContext)
                FacePhotos.refresh(appContext)
                WallpaperPhotos.refresh(appContext)
                delay(5 * 60_000L)
            }
        }
        // Eigene Hintergrundbilder aus „Fotos senden“ wechseln als Diashow; ohne sie bleibt der eingebaute Hintergrund.
        // Ein in den Einstellungen gewähltes eigenes Bild bleibt stehen; sonst wechseln alle eigenen ab.
        val fixed = WallpaperChoice.photo?.let { name -> WallpaperPhotos.files.firstOrNull { it.name == name } }
        val shown = remember(fixed, WallpaperPhotos.files) { fixed?.let(::listOf) ?: WallpaperPhotos.files }
        val wallpaper by rememberSlideshow(shown, WallpaperPhotos, PhotoDrop.interval(DropTarget.Wallpaper) * 1_000L)
        LaunchedEffect(wallpaper) { WallpaperRenderer.showCustom(wallpaper?.photo?.asAndroidBitmap()) }
        val nearness = Proximity.state.nearness
        val phase = when {
            dimmed -> DisplayPhase.Sleep
            nearness == Nearness.Near -> DisplayPhase.Near
            nearness == Nearness.Room -> DisplayPhase.Room
            else -> DisplayPhase.Awake
        }
        val scene = DisplayRest.settings.sceneFor(phase, AmbientPhotos.isNotEmpty()) { id -> faces.any { it.id == id } }
        // Den Startbildschirm, den eine Szene geöffnet hat, darf die nächste Szene wieder schließen.
        var sceneLauncher by remember { mutableStateOf(false) }
        LaunchedEffect(launcherVisible) { if (!launcherVisible) sceneLauncher = false }
        val sceneIdle = openApp == null && !overlayOpen && !panelVisible && !editingFaces && levelId == null && !ringing &&
            (!launcherVisible || sceneLauncher)
        // Zuletzt von Hand gewähltes Face, für „Zuletzt genutztes Face“; Seiten, die eine Szene angesteuert hat, zählen nicht.
        var lastFaceId by remember { mutableStateOf<Long?>(null) }
        var scenePage by remember { mutableStateOf<Int?>(null) }
        LaunchedEffect(pager.settledPage) {
            if (pager.settledPage == scenePage) return@LaunchedEffect
            scenePage = null
            faces.getOrNull(pager.settledPage)?.let { lastFaceId = it.id }
        }
        LaunchedEffect(phase, scene) {
            if (!sceneIdle) return@LaunchedEffect
            if (scene == DisplayScene.Apps) {
                if (!launcherVisible) {
                    sceneLauncher = true
                    launcherAxis = Axis.Vertical
                    launcher.settle(1f)
                }
                return@LaunchedEffect
            }
            if (sceneLauncher) launcher.settle(0f)
            if (scene == DisplayScene.Photo) return@LaunchedEffect
            val id = (scene as? DisplayScene.Face)?.id ?: lastFaceId
            val index = faces.indexOfFirst { it.id == id }
            if (index < 0 || index == pager.currentPage) return@LaunchedEffect
            scenePage = if (scene is DisplayScene.Face) index else null
            if (dimmed || reducedMotion) pager.scrollToPage(index) else pager.animateScrollToPage(index)
        }

        // Foto mit Uhr; abgedunkelt mit demselben Nachtfilter wie die Faces. Tippen blendet es aus, bis der Zustand wechselt.
        var ambientDismissed by remember { mutableStateOf(false) }
        LaunchedEffect(phase) { ambientDismissed = false }
        val ambientShown = scene == DisplayScene.Photo && phase != DisplayPhase.Awake && !ambientDismissed && sceneIdle && !launcherVisible
        // Kein schleichender Übergang: Das Foto bleibt ganz stehen, bis jemand an der Schwelle einen Moment draufschaut
        // („Nah dran“, siehe ProximityTracker). Dann blendet es kurz aus und das Face ist da.
        // Steht jemand schon fast an der Schwelle, liegt das „Nah dran“-Face unsichtbar dahinter bereit, damit es danach
        // nicht noch wechselt.
        val nearFaceId = (DisplayRest.settings.sceneFor(DisplayPhase.Near, AmbientPhotos.isNotEmpty()) { id ->
            faces.any { it.id == id }
        } as? DisplayScene.Face)?.id
        val preparing = phase == DisplayPhase.Room && ambientShown && Proximity.state.approach >= 0.5f && nearFaceId != null
        LaunchedEffect(preparing, nearFaceId) {
            if (!preparing) return@LaunchedEffect
            val index = faces.indexOfFirst { it.id == nearFaceId }
            if (index < 0 || index == pager.currentPage) return@LaunchedEffect
            scenePage = index
            pager.scrollToPage(index)
        }
        AnimatedVisibility(
            visible = ambientShown,
            enter = fadeIn(tween(1_200)),
            exit = if (phase == DisplayPhase.Near && !reducedMotion) fadeOut(tween(350)) + scaleOut(tween(350), targetScale = 1.08f)
            else fadeOut(tween(400)),
        ) {
            // Steht das Foto ganz eingeblendet und unberührt, verdeckt es alles darunter: Die Faces-Ebene malt dann nur Schwarz.
            val covering = transition.currentState == EnterExitState.Visible && transition.targetState == EnterExitState.Visible
            SideEffect { ambientCovers = covering }
            DisposableEffect(Unit) { onDispose { ambientCovers = false } }
            AmbientPhotoView(
                AmbientPhotos.files,
                intervalMs = PhotoDrop.interval(DropTarget.Lock) * 1_000L,
                // Lichterkette und Besuch hinter den Personen; wird mit dem Foto abgedunkelt.
                backdrop = { de.heimdash.ui.seasonal.ChristmasBackdrop(Modifier.fillMaxSize()) },
                modifier =
                Modifier
                    .graphicsLayer {
                        renderEffect = if (dim > 0.01f) nightFilter(dim) else null
                        val (dx, dy) = if (dimmed) BurnInShift[burnInStep % BurnInShift.size] else 0 to 0
                        translationX = dx.dp.toPx()
                        translationY = dy.dp.toPx()
                    }
                    // Wer tippt, steht am Tablet: Das „Nah dran“-Face (sonst das zuletzt genutzte) liegt sofort dahinter,
                    // statt dass erst die alte Seite erscheint und danach noch gewechselt wird.
                    .pointerInput(nearFaceId, faces) {
                        detectTapGestures {
                            val target = faces.indexOfFirst { it.id == (nearFaceId ?: lastFaceId) }
                            if (target >= 0 && target != pager.currentPage) {
                                scenePage = target
                                scope.launch { pager.scrollToPage(target) }
                            }
                            ambientDismissed = true
                        }
                    },
            )
        }

        LaunchedEffect(Unit) {
            de.heimdash.data.WasteReminders.load(appContext)
            var tick = 0
            while (true) {
                val reminders = de.heimdash.data.WasteReminders
                val test = reminders.takeTest()
                // Nach „In 30 Min.“ / „In 1 Std.“ an der Live-Aktivität: jetzt erinnern, auch außerhalb des Zeitfensters.
                val snoozed = reminders.takeRemind()
                // Volle Prüfung alle 20 s; eine Vorführung aus den Einstellungen sofort.
                if (test || snoozed || tick % 20 == 0) {
                    val now = LocalDateTime.now()
                    val settings = reminders.settings
                    // Da ist jemand: Die Kamera sieht jemanden, oder das Tablet wurde eben berührt.
                    val present = !dimmed &&
                        (Proximity.state.nearness != Nearness.Away || SystemClock.uptimeMillis() - lastTouch < 2 * 60_000L)
                    val busy = assistant.active || ringing || reminders.showing != null
                    val pickups = if (test || present) reminders.pickups(now.toLocalDate()) else emptyList()
                    val due = when {
                        test -> de.heimdash.data.wasteDue(pickups, now, settings)
                            ?: de.heimdash.data.WasteDue(listOf("Gelber Sack"), now.toLocalDate().plusDays(1))
                        snoozed && !busy && settings.enabled -> de.heimdash.data.LiveActivities.wasteDueNow(java.time.Instant.now())
                        present && !busy -> de.heimdash.data.wasteDue(pickups, now, settings)
                            ?.takeIf { de.heimdash.data.wasteReminderDue(it, now, settings, reminders.lastAt, reminders.doneFor) }
                        else -> null
                    }
                    // Läuft gerade etwas anderes (Assistent, Türklingel), kommt die Erinnerung danach.
                    if (snoozed && busy) reminders.remindNow()
                    if (due != null && !(test && busy)) {
                        val eve = if (snoozed) due.pickupDate != now.toLocalDate() else settings.day == de.heimdash.data.WasteReminderDay.Eve
                        val line = de.heimdash.data.wasteReminderSpeech(due, eve, reminders.count)
                        if (test) reminders.preview(due) else reminders.show(due, now)
                        lastTouch = SystemClock.uptimeMillis()
                        if (settings.speak) {
                            launch {
                                try {
                                    assistant.announce(line)
                                } finally {
                                    // Die Erinnerung hat kein eigenes Bild (die Lasche zeigt die Abholung); nach dem Sprechen ist sie vorbei.
                                    reminders.dismiss()
                                }
                            }
                        } else {
                            reminders.dismiss()
                        }
                    }
                }
                tick++
                delay(1_000)
            }
        }

        // Weihnachten (Einstellungen → Anzeige): Schnee und Besuch auf dem Sperrbildschirm und auf den Faces, solange
        // nichts anderes offen ist. Auf dem Sperrbildschirm schneit es auch abgedunkelt, auf den Faces nur, wenn jemand
        // da ist; nachts (schwarz) bleibt alles still. Beim Wischen zwischen den Faces wandert der Schnee mit.
        // Auf den Faces bleibt der Schnee auch unter Sprachblase, Kontrollzentrum und dem hereingleitenden
        // Startbildschirm stehen (angehalten, siehe paused) und verschwindet erst, wenn etwas ihn ganz verdeckt.
        // Ein Ausblenden zeichnete ihn in jedem Bild neu; Schneewehe und Schnee auf den Kacheln sind Formen, die das
        // Tablet dafür jedes Mal auf der CPU rastert und hochlädt, das kostete beim Hochwischen den Großteil der Zeit.
        val snowOnFaces = !ambientShown && openApp == null && !overlayOpen && !editingFaces && levelId == null && !ringing &&
            launcher.value < 0.999f
        de.heimdash.ui.seasonal.ChristmasLayer(
            // Weihnachtsdeko nur auf dem Sperrbild; auf den Faces bleibt alles ruhig.
            visible = !black && !reducedMotion && ambientShown,
            hideInstantly = launcherVisible || panelVisible,
            // Blendet mit dem hereingleitenden Startbildschirm bzw. dem Panel aus, ohne neu gezeichnet zu werden.
            cover = { (1f - (launcher.value * 1.6f).coerceAtMost(1f)) * (1f - panel.value.coerceIn(0f, 1f)) },
            lockScreen = ambientShown,
            // Jedes Schneebild zeichnet das ganze Fenster neu; damit kommt die GPU des Tablets gerade so hin. Solange
            // Sprachblase, Kontrollzentrum oder Startbildschirm offen sind bzw. hereingleiten, steht der Schnee still, sonst ruckeln sie.
            paused = panelVisible || launcherVisible,
            // Auf dem Sperrbildschirm wird der Schnee davor mit dem Foto abgedunkelt.
            modifier = Modifier.fillMaxSize().graphicsLayer {
                renderEffect = if (ambientShown && dim > 0.01f) nightFilter(dim) else null
            },
            scrollPx = { (pager.currentPage + pager.currentPageOffsetFraction) * rootWidth },
        )

        AnimatedVisibility(
            visible = ringing,
            enter = slideInVertically(spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) { -it / 3 } + fadeIn(),
            exit = fadeOut(tween(300)),
        ) {
            DoorbellView(home, onClose = { ringing = false })
        }

        // Home-Balken wie beim iPad: zeigt in Apps und auf dem Startbildschirm, dass ein Wisch vom unteren Rand nach
        // Hause führt (die Geste selbst ist edgeSwipe oben). Wandert beim Hochwischen einer App ein Stück mit.
        if (launcherVisible && !panelVisible && !ringing && !ambientShown && !editingFaces) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Box(
                Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                    .padding(bottom = 10.dp)
                    .graphicsLayer {
                        alpha = (launcher.value * (1f - appDismiss.value * 3f)).coerceIn(0f, 1f)
                        translationY = -appDismiss.value * 40.dp.toPx()
                    }
                    .size(width = 180.dp, height = 6.dp)
                    .shadow(4.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.85f)),
            )
        }

        // Gegensprechen (Durchsage) als Vollbild; geöffnet über Intercom.open() (Sprachbefehl „Durchsage“, Knöpfe).
        de.heimdash.ui.intercom.IntercomOverlay(home)

        // Live-Aktivitäten: in der Lasche am oberen Rand, groß nur auf dem Sperrbild (Foto-Uhr), sonst auch im
        // entsperrten Home-Face klein bei den Timern. Bei offenem Panel, Türklingel, Face-Bearbeitung oder klingelndem Timer bleiben sie
        // beim Bedienen weg, damit sie nichts verdecken.
        val liveResting = !black && ambientShown
        val liveInteractive = !black && !panelVisible && !ringing && !editingFaces && !timerRinging && !coaching

        // Laufende Timer als Bubble oben links über allem, außer in der Timer-App selbst und im Kochmodus, der sie
        // selbst groß zeigt.
        val inApp = launcherVisible && openApp != null
        TimerOverlay(
            timers,
            live = liveInteractive || liveResting,
            resting = liveResting,
            dimmed = dimmed,
            appOpen = inApp && (openApp == AppId.Timer ||
                openApp == AppId.Recipes && de.heimdash.data.recipes.RecipeHub.screen == de.heimdash.data.recipes.RecipeScreen.Cooking),
            chrome = inApp,
            onOpen = {
                panel.settle(0f)
                levelId = null
                launcher.settle(1f)
                open(AppId.Timer)
                lastTouch = SystemClock.uptimeMillis()
            },
        )

        de.heimdash.ui.live.LiveActivityLayer()

        // Offline-Hinweis: Ist Home Assistant länger als ein paar Sekunden weg, sagt eine kleine Pille über dem
        // Home-Balken, dass die Kacheln den letzten Stand zeigen. Kurze Neuverbindungen blitzen nicht auf.
        val haStatus = HomeAssistant.status
        val haDown = haStatus == de.heimdash.data.HaStatus.Unreachable || haStatus == de.heimdash.data.HaStatus.AuthFailed
        var offlineShown by remember { mutableStateOf(false) }
        LaunchedEffect(haDown) {
            if (haDown) delay(12_000)
            offlineShown = haDown
        }
        if (offlineShown || haDown) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) { AnimatedVisibility(
            visible = offlineShown && !black && !coaching && !ringing,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .padding(bottom = 30.dp),
        ) {
            val since = HomeAssistant.lastLiveMs
            val text = when {
                haStatus == de.heimdash.data.HaStatus.AuthFailed -> tr(R.string.app_ha_auth_expired)
                since != null -> tr(R.string.app_ha_unreachable_since) + chromeTime.format(
                    java.time.Instant.ofEpochMilli(since).atZone(java.time.ZoneId.systemDefault()),
                )
                else -> tr(R.string.cmn_ha_unreachable)
            }
            de.heimdash.ui.components.StatusPill(text)
        } }

        // Statussymbole oben rechts: nur sichtbar, wenn das WLAN fehlt oder schwach ist oder Home Assistant nicht verbunden ist.
        if (!black && !coaching && !ringing) Box(Modifier.fillMaxSize()) {
            de.heimdash.ui.components.ConnectionBadges(
                de.heimdash.ui.components.rememberWifiQuality(), offlineShown,
                Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).padding(top = 12.dp, end = 44.dp),
            )
        }

        if (coaching) CoachMarks(onDone = {
            SetupPrefs.markCoached(appContext)
            coaching = false
        })

        // Status für den Punkt oben; Start und Stopp regeln Wakeword und Gesichtserkennung selbst.
        // Das Warten auf das Wakeword zeigt keinen Punkt; erst echtes Zuhören (Spracherkennung, Einlernen der Stimme).
        LaunchedEffect(wake.listening, wake.preparing, wake.capturing) {
            // Auch schon beim Starten des Recorders, sonst blitzt der Punkt nach jeder Antwort kurz auf.
            PrivacyState.standby("wake", (wake.listening || wake.preparing) && !wake.capturing)
            PrivacyState.report("wake", PrivacySensor.Microphone, tr(R.string.app_voice_enrolling), wake.listening && wake.capturing)
        }
        LaunchedEffect(identity.cameraActive, identity.cameraLabel, identity.enrollment) {
            PrivacyState.report("face", PrivacySensor.Camera, identity.cameraLabel, identity.cameraActive)
            PrivacyState.report("enrollment", PrivacySensor.Camera, tr(R.string.app_face_enrolling), identity.cameraActive && identity.enrollment?.done == false)
        }
        // PIN bzw. Rückfrage vor dem Aufschließen und Öffnen von Toren, über allen Apps und Vollbildern.
        de.heimdash.ui.home.SecureActionLayer()
        BlackoutLayer(black)
        ScreenBrightness(black)
        PrivacyIndicator(PrivacyState.cameraActive, PrivacyState.micActive, labels = { PrivacyState.labels })
    }
}

private val chromeTime = DateTimeFormatter.ofPattern("HH:mm")

@Composable
private fun rememberHostedWidgets(): HostedWidgets {
    val context = LocalContext.current.applicationContext
    val widgets = remember { HostedWidgets(context) }
    // Widgets bekommen nur Aktualisierungen, solange HeimDash sichtbar ist.
    LifecycleStartEffect(widgets) {
        widgets.host.startListening()
        onStopOrDispose { widgets.host.stopListening() }
    }
    return widgets
}

@Composable
private fun rememberNativeApps(): NativeApps {
    val context = LocalContext.current.applicationContext
    val apps = remember { NativeApps(context) }
    val scope = rememberCoroutineScope()
    // Bei jeder Rückkehr neu einlesen, z. B. nachdem im Play Store eine App installiert wurde
    LifecycleResumeEffect(apps) {
        val job = scope.launch { apps.refresh() }
        onPauseOrDispose { job.cancel() }
    }
    return apps
}

/** Apps, die über dem unscharfen Hintergrund ihren eigenen zeichnen. */
private val OwnBackgroundApps = setOf(AppId.Music, AppId.Weather, AppId.WorldClock, AppId.Parcels, AppId.Car)

/**
 * Liquid-Glass-Kreuz oben links, Uhrzeit oben rechts. Unten gibt es bewusst keinen Griff: Der Wisch vom unteren
 * Rand greift auf der ganzen Breite.
 * Apps mit eigenem Hintergrund reichen über [lens] ihren Inhalt herein, den das Glas statt des Hintergrundbilds bricht.
 */
@Composable
private fun AppChrome(onClose: () -> Unit, light: Boolean = false, lens: LiveLens? = null) {
    val now by rememberNow()
    val ink = if (light) Color(0xFF1C2433) else Color.White
    Box(Modifier.fillMaxSize().padding(20.dp)) {
        GlassCloseButton(onClose, light = light, useBackdrop = !light, lens = lens)
        Text(
            now.format(chromeTime),
            Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 8.dp),
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold,
            color = ink,
        )
    }
}

/** Letzte Karte im Bearbeiten-Modus: ein neues Face hinzufügen. */
@Composable
private fun NewFaceCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .background(Color.White.copy(alpha = 0.06f))
            .border(2.dp, Color.White.copy(alpha = 0.35f), SquircleShape(44.dp))
            .pressable(pressedScale = 0.96f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(120.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = null, tint = Color.White, modifier = Modifier.size(64.dp))
            }
            Spacer(Modifier.height(20.dp))
            Text(tr(R.string.app_new_face), fontSize = 34.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun PageDots(count: Int, current: Int, color: Color, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            Box(
                Modifier
                    .size(width = if (i == current) 20.dp else 7.dp, height = 7.dp)
                    .clip(SquircleShape(4.dp))
                    .background(color.copy(alpha = if (i == current) 0.95f else 0.4f)),
            )
        }
    }
}

/** Wunsch der Sprachsteuerung, eine App zu öffnen. [behindAnswer]: zum Thema einer Antwort statt auf Wunsch. */
private data class AssistantAppRequest(val app: AppId, val behindAnswer: Boolean = false)


/** Apps, die die KI öffnen darf: nur fertige, keine Platzhalter. */
private val AssistantApps = listOf(AppId.Home, AppId.Weather, AppId.Timer, AppId.Music, AppId.Calendar, AppId.WorldClock, AppId.Cameras, AppId.Recipes)
