package de.homedash.ui.launcher

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.homedash.R
import de.homedash.ui.components.pressable
import de.homedash.ui.theme.LocalDimens

enum class AppId(val label: String, @DrawableRes val icon: Int, val top: Color, val bottom: Color) {
    Home("Home", R.drawable.ic_home, Color(0xFFFFB347), Color(0xFFF07B1E)),
    Cameras("Kameras", R.drawable.ic_videocam, Color(0xFF5E6878), Color(0xFF2E3440)),
    Recipes("Rezepte", R.drawable.ic_restaurant, Color(0xFFFF7A6B), Color(0xFFE0434F)),
    Calendar("Kalender", R.drawable.ic_calendar_month, Color(0xFFFF6B8B), Color(0xFFD9365E)),
    Lists("Listen", R.drawable.ic_checklist, Color(0xFF6FD08C), Color(0xFF2FA35A)),
    Timer("Timer", R.drawable.ic_timer, Color(0xFFFFC94D), Color(0xFFF29A0C)),
    Settings("Einstellungen", R.drawable.ic_settings, Color(0xFF9AA3B2), Color(0xFF5C6676)),
}

/** Gemeinsamer Federverlauf für Icon → App und zurück. */
@OptIn(ExperimentalSharedTransitionApi::class)
val appBoundsTransform = BoundsTransform { _, _ ->
    spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = Rect.VisibilityThreshold)
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AppGrid(
    onOpen: (AppId) -> Unit,
    sharedScope: SharedTransitionScope,
    animatedScope: AnimatedVisibilityScope,
    modifier: Modifier = Modifier,
) {
    val dimens = LocalDimens.current
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(verticalArrangement = Arrangement.spacedBy(dimens.gap * 2)) {
            AppId.entries.chunked(dimens.appColumns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(dimens.gap * 2)) {
                    row.forEach { app ->
                        Column(
                            Modifier.width(dimens.appIconSize + 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            with(sharedScope) {
                                Box(
                                    Modifier
                                        .size(dimens.appIconSize)
                                        .sharedBounds(
                                            rememberSharedContentState(key = "app-${app.name}"),
                                            animatedVisibilityScope = animatedScope,
                                            boundsTransform = appBoundsTransform,
                                        )
                                        .pressable(pressedScale = 0.9f, onClick = { onOpen(app) })
                                        .clip(CircleShape)
                                        .background(Brush.verticalGradient(listOf(app.top, app.bottom))),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painterResource(app.icon),
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(dimens.appIconSize * 0.46f),
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                app.label,
                                style = MaterialTheme.typography.labelMedium,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ComingSoon(app: AppId, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(app.icon), contentDescription = null, tint = app.top, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(16.dp))
        Text(app.label, style = MaterialTheme.typography.headlineLarge)
        Text("Kommt in einem der nächsten Schritte.", style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.6f))
    }
}
