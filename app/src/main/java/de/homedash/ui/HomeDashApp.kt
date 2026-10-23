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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import de.homedash.data.HomeState
import de.homedash.ui.components.Wallpaper
import de.homedash.ui.components.glass
import de.homedash.ui.components.pressable
import de.homedash.ui.faces.ClockFace
import de.homedash.ui.faces.HomeFace
import de.homedash.ui.home.HomeScreen
import de.homedash.ui.launcher.AppGrid
import de.homedash.ui.launcher.AppId
import de.homedash.ui.launcher.ComingSoon
import de.homedash.ui.launcher.appBoundsTransform
import de.homedash.ui.theme.HdColors
import kotlinx.coroutines.launch

private const val FACE_COUNT = 2

/**
 * Oberste Ebene: Faces → (nach oben wischen) App-Raster → App.
 * Der Fortschritt des Hochwischens folgt direkt dem Finger.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun HomeDashApp() {
    val home = remember { HomeState() }
    val scope = rememberCoroutineScope()
    val launcher = remember { Animatable(0f) }
    var openApp by remember { mutableStateOf<AppId?>(null) }
    val launcherVisible by remember { derivedStateOf { launcher.value > 0.001f } }
    val pager = rememberPagerState { FACE_COUNT }
    val settleSpec = spring<Float>(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)

    fun settle(target: Float, velocity: Float = 0f) {
        scope.launch { launcher.animateTo(target, settleSpec, initialVelocity = velocity) }
    }

    BackHandler(enabled = openApp != null || launcherVisible) {
        if (openApp != null) openApp = null else settle(0f)
    }

    Box(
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
        Wallpaper(Modifier.fillMaxSize())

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
                }
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            HorizontalPager(state = pager, userScrollEnabled = !launcherVisible, modifier = Modifier.fillMaxSize()) { page ->
                when (page) {
                    0 -> ClockFace()
                    else -> HomeFace(home)
                }
            }
            PageDots(
                count = FACE_COUNT,
                current = pager.currentPage,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp),
            )
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp)
                    .size(width = 120.dp, height = 5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White.copy(alpha = 0.5f)),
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
                    .background(Color.Black.copy(alpha = 0.35f))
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
                                    .background(HdColors.Background.copy(alpha = 0.55f))
                                    .windowInsetsPadding(WindowInsets.safeDrawing),
                            ) {
                                when (app) {
                                    AppId.Home -> HomeScreen(home)
                                    else -> ComingSoon(app)
                                }
                                BackButton(onClick = { openApp = null }, modifier = Modifier.padding(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BackButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        "‹  Apps",
        style = MaterialTheme.typography.labelLarge,
        modifier = modifier
            .pressable(onClick = onClick)
            .glass(RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

@Composable
private fun PageDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(count) { i ->
            Box(
                Modifier
                    .size(if (i == current) 8.dp else 7.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = if (i == current) 0.95f else 0.35f)),
            )
        }
    }
}
