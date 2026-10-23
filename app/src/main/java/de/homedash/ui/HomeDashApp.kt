package de.homedash.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.homedash.R
import de.homedash.data.HomeState
import de.homedash.ui.components.BackdropHost
import de.homedash.ui.components.Edge
import de.homedash.ui.components.edgeSwipe
import de.homedash.ui.components.frostedBackground
import de.homedash.ui.components.glass
import de.homedash.ui.components.longPressAnywhere
import de.homedash.ui.components.pressable
import de.homedash.ui.components.rememberBackdrop
import de.homedash.ui.components.snapNow
import de.homedash.ui.components.swipePastEnd
import de.homedash.ui.faces.AnalogFace
import de.homedash.ui.faces.CalendarFace
import de.homedash.ui.faces.DigitalFace
import de.homedash.ui.faces.ModularFace
import de.homedash.ui.faces.WeatherFace
import de.homedash.ui.faces.rememberNow
import de.homedash.ui.home.HomeScreen
import de.homedash.ui.launcher.AppGrid
import de.homedash.ui.launcher.AppId
import de.homedash.ui.launcher.ComingSoon
import de.homedash.ui.launcher.appBoundsTransform
import de.homedash.ui.weather.WeatherApp
import de.homedash.ui.panels.ControlCenter
import de.homedash.ui.panels.VoicePanel
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private enum class Face(val label: String, val lightBackground: Boolean = false) {
    Home("Home"), Digital("Digital"), Analog("Analog"), Weather("Wetter"), Calendar("Kalender", lightBackground = true)
}

/** Woher der Startbildschirm kommt: von unten hochgewischt oder seitlich hinter dem letzten Face. */
private enum class Axis { Vertical, Horizontal }

private enum class TopPanel { Voice, Controls }

/** Randzone, in der Wischgesten vom oberen oder unteren Rand beginnen. */
private val EdgeZone = 56.dp

