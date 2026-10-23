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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import de.homedash.R
import de.homedash.ui.components.glass
import de.homedash.ui.components.pressable
import de.homedash.ui.faces.rememberNow
import de.homedash.ui.theme.HdColors
import de.homedash.ui.theme.InterDisplay
import de.homedash.ui.theme.LocalDimens
import de.homedash.ui.theme.SizeClass
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class AppId(val label: String, @DrawableRes val icon: Int, val top: Color, val bottom: Color) {
    Home("Home", R.drawable.ic_home, Color(0xFFFFB347), Color(0xFFF07B1E)),
    Cameras("Kameras", R.drawable.ic_videocam, Color(0xFF5E6878), Color(0xFF2E3440)),
    Recipes("Rezepte", R.drawable.ic_restaurant, Color(0xFFFF7A6B), Color(0xFFE0434F)),
    Calendar("Kalender", R.drawable.ic_calendar_month, Color(0xFFFF6B8B), Color(0xFFD9365E)),
    Lists("Listen", R.drawable.ic_checklist, Color(0xFF6FD08C), Color(0xFF2FA35A)),
    Timer("Timer", R.drawable.ic_timer, Color(0xFFFFC94D), Color(0xFFF29A0C)),
    Music("Musik", R.drawable.ic_music_note, Color(0xFFC77DFF), Color(0xFF8B3FD9)),
    Settings("Einstellungen", R.drawable.ic_settings, Color(0xFF9AA3B2), Color(0xFF5C6676)),
}

/** Gemeinsamer Federverlauf für Icon → App und zurück. */
@OptIn(ExperimentalSharedTransitionApi::class)
val appBoundsTransform = BoundsTransform { _, _ ->
    spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = Rect.VisibilityThreshold)
}

private val headerDate = DateTimeFormatter.ofPattern("EEEE, d. MMM", Locale.GERMAN)
private val headerTime = DateTimeFormatter.ofPattern("HH:mm")

/** Startbildschirm: Datum oben links, App-Icons links, Widgets rechts. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AppGrid(
    onOpen: (AppId) -> Unit,
    sharedScope: SharedTransitionScope,
    animatedScope: AnimatedVisibilityScope,
    modifier: Modifier = Modifier,
) {
    val dimens = LocalDimens.current
    val now by rememberNow()
    val showWidgets = dimens.sizeClass >= SizeClass.Medium
    Row(modifier.fillMaxSize().padding(horizontal = dimens.gutter * 2, vertical = dimens.gutter * 1.5f)) {
        Column(Modifier.weight(1f)) {
            Text(now.format(headerDate).uppercase(Locale.GERMAN), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.06.em, color = HdColors.TextSecondary)
            Text(now.format(headerTime), fontFamily = InterDisplay, fontSize = 40.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(dimens.gap * 2))
            Column(verticalArrangement = Arrangement.spacedBy(dimens.gap * 2)) {
                AppId.entries.chunked(dimens.appColumns).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(dimens.gap * 1.5f)) {
                        row.forEach { app -> AppIcon(app, onOpen, sharedScope, animatedScope) }
                    }
                }
            }
        }
        if (showWidgets) {
            Column(
                Modifier.width(360.dp).padding(start = dimens.gap),
                verticalArrangement = Arrangement.spacedBy(dimens.gap),
            ) {
                WeatherWidget()
                NowPlayingWidget()
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun AppIcon(
    app: AppId,
    onOpen: (AppId) -> Unit,
    sharedScope: SharedTransitionScope,
    animatedScope: AnimatedVisibilityScope,
) {
    val size = LocalDimens.current.appIconSize
    Column(Modifier.width(size + 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        with(sharedScope) {
            Box(
                Modifier
                    .size(size)
                    .sharedBounds(
                        rememberSharedContentState(key = "app-${app.name}"),
                        animatedVisibilityScope = animatedScope,
                        boundsTransform = appBoundsTransform,
                    )
                    .pressable(pressedScale = 0.9f, onClick = { onOpen(app) })
                    .clip(RoundedCornerShape(size * 0.24f))
                    .background(Brush.verticalGradient(listOf(app.top, app.bottom))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(app.icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.5f))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(app.label, fontSize = 15.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 1)
    }
}

@Composable
private fun WeatherWidget() {
    Column(
        Modifier
            .fillMaxWidth()
            .height(190.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF2E6CC0), Color(0xFF5A97DE))))
            .padding(20.dp),
    ) {
        Text("Zuhause", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Text("14°", fontFamily = InterDisplay, fontWeight = FontWeight.Light, fontSize = 60.sp, lineHeight = 64.sp)
        Spacer(Modifier.weight(1f))
        Icon(painterResource(R.drawable.ic_partly_cloudy_day), null, tint = Color.White, modifier = Modifier.size(24.dp))
        Text("Leicht bewölkt · H: 16° T: 9°", fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun NowPlayingWidget() {
    Row(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(28.dp))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.linearGradient(listOf(Color(0xFFFF8A65), Color(0xFF7E57C2)))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_music_note), null, tint = Color.White, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Nichts läuft", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text("Küche · Lautsprecher", fontSize = 15.sp, color = HdColors.TextSecondary)
        }
        Icon(painterResource(R.drawable.ic_play_arrow), null, tint = Color.White, modifier = Modifier.size(34.dp))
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
        Text(app.label, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text("Kommt in einem der nächsten Schritte.", fontSize = 17.sp, color = Color.White.copy(alpha = 0.6f))
    }
}
