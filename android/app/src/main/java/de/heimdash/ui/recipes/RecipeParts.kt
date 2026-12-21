package de.heimdash.ui.recipes

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import de.heimdash.assistant.VoicePrefs
import de.heimdash.ui.components.SquircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.recipes.FoodImage
import de.heimdash.data.recipes.ImageRequest
import de.heimdash.data.recipes.RecipeImages
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.Inter

/** Akzentfarbe der Rezepte-App, wie ihr Symbol im Launcher. */
val RecipeAccent = Color(0xFFFF7A6B)
val RecipeAccentDark = Color(0xFFE0434F)
val CookGreen = Color(0xFF30D158)
val OvenOrange = Color(0xFFFF9F0A)
val StoveBlue = Color(0xFF64D2FF)
val SoftWhite = Color.White.copy(alpha = 0.62f)

/**
 * Bild eines Gerichts mit weichem Einblenden. Ohne Bild ein warmer Verlauf mit Besteck. [onLoaded] meldet den
 * Dateinamen, damit Karte und Rezept das Bild behalten.
 */
@Composable
fun FoodPicture(request: ImageRequest, modifier: Modifier = Modifier, onLoaded: (FoodImage) -> Unit = {}) {
    var image by remember(request.title, request.file) { mutableStateOf<FoodImage?>(null) }
    val cached = remember(request.title, request.file) { RecipeImages.cached(request) }
    LaunchedEffect(request) {
        RecipeImages.load(request)?.let {
            image = it
            onLoaded(it)
        }
    }
    Box(modifier) {
        val bitmap = image?.bitmap ?: cached
        Crossfade(bitmap, animationSpec = tween(260), label = "food") { b ->
            // Gute Filterung, weil die Bilder oft größer gezogen werden, als sie gespeichert sind.
            if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, filterQuality = FilterQuality.High)
            else FoodPlaceholder(request.title, Modifier.fillMaxSize())
        }
    }
}

@Composable
fun FoodPlaceholder(seed: String, modifier: Modifier = Modifier) {
    val (light, dark) = Warm[Math.floorMod(seed.hashCode(), Warm.size)]
    Box(
        modifier.drawWithCache {
            val base = Brush.linearGradient(listOf(light, dark), Offset.Zero, Offset(size.width, size.height))
            val glow = Brush.radialGradient(listOf(Color.White.copy(alpha = 0.24f), Color.Transparent), Offset(size.width * 0.25f, size.height * 0.2f), size.maxDimension * 0.8f)
            onDrawBehind {
                drawRect(base)
                drawRect(glow)
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_restaurant), null, tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.layout { m, c ->
                val side = (minOf(c.maxWidth, c.maxHeight) * 0.3f).toInt().coerceAtLeast(1)
                val p = m.measure(c.copy(minWidth = side, maxWidth = side, minHeight = side, maxHeight = side))
                layout(p.width, p.height) { p.place(0, 0) }
            },
        )
    }
}

private val Warm = listOf(
    Color(0xFFFF9A62) to Color(0xFFC2410C),
    Color(0xFFFF7A6B) to Color(0xFFB3263A),
    Color(0xFFF5C35B) to Color(0xFFB7791F),
    Color(0xFF8BD17C) to Color(0xFF2F7A3A),
    Color(0xFFE39BFF) to Color(0xFF7A2E9E),
    Color(0xFF6CC6C0) to Color(0xFF1D6E70),
)

/** Kleine Kennzahl: Symbol und Text, z. B. Uhr + „35 min“. */
@Composable
fun Fact(@DrawableRes icon: Int, text: String, color: Color = SoftWhite, size: Int = 15) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, tint = color, modifier = Modifier.size((size + 3).dp))
        Spacer(Modifier.width(5.dp))
        Text(text, fontSize = size.sp, color = color, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Aufwand als 1–3 Punkte. */
@Composable
fun Difficulty(level: Int, color: Color = SoftWhite, dot: Dp = 8.dp) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(3) { i ->
            Box(Modifier.size(dot).clip(CircleShape).background(if (i < level) color else color.copy(alpha = 0.22f)))
        }
        Spacer(Modifier.width(4.dp))
        Text(when (level) { 1 -> "einfach"; 2 -> "mittel"; else -> "aufwendig" }, fontSize = 15.sp, color = color, fontWeight = FontWeight.Medium)
    }
}