/**
 * Oberste Ebene nach dem Vorbild von HomeView:
 * - Faces links/rechts wischen, über das letzte Face hinaus folgt der Startbildschirm
 * - nach oben wischen öffnet den Startbildschirm, in einer App führt Wischen vom unteren Rand zurück
 * - von oben herunterziehen öffnet die Sprachsteuerung, von der rechten oberen Ecke das Kontrollzentrum
 * - langer Druck auf ein Face öffnet die Face-Auswahl
 * Alle Übergänge folgen direkt dem Finger.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun HomeDashApp() {
    val home = remember { HomeState() }
    val backdrop = rememberBackdrop()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val faces = Face.entries
    val pager = rememberPagerState { faces.size }
    val settleSpec = spring<Float>(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)

    val launcher = remember { Animatable(0f) }
    var launcherAxis by remember { mutableStateOf(Axis.Vertical) }
    var openApp by remember { mutableStateOf<AppId?>(null) }
    val appDismiss = remember { Animatable(0f) }
    val panel = remember { Animatable(0f) }
    var panelKind by remember { mutableStateOf(TopPanel.Controls) }
    var activeEdge by remember { mutableStateOf(Edge.Top) }
    var editingFaces by remember { mutableStateOf(false) }
    var rootWidth by remember { mutableFloatStateOf(1f) }
    var rootHeight by remember { mutableFloatStateOf(1f) }

    val launcherVisible by remember { derivedStateOf { launcher.value > 0.001f } }
    val onHomeScreen by remember { derivedStateOf { launcher.value > 0.999f && openApp == null } }
    val panelVisible by remember { derivedStateOf { panel.value > 0.001f } }
    val edit by animateFloatAsState(if (editingFaces) 1f else 0f, spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow), label = "edit")

    fun Animatable<Float, AnimationVector1D>.settle(target: Float, velocity: Float = 0f) {
        scope.launch { animateTo(target, settleSpec, initialVelocity = velocity) }
    }

    fun open(app: AppId) {
        appDismiss.snapNow(scope, 0f)
        openApp = app
    }

    BackHandler(enabled = panelVisible || editingFaces || openApp != null || launcherVisible) {
        when {
            panelVisible -> panel.settle(0f)
            editingFaces -> editingFaces = false
            openApp != null -> openApp = null
            else -> launcher.settle(0f)
        }
    }

    BackdropHost(
        backdrop,
        Modifier
            .fillMaxSize()
            .onSizeChanged {
                rootWidth = it.width.toFloat().coerceAtLeast(1f)
                rootHeight = it.height.toFloat().coerceAtLeast(1f)
            }
            .edgeSwipe(
                key = Unit,
                zone = EdgeZone,
                accept = { edge, start ->
                    when {
                        editingFaces || panelVisible -> false
                        edge == Edge.Top -> {
                            panelKind = if (start.x > rootWidth * 0.66f) TopPanel.Controls else TopPanel.Voice
                            activeEdge = Edge.Top
                            true
                        }
                        openApp != null -> {
                            activeEdge = Edge.Bottom
                            true
                        }
                        else -> false
                    }
                },
                onDrag = { dy ->
                    if (activeEdge == Edge.Top) {
                        panel.snapNow(scope, (panel.value + dy / (rootHeight * 0.45f)).coerceIn(0f, 1f))
                    } else {
                        appDismiss.snapNow(scope, (appDismiss.value - dy / (rootHeight * 0.4f)).coerceIn(0f, 1f))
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
                    } else if (vy < -600f || (vy < 600f && appDismiss.value > 0.3f)) {
                        // Die App fliegt im aktuellen, verkleinerten Zustand zurück zu ihrem Icon.
                        openApp = null
                    } else {
                        appDismiss.settle(0f)
                    }
                },
            )
            .pointerInput(openApp, editingFaces, panelVisible) {
                if (openApp != null || editingFaces || panelVisible) return@pointerInput
                val tracker = VelocityTracker()
                detectVerticalDragGestures(
                    onDragStart = {
                        tracker.resetTracking()
                        launcherAxis = Axis.Vertical
                    },
                    onVerticalDrag = { change, dy ->
                        tracker.addPosition(change.uptimeMillis, change.position)
                        change.consume()
                        launcher.snapNow(scope, (launcher.value - dy / (size.height * 0.6f)).coerceIn(0f, 1f))
                    },
                    onDragEnd = {
                        val vy = tracker.calculateVelocity().y
                        val target = when {
                            vy < -600f -> 1f
                            vy > 600f -> 0f
                            else -> if (launcher.value > 0.5f) 1f else 0f
                        }
                        launcher.settle(target, -vy / (size.height * 0.6f))
                    },
                    onDragCancel = { launcher.settle(if (launcher.value > 0.5f) 1f else 0f) },
                )
            }
            // Auf dem Startbildschirm nach rechts wischen führt zurück zum letzten Face.
            .pointerInput(openApp, panelVisible) {
                if (openApp != null || panelVisible) return@pointerInput
                val tracker = VelocityTracker()
                // Nur Gesten, die auf dem fertig geöffneten Startbildschirm beginnen. Bewusst nicht als
                // Schlüssel, sonst bricht ein Neustart die Geste ab, sobald der Bildschirm sich bewegt.
                var tracking = false
                detectHorizontalDragGestures(
                    onDragStart = {
                        tracker.resetTracking()
                        tracking = onHomeScreen
                        if (tracking) launcherAxis = Axis.Horizontal
                    },
                    onHorizontalDrag = { change, dx ->
                        if (!tracking) return@detectHorizontalDragGestures
                        tracker.addPosition(change.uptimeMillis, change.position)
                        change.consume()
                        launcher.snapNow(scope, (launcher.value - dx / (size.width * 0.6f)).coerceIn(0f, 1f))
                    },
                    onDragEnd = {
                        if (!tracking) return@detectHorizontalDragGestures
                        val vx = tracker.calculateVelocity().x
                        val target = when {
                            vx > 600f -> 0f
                            vx < -600f -> 1f
                            else -> if (launcher.value > 0.5f) 1f else 0f
                        }
                        launcher.settle(target, -vx / (size.width * 0.6f))
                    },
                    onDragCancel = { if (tracking) launcher.settle(if (launcher.value > 0.5f) 1f else 0f) },
                )
            },
    ) {
        // Faces bleiben sichtbar und werden hinter dem Startbildschirm unscharf – wie das Foto hinter dem Glas bei Apple.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // Starke Unschärfe verteilt helle Flächen (eingeschaltete Kacheln) so weit, dass kein Glow bleibt.
                    val radius = launcher.value * 90.dp.toPx()
                    renderEffect = if (radius > 0.5f) BlurEffect(radius, radius, TileMode.Clamp) else null
                }
                // Hintergrundbild im selben Layer zeichnen, damit es mit unscharf wird; darüber eine leichte Abdunklung.
                .drawBehind { backdrop.sharp?.let { drawImage(it) } }
                .drawWithContent {
                    drawContent()
                    val p = launcher.value
                    if (p > 0f) drawRect(Color.Black.copy(alpha = 0.22f * p))
                }
                // Über das letzte Face hinaus gewischt: der Finger zieht den Startbildschirm von rechts herein.
                .swipePastEnd(
                    active = {
                        !editingFaces && !launcherVisible &&
                            pager.currentPage == faces.lastIndex && abs(pager.currentPageOffsetFraction) < 0.05f
                    },
                    onDrag = { dx ->
                        launcherAxis = Axis.Horizontal
                        launcher.snapNow(scope, (launcher.value - dx / (rootWidth * 0.6f)).coerceIn(0f, 1f))
                    },
                    onEnd = { vx ->
                        val target = when {
                            vx < -600f -> 1f
                            vx > 600f -> 0f
                            else -> if (launcher.value > 0.4f) 1f else 0f
                        }
                        launcher.settle(target, -vx / (rootWidth * 0.6f))
                    },
                )
                .longPressAnywhere(enabled = !editingFaces && !launcherVisible) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    editingFaces = true
                },
        ) {
            HorizontalPager(
                state = pager,
                userScrollEnabled = !launcherVisible,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                Box(Modifier.fillMaxSize()) {
                    val shape = RoundedCornerShape(44.dp)
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val s = 1f - 0.3f * edit
                                scaleX = s
                                scaleY = s
                                clip = edit > 0f
                                this.shape = shape
                            }
                            .then(if (edit > 0f) Modifier.border(2.dp, Color.White.copy(alpha = 0.5f * edit), shape) else Modifier)
                            .windowInsetsPadding(WindowInsets.safeDrawing),
                    ) {
                        when (faces[page]) {
                            Face.Home -> ModularFace(home)
                            Face.Digital -> DigitalFace()
                            Face.Analog -> AnalogFace()
                            Face.Weather -> WeatherFace()
                            Face.Calendar -> CalendarFace()
                        }
                    }
                    if (editingFaces) {
                        Text(
                            faces[page].label,
                            Modifier
                                .align(Alignment.TopCenter)
                                .windowInsetsPadding(WindowInsets.safeDrawing)
                                .padding(top = 18.dp)
                                .graphicsLayer { alpha = edit },
                            fontSize = 24.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        // Antippen wählt das Face; Wischen bleibt beim Pager.
                        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { editingFaces = false } })
                    }
                }
            }
            val dark = faces[pager.currentPage].lightBackground && !editingFaces
            PageDots(
                count = faces.size,
                current = pager.currentPage,
                color = if (dark) Color(0xFF1D2B53) else Color.White,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
            )
        }

        if (launcherVisible) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = launcher.value
                        alpha = p
                        if (launcherAxis == Axis.Horizontal) {
                            translationX = (1f - p) * size.width * 0.35f
                        } else {
                            translationY = (1f - p) * 120.dp.toPx()
                            scaleX = 0.96f + 0.04f * p
                            scaleY = 0.96f + 0.04f * p
                        }
                    }
                    .background(Color.Black.copy(alpha = 0.12f))
                    // Tippen auf leere Flächen nicht an die Faces darunter durchreichen.
                    .pointerInput(Unit) { detectTapGestures { } },
            ) {
                SharedTransitionLayout {
                    AnimatedContent(
                        targetState = openApp,
                        transitionSpec = { fadeIn(tween(220, delayMillis = 60)) togetherWith fadeOut(tween(160)) },
                        label = "app",
                    ) { app ->
                        if (app == null) {
                            AppGrid(
                                onOpen = ::open,
                                sharedScope = this@SharedTransitionLayout,
                                animatedScope = this@AnimatedContent,
                                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
                            )
                        } else {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .sharedBounds(
                                        rememberSharedContentState(key = "app-${app.name}"),
                                        animatedVisibilityScope = this@AnimatedContent,
                                        boundsTransform = appBoundsTransform,
                                    )
                                    .graphicsLayer {
                                        val d = appDismiss.value
                                        scaleX = 1f - 0.18f * d
                                        scaleY = 1f - 0.18f * d
                                        translationY = -d * 80.dp.toPx()
                                        clip = d > 0f
                                        shape = RoundedCornerShape(48.dp * d)
                                    }
                                    .frostedBackground()
                                    .windowInsetsPadding(WindowInsets.safeDrawing),
                            ) {
                                when (app) {
                                    AppId.Home -> HomeScreen(home)
                                    AppId.Weather -> WeatherApp()
                                    else -> ComingSoon(app)
                                }
                                AppChrome(onClose = { openApp = null })
                            }
                        }
                    }
                }
            }
        }

        if (panelVisible) {
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind { drawRect(Color.Black.copy(alpha = 0.55f * panel.value)) }
                    .pointerInput(Unit) { detectTapGestures { panel.settle(0f) } }
                    .pointerInput(Unit) {
                        val tracker = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = { tracker.resetTracking() },
                            onVerticalDrag = { change, dy ->
                                tracker.addPosition(change.uptimeMillis, change.position)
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
                    }
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(24.dp),
            ) {
                val controls = panelKind == TopPanel.Controls
                Box(
                    Modifier
                        .align(if (controls) Alignment.TopEnd else Alignment.TopCenter)
                        .graphicsLayer {
                            val p = panel.value
                            alpha = p
                            scaleX = 0.92f + 0.08f * p
                            scaleY = 0.92f + 0.08f * p
                            translationY = -(1f - p) * 120.dp.toPx()
                            transformOrigin = TransformOrigin(if (controls) 1f else 0.5f, 0f)
                        }
                        // Tippen im Panel schließt es nicht.
                        .pointerInput(Unit) { detectTapGestures { } },
                ) {
                    if (controls) {
                        ControlCenter(
                            onOpenSettings = {
                                panel.settle(0f)
                                editingFaces = false
                                launcher.settle(1f)
                                open(AppId.Settings)
                            },
                            onEditFaces = {
                                panel.settle(0f)
                                openApp = null
                                launcher.settle(0f)
                                editingFaces = true
                            },
                        )
                    } else {
                        VoicePanel()
                    }
                }
            }
        }
    }
}

private val chromeTime = DateTimeFormatter.ofPattern("HH:mm")

/** Schließen-Knopf oben links, Uhrzeit oben rechts und unten ein Griff als Hinweis auf die Wischgeste. */
@Composable
private fun AppChrome(onClose: () -> Unit) {
    val now by rememberNow()
    Box(Modifier.fillMaxSize().padding(20.dp)) {
        Box(
            Modifier
                .size(52.dp)
                .pressable(pressedScale = 0.9f, onClick = onClose)
                .glass(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_close), contentDescription = "Schließen", tint = Color.White, modifier = Modifier.size(26.dp))
        }
        Text(
            now.format(chromeTime),
            Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 8.dp),
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .size(width = 140.dp, height = 5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color.White.copy(alpha = 0.55f)),
        )
    }
}

@Composable
private fun PageDots(count: Int, current: Int, color: Color, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            Box(
                Modifier
                    .size(width = if (i == current) 20.dp else 7.dp, height = 7.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(color.copy(alpha = if (i == current) 0.95f else 0.4f)),
            )
        }
    }
}
