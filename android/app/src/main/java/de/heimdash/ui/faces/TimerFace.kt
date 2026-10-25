package de.heimdash.ui.faces

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.KitchenTimer
import de.heimdash.data.TimerPhase
import de.heimdash.data.caption
import de.heimdash.data.clockText
import de.heimdash.ui.components.LocalReducedMotion
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.HeimDashTheme
import de.heimdash.ui.theme.InterDisplay
import kotlinx.coroutines.delay
import java.time.Duration
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val TimerOrange = Color(0xFFFF9F0A)
private val TickDim = Color(0xFF2C2C2E)
private const val TICKS = 60

/** Ein Teilstrich: äußeres und inneres Ende, in Prozent der Bühnenseite. */
private data class Tick(val outer: Offset, val inner: Offset)

/**
 * 60 Striche entlang eines abgerundeten Quadrats, Strich 0 oben in der Mitte, dann im Uhrzeigersinn.
 * Gleiche Bogenlänge zwischen den Strichen, damit die Lücken an den Ecken so groß sind wie an den Geraden.
 * Jeder Strich zeigt von seinem Punkt auf der Kontur zur Mitte (Normale). Geometrie nach HouseView.
 */
private val ring: List<Tick> = run {
    val inset = 2.4f
    val r = 22f
    val length = 4.6f
    val far = 100f - inset
    val straight = far - inset - 2 * r
    val quarter = (PI * r / 2).toFloat()
    // Segmente: Gerade (Start, Richtung, Normale) oder Viertelkreis (Mittelpunkt, Startwinkel)
    data class Seg(val arc: Boolean, val x: Float, val y: Float, val dx: Float, val dy: Float, val from: Float, val len: Float)
    val segs = listOf(
        Seg(false, 50f, inset, 1f, 0f, 0f, straight / 2),
        Seg(true, far - r, inset + r, 0f, 0f, -90f, quarter),
        Seg(false, far, inset + r, 0f, 1f, 0f, straight),
        Seg(true, far - r, far - r, 0f, 0f, 0f, quarter),
        Seg(false, far - r, far, -1f, 0f, 0f, straight),
        Seg(true, inset + r, far - r, 0f, 0f, 90f, quarter),
        Seg(false, inset, far - r, 0f, -1f, 0f, straight),
        Seg(true, inset + r, inset + r, 0f, 0f, 180f, quarter),
        Seg(false, inset + r, inset, 1f, 0f, 0f, straight / 2),
    )
    val perimeter = segs.sumOf { it.len.toDouble() }.toFloat()
    List(TICKS) { i ->
        var rest = i * perimeter / TICKS
        val seg = segs.first { s -> (rest <= s.len + 1e-4f).also { if (!it) rest -= s.len } }
        val (p, n) = if (seg.arc) {
            val theta = Math.toRadians((seg.from + rest / seg.len * 90f).toDouble())
            val c = cos(theta).toFloat()
            val s = sin(theta).toFloat()
            Offset(seg.x + r * c, seg.y + r * s) to Offset(-c, -s)
        } else {
            // Normale der Geraden zeigt nach innen: Richtung um 90° gegen den Uhrzeigersinn gedreht.
            Offset(seg.x + seg.dx * rest, seg.y + seg.dy * rest) to Offset(-seg.dy, seg.dx)
        }
        Tick(p, p + n * length)
    }
}

/**
 * Tick-Ring: [lit] Striche (auch gebrochen) leuchten, gezählt von oben im Uhrzeigersinn. Die Zeit
 * verbraucht sich damit gegen den Uhrzeigersinn. Der angebrochene Strich blendet weich aus.
 * [reveal] (0..1) lässt den Ring beim Erscheinen einmal herumlaufen.
 */
