package de.heimdash.ui.launcher

import de.heimdash.AppLanguage

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.HouseholdProfile
import de.heimdash.data.Profile
import de.heimdash.data.ProfilePhotos
import de.heimdash.data.ProfileStore
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.InterDisplay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import de.heimdash.ui.theme.Inter

private val greetingShadow = Shadow(Color.Black.copy(alpha = 0.3f), Offset(0f, 1f), 8f)

/** Tageszeitabhängige Begrüßung wie bei HomeView. */
fun greeting(now: LocalDateTime): String = when (now.hour) {
    in 5..10 -> "Guten Morgen"
    in 11..16 -> "Guten Tag"
    in 17..21 -> "Guten Abend"
    else -> "Gute Nacht"
}

/** „GUTEN MORGEN, ANNA“ in einer Zeile wie bei Apple; beim Profilwechsel blendet der Name über. */
@Composable
fun Greeting(now: LocalDateTime, profile: Profile, modifier: Modifier = Modifier) {
    val style = TextStyle(
        fontFamily = Inter,
        shadow = greetingShadow, fontSize = 26.sp, lineHeight = 30.sp,
        fontWeight = FontWeight.SemiBold, letterSpacing = 0.03.em, color = Color.White.copy(alpha = 0.9f),
    )
    Row(modifier) {
        Text(greeting(now).uppercase(AppLanguage.locale) + ", ", style = style, maxLines = 1)
        AnimatedContent(profile, transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(160)) }, label = "name") {
            Text(it.displayName.uppercase(AppLanguage.locale), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Entschlüsseltes Profilbild; lädt im Hintergrund, bis dahin `null`. */
@Composable
fun rememberProfilePhoto(profile: Profile): ImageBitmap? {
    val context = LocalContext.current
    val photos = remember { ProfilePhotos.of(context) }
    val name = profile.photo
    val photo by produceState(name?.let(photos::cached)?.asImageBitmap(), name) {
        value = name?.let { photos.cached(it) ?: withContext(Dispatchers.IO) { photos.load(it) } }?.asImageBitmap()
    }
    return photo
}

/** Runder Avatar: Bild, sonst Initialen auf einem Verlauf in der Farbe des Profils. */
@Composable
fun ProfileAvatar(profile: Profile, size: Dp, modifier: Modifier = Modifier) {
    val photo = rememberProfilePhoto(profile)
    Box(
        modifier
            .size(size)
            .softShadow(corner = size / 2, blur = size * 0.18f, alpha = 0.45f)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(lerp(profile.color, Color.White, 0.35f), profile.color, lerp(profile.color, Color.Black, 0.18f))))
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.05f))), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (photo != null) {
            Image(photo, contentDescription = profile.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else if (profile.id == HouseholdProfile.id) {
            Icon(painterResource(R.drawable.ic_home), contentDescription = profile.name, tint = Color.White, modifier = Modifier.size(size * 0.5f))
        } else {
            Text(
                profile.initials,
                fontFamily = InterDisplay,
                fontSize = (size.value * (if (profile.initials.length > 1) 0.34f else 0.42f)).sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                style = TextStyle(fontFamily = Inter, shadow = Shadow(Color.Black.copy(alpha = 0.2f), Offset(0f, 2f), 6f)),
            )
        }
    }
}

/**
 * Profilwahl: Die anderen Profile ploppen nacheinander wie Blasen an festen Plätzen in einem Viertelkreis
 * links unter dem Avatar auf. [anchorEnd] und [anchorTop] sind die Mitte des Avatars in der Kopfzeile,
 * gemessen von rechts und von oben. Antippen meldet an, Tippen daneben schließt.
 */
@Composable
fun BoxScope.ProfileFan(
    store: ProfileStore,
    open: Boolean,
    onClose: () -> Unit,
    anchorEnd: Dp,
    anchorTop: () -> Dp,
    avatarSize: Dp,
) {
    val others = store.profiles.filter { it.id != store.active.id }
    val progress = remember(store.profiles) { store.profiles.associate { it.id to Animatable(0f) } }
    val scrim by animateFloatAsState(if (open) 1f else 0f, tween(if (open) 260 else 220), label = "scrim")
    LaunchedEffect(open) {
        others.forEachIndexed { i, profile ->
            val anim = progress.getValue(profile.id)
            launch {
                if (open) {
                    delay(i * 45L)
                    anim.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 420f))
                } else {
                    delay((others.size - 1 - i) * 25L)
                    anim.animateTo(0f, tween(140))
                }
            }
        }
    }
    if (scrim < 0.01f && !open) return
    // Erst hier gelesen: Solange die Profilwahl zu ist, hängt nichts an der Scrollposition.
    val anchorTop = anchorTop()

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = scrim }
            .background(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.4f), Color.Black.copy(alpha = 0.22f))))
            .pointerInput(Unit) { detectTapGestures { onClose() } },
    )
    val itemSize = 84.dp
    val slotWidth = 130.dp
    val radius = 380.dp
    others.forEachIndexed { i, profile ->
        val p = progress.getValue(profile.id).value
        // Von links (180°) bis gerade nach unten (90°), gleichmäßig verteilt.
        val angle = PI * (1.0 - 0.5 * i / (others.size - 1).coerceAtLeast(1))
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = anchorEnd - slotWidth / 2, top = anchorTop - itemSize / 2)
                .width(slotWidth)
                // Fester Platz; die Blase ploppt dort nur federnd auf.
                .offset {
                    val r = radius.toPx()
                    IntOffset((cos(angle) * r).roundToInt(), (sin(angle) * r).roundToInt())
                }
                .graphicsLayer {
                    alpha = (p * 2f).coerceIn(0f, 1f)
                    scaleX = p
                    scaleY = p
                },
        ) {
            ProfileAvatar(
                profile, itemSize,
                Modifier.pressable(pressedScale = 0.88f) {
                    store.signIn(profile)
                    onClose()
                },
            )
            Spacer(Modifier.height(8.dp))
            Text(
                profile.displayName, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = Inter, shadow = greetingShadow),
            )
        }
    }
    // Der eigene Avatar liegt über dem Abdunkeln, leicht vergrößert und mit hellem Ring.
    ProfileAvatar(
        store.active, avatarSize,
        Modifier
            .align(Alignment.TopEnd)
            .padding(end = anchorEnd - avatarSize / 2, top = anchorTop - avatarSize / 2)
            .graphicsLayer {
                alpha = scrim
                scaleX = 1f + 0.12f * scrim
                scaleY = 1f + 0.12f * scrim
            }
            .border(3.dp, Color.White.copy(alpha = 0.9f * scrim), CircleShape)
            .pressable(onClick = onClose),
    )
}