/** Großer Knopf in Kapselform. */
@Composable
fun PillButton(
    label: String,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    color: Color = RecipeAccent,
    filled: Boolean = true,
    big: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val content = if (filled) Color.White else color
    Row(
        modifier
            .clip(CircleShape)
            .background(if (filled) color.copy(alpha = if (enabled) 1f else 0.35f) else color.copy(alpha = 0.16f))
            .pressable(pressedScale = 0.95f) { if (enabled) onClick() }
            .padding(horizontal = if (big) 30.dp else 20.dp, vertical = if (big) 18.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(painterResource(icon), null, tint = content, modifier = Modifier.size(if (big) 26.dp else 20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(label, fontSize = if (big) 21.sp else 16.sp, fontWeight = FontWeight.SemiBold, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Runder Knopf mit Symbol oder Text. [label] sagt der Screenreader an. Die Tippfläche ist immer mindestens 48 dp;
 * ein kleineres [size] verkleinert nur den sichtbaren Kreis.
 */
@Composable
fun RoundIcon(
    @DrawableRes icon: Int?,
    label: String,
    modifier: Modifier = Modifier,
    text: String? = null,
    size: Dp = 48.dp,
    color: Color = Color.White.copy(alpha = 0.14f),
    tint: Color = Color.White,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .size(size.coerceAtLeast(MinTouch))
            .semantics(mergeDescendants = true) {
                contentDescription = label
                role = Role.Button
            }
            .clip(CircleShape)
            .pressable(pressedScale = 0.88f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(size).clip(CircleShape).background(color).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
            if (icon != null) Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(size * 0.5f))
            else if (text != null) Text(text, fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold, color = tint)
        }
    }
}

/** Kleinste Tippfläche für Knöpfe. */
val MinTouch = 48.dp

/** − Zahl + für Portionen. */
@Composable
fun ServingsStepper(value: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.10f)).padding(2.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIcon(null, stringResource(R.string.rec_one_less), text = "−", size = 40.dp) { onChange((value - 1).coerceAtLeast(1)) }
        Text(pluralStringResource(R.plurals.rec_n_servings, value, value), Modifier.padding(horizontal = 10.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
        RoundIcon(null, stringResource(R.string.rec_one_more), text = "+", size = 40.dp) { onChange((value + 1).coerceAtMost(20)) }
    }
}

/**
 * Wakeword für Hinweise wie „Oder sag: „Okay Nabu, …““, aus den Spracheinstellungen gelesen; null, solange das
 * Wakeword aus ist (dann gibt es keinen Hinweis).
 */
@Composable
fun rememberWakePhrase(): String? {
    val context = LocalContext.current
    return remember { VoicePrefs.wake(context).takeIf { it.enabled }?.label }
}

/**
 * Weiche Scrollkanten für Listen auf durchscheinendem Grund (Glasflächen), wo [de.heimdash.ui.components.softEdges]
 * kein passendes Hintergrundbild hat: Der Inhalt blendet oben und unten über [edge] aus, solange es dort weitergeht.
 * Ohne Scrollweg bleibt es eine normale Ebene ohne Zwischenpuffer.
 */
fun Modifier.scrollFade(state: ScrollState, edge: Dp = 28.dp): Modifier = this
    .graphicsLayer { compositingStrategy = if (state.maxValue > 0) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
    .drawWithContent {
        drawContent()
        if (state.maxValue <= 0) return@drawWithContent
        val e = edge.toPx()
        if (state.value > 0) drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = e), blendMode = BlendMode.DstIn)
        if (state.canScrollForward) drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height - e, endY = size.height), blendMode = BlendMode.DstIn)
    }

@Composable
fun SectionHeading(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(bottom = 10.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

val CardShape = SquircleShape(28.dp)

/** Symbol zu einem Gerät: Ofen, Herd, Kühlschrank. */
@DrawableRes
fun resourceIcon(resource: de.heimdash.data.recipes.Resource): Int = when (resource) {
    de.heimdash.data.recipes.Resource.Oven -> R.drawable.ic_oven
    de.heimdash.data.recipes.Resource.Stove -> R.drawable.ic_flame
    de.heimdash.data.recipes.Resource.Fridge -> R.drawable.ic_snow
}

fun resourceColor(resource: de.heimdash.data.recipes.Resource): Color = when (resource) {
    de.heimdash.data.recipes.Resource.Oven -> OvenOrange
    de.heimdash.data.recipes.Resource.Stove -> StoveBlue
    de.heimdash.data.recipes.Resource.Fridge -> Color(0xFF9FE2FF)
}

/** Passendes Symbol zu einem Timer-Namen („Kartoffeln“ → Topf, „Ofen“ → Ofen), sonst die Stoppuhr. */
@DrawableRes
fun timerIcon(name: String?): Int = when (de.heimdash.data.recipes.RecipeHub.timerKind(name)) {
    de.heimdash.data.recipes.RecipeHub.TimerKind.Oven -> R.drawable.ic_oven
    de.heimdash.data.recipes.RecipeHub.TimerKind.Stove -> R.drawable.ic_flame
    de.heimdash.data.recipes.RecipeHub.TimerKind.Pot -> R.drawable.ic_pot
    de.heimdash.data.recipes.RecipeHub.TimerKind.Cold -> R.drawable.ic_snow
    de.heimdash.data.recipes.RecipeHub.TimerKind.Rest -> R.drawable.ic_schedule
    null -> R.drawable.ic_timer
}

/** Herz zum Favorisieren, gefüllt oder blass. */
@Composable
fun HeartButton(on: Boolean, modifier: Modifier = Modifier, size: Dp = 48.dp, color: Color = Color.Black.copy(alpha = 0.45f), onClick: () -> Unit) {
    RoundIcon(
        R.drawable.ic_favorite, if (on) stringResource(R.string.rec_unfavorite) else stringResource(R.string.rec_favorite), modifier, size = size,
        color = if (on) RecipeAccent.copy(alpha = 0.9f) else color,
        tint = if (on) Color.White else Color.White.copy(alpha = 0.8f), onClick = onClick,
    )
}

/** Bewertung als kleine Sterne. */
@Composable
fun StarLine(rating: Int, size: Dp = 15.dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
        repeat(5) { i -> Icon(painterResource(R.drawable.ic_star), null, tint = if (i < rating) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.2f), modifier = Modifier.size(size)) }
    }
}

/** Runder Knopf mit Symbol und kleiner Beschriftung darunter, für Kopfzeilen. */
@Composable
fun IconAction(@DrawableRes icon: Int, label: String, active: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = MinTouch).clip(CircleShape).background(if (active) Color.White else Color.White.copy(alpha = 0.14f))
            .pressable(pressedScale = 0.92f, onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = if (active) Color.Black else Color.White
        Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(7.dp))
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = tint, maxLines = 1)
    }
}

/** Schlichtes Eingabefeld im Glas-Stil. */
@Composable
fun FieldBox(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    size: Int = 17,
    singleLine: Boolean = true,
    keyboard: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
    onDone: (() -> Unit)? = null,
) {
    Box(modifier.clip(SquircleShape(14.dp)).background(Color.White.copy(alpha = 0.09f)).padding(horizontal = 14.dp, vertical = 11.dp)) {
        if (value.isEmpty()) Text(placeholder, fontSize = size.sp, color = Color.White.copy(alpha = 0.38f), maxLines = 1)
        androidx.compose.foundation.text.BasicTextField(
            value, onChange, singleLine = singleLine,
            textStyle = androidx.compose.ui.text.TextStyle(fontFamily = Inter, fontSize = size.sp, color = Color.White),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(RecipeAccent),
            keyboardOptions = if (onDone != null) keyboard.copy(imeAction = androidx.compose.ui.text.input.ImeAction.Send) else keyboard,
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSend = { onDone?.invoke() }),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