@Composable
private fun TickRing(lit: () -> Float, reveal: () -> Float, modifier: Modifier) {
    Canvas(modifier) {
        val unit = size.minDimension / 100f
        val width = 1.15f * unit
        val count = lit()
        val shown = reveal() * TICKS
        ring.forEachIndexed { i, tick ->
            val on = (count - i).coerceIn(0f, 1f)
            val appear = (shown - i).coerceIn(0f, 1f)
            val color = androidx.compose.ui.graphics.lerp(TickDim, TimerOrange, on)
            drawLine(
                color.copy(alpha = appear),
                tick.outer * unit,
                tick.inner * unit,
                strokeWidth = width,
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * Timer-Anzeige wie bei HouseView: schwarz, Tick-Ring im abgerundeten Quadrat, große Restzeit
 * mit festen Ziffernbreiten und darunter die Dauer in kleinen orangen Großbuchstaben.
 */
@Composable
fun TimerFace(timer: KitchenTimer, modifier: Modifier = Modifier, background: Color = Color.Black) {
    val reduced = LocalReducedMotion.current
    var now by remember { mutableStateOf(java.time.Instant.now()) }
    LaunchedEffect(timer.phase) {
        while (true) {
            now = java.time.Instant.now()
            timer.tick(now)
            delay(1000L - now.toEpochMilli() % 1000L)
        }
    }
    val remaining = timer.remaining(now)
    val total = timer.duration.toMillis().coerceAtLeast(1)
    val target = when (timer.phase) {
        TimerPhase.Idle -> 0f
        // Aufrunden wie bei HouseView: ceil(60 · Rest / Dauer); verlängerte Timer behalten den vollen Ring.
        else -> (TICKS * remaining.toMillis().toFloat() / total).coerceAtMost(TICKS.toFloat())
    }
    // Zwischen den Sekunden gleitet der Ring linear weiter, statt Strich für Strich zu springen.
    val lit by animateFloatAsState(target, if (reduced) tween(0) else tween(1000, easing = LinearEasing), label = "lit")
    val reveal = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(timer.runId) {
        if (!reduced) {
            reveal.snapTo(0f)
            reveal.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
        }
    }

    Box(modifier.fillMaxSize().background(background), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.padding(24.dp).aspectRatio(1f), contentAlignment = Alignment.Center) {
            val side = maxWidth.value
            TickRing({ lit }, { reveal.value }, Modifier.fillMaxSize())
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    remaining.clockText(),
                    fontFamily = InterDisplay,
                    fontWeight = FontWeight.Medium,
                    fontSize = (side * if (remaining.toHours() > 0) 0.2f else 0.27f).sp,
                    lineHeight = (side * 0.3f).sp,
                    letterSpacing = (-0.02).em,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    color = Color.White,
                )
                Text(
                    when (timer.phase) {
                        TimerPhase.Paused -> "PAUSIERT · ${timer.duration.caption()}"
                        TimerPhase.Idle -> "BEREIT"
                        TimerPhase.Active -> timer.duration.caption()
                    },
                    fontSize = (side * 0.042f).sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.12.em,
                    color = TimerOrange,
                )
            }
        }
    }
}

private val presets = listOf(1L, 3L, 5L, 10L, 15L, 30L)

/** Timer-App: Vorwahlen zum Starten, beim Laufen der Ring mit Pause und Abbrechen. */
@Composable
fun TimerApp(timer: KitchenTimer, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize()) {
        if (timer.phase == TimerPhase.Idle) {
            Column(
                Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                Text("Timer stellen", fontSize = 34.sp, fontWeight = FontWeight.Bold)
                presets.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        row.forEach { minutes ->
                            Box(
                                Modifier
                                    .size(140.dp)
                                    .pressable(pressedScale = 0.9f) { timer.start(Duration.ofMinutes(minutes)) }
                                    .glass(CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("$minutes", fontFamily = InterDisplay, fontSize = 48.sp, fontWeight = FontWeight.Medium, lineHeight = 50.sp)
                                    Text("MIN", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.12.em, color = TimerOrange)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            TimerFace(timer, Modifier.padding(top = 40.dp, bottom = 110.dp), background = Color.Transparent)
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 36.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                TimerButton("Abbrechen", Color(0xFF3A3A3C)) { timer.cancel() }
                if (timer.phase == TimerPhase.Active) {
                    TimerButton("Pause", TimerOrange.copy(alpha = 0.3f), icon = R.drawable.ic_pause) { timer.pause() }
                } else {
                    TimerButton("Weiter", TimerOrange.copy(alpha = 0.3f), icon = R.drawable.ic_play_arrow) { timer.resume() }
                }
            }
        }
    }
}

@Composable
private fun TimerButton(label: String, fill: Color, icon: Int? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .pressable(onClick = onClick)
            .background(fill, RoundedCornerShape(32.dp))
            .padding(horizontal = 32.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(24.dp))
        Text(label, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Preview(name = "Timer", device = "spec:width=1280dp,height=800dp,dpi=320")
@Composable
private fun TimerFacePreview() {
    HeimDashTheme { TimerFace(KitchenTimer().apply { start(Duration.ofMinutes(15)) }) }
}
