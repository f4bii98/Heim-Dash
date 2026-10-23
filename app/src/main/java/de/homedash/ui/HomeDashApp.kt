package de.homedash.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.homedash.R
import de.homedash.data.HomeState
import de.homedash.ui.components.BackdropHost
import de.homedash.ui.components.frostedBackground
import de.homedash.ui.components.glass
import de.homedash.ui.components.pressable
import de.homedash.ui.components.rememberBackdrop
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
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter

private enum class Face(val lightBackground: Boolean = false) { Home, Digital, Analog, Weather, Calendar(lightBackground = true) }

/**
 * Oberste Ebene: Faces → (nach oben wischen) App-Raster → App.
 * Der Fortschritt des Hochwischens folgt direkt dem Finger.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun HomeDashApp() {
    val home = remember { HomeState() }
    val backdrop = rememberBackdrop()
    val scope = rememberCoroutineScope()
    val launcher = remember { Animatable(0f) }
    var openApp by remember { mutableStateOf<AppId?>(null) }
    val launcherVisible by remember { derivedStateOf { launcher.value > 0.001f } }
    val faces = Face.entries
    val pager = rememberPagerState { faces.size }
    val settleSpec = spring<Float>(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)

    fun settle(target: Float, velocity: Float = 0f) {
        scope.launch { launcher.animateTo(target, settleSpec, initialVelocity = velocity) }
    }

    BackHandler(enabled = openApp != null || launcherVisible) {
        if (openApp != null) openApp = null else settle(0f)
    }

    BackdropHost(
        backdrop,
        Modifier
            .fillMaxSize()
            .pointerInput(openApp) {
                if (openApp != null) return@pointerInput
                val tracker = VelocityTracker()
                detectVerticalDragGestures(
                    onDragStart = { tracker.resetTracking() },
                    onVerticalDrag = { change, dy ->
                        tracker.addPosition(change.uptimeMillis, change.position)
                        change.consume()
                        val next = (launcher.value - dy / (size.height * 0.6f)).coerceIn(0f, 1f)
                        scope.launch { launcher.snapTo(next) }
                    },
                    onDragEnd = {
                        val vy = tracker.calculateVelocity().y
                        val target = when {
                            vy < -600f -> 1f
                            vy > 600f -> 0f
                            else -> if (launcher.value > 0.5f) 1f else 0f
                        }
                        settle(target, -vy / (size.height * 0.6f))
                    },
                    onDragCancel = { settle(if (launcher.value > 0.5f) 1f else 0f) },
                )
            },
    ) {
        // Faces: weichen beim Hochwischen nach oben und hinten aus.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = launcher.value
                    alpha = 1f - p
                    scaleX = 1f - 0.08f * p
                    scaleY = 1f - 0.08f * p
                    translationY = -p * 60.dp.toPx()
                },
        ) {
            HorizontalPager(state = pager, userScrollEnabled = !launcherVisible, modifier = Modifier.fillMaxSize()) { page ->
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    when (faces[page]) {
                        Face.Home -> ModularFace(home)
                        Face.Digital -> DigitalFace()
                        Face.Analog -> AnalogFace()
                        Face.Weather -> WeatherFace()
                        Face.Calendar -> CalendarFace()
                    }
                }
            }
            val dark = faces[pager.currentPage].lightBackground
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
                        scaleX = 1.06f - 0.06f * p
                        scaleY = 1.06f - 0.06f * p
                    }
                    .background(Color.Black.copy(alpha = 0.18f))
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
                                onOpen = { openApp = it },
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
                                    .frostedBackground()
                                    .windowInsetsPadding(WindowInsets.safeDrawing),
                            ) {
                                when (app) {
                                    AppId.Home -> HomeScreen(home)
                                    else -> ComingSoon(app)
                                }
                                AppChrome(onClose = { openApp = null })
                            }
                        }
                    }
                }
            }
        }
    }
}

private val chromeTime = DateTimeFormatter.ofPattern("HH:mm")

/** Schließen-Knopf oben links und Uhrzeit oben rechts, wie in jeder App. */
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
