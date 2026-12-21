package de.heimdash.ui.faces

import de.heimdash.ui.AppText
import de.heimdash.R
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import de.heimdash.data.TimerEntry
import de.heimdash.data.TimerPhase
import de.heimdash.data.caption
import de.heimdash.data.clockText
import de.heimdash.ui.components.LocalReducedMotion
import de.heimdash.ui.theme.HeimDashTheme
import de.heimdash.ui.theme.InterDisplay
import java.time.Duration
import java.time.Instant
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import de.heimdash.ui.theme.Inter

internal val TimerOrange = Color(0xFFFF9F0A)
private val TickDim = Color(0xFF2C2C2E)
internal const val TICKS = 60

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
 * Tick-Ring: Striche schalten einzeln vollständig an oder aus, ohne weiche Zwischenfarben.
 * Die Zeit verbraucht sich gegen den Uhrzeigersinn.
 * [reveal] (0..1) lässt den Ring beim Erscheinen einmal herumlaufen. Beide werden erst beim Zeichnen gelesen.
 */
internal fun DrawScope.drawTickRing(lit: Float, reveal: Float = 1f, color: Color = TimerOrange) {
    val unit = size.minDimension / 100f
    val width = 1.15f * unit
    val shown = reveal * TICKS
    val origin = Offset((size.width - size.minDimension) / 2f, (size.height - size.minDimension) / 2f)
    ring.forEachIndexed { i, tick ->
        if (shown < i + 1) return@forEachIndexed
        drawLine(
            if (lit > i) color else TickDim,
            origin + tick.outer * unit,
            origin + tick.inner * unit,
            strokeWidth = width,
            cap = StrokeCap.Round,
        )
    }
}

/**
 * Timer-Zifferblatt wie bei HouseView: Tick-Ring im abgerundeten Quadrat, große Restzeit mit festen
 * Ziffernbreiten und darunter die Dauer bzw. der Name in kleinen orangen Großbuchstaben. Restzeit und Ring
 * werden aus [clock] erst beim Zeichnen gelesen; pro Sekunde wird nur neu gezeichnet, nicht neu komponiert.
 */
@Composable
fun TimerDial(entry: TimerEntry, clock: State<Long>, modifier: Modifier = Modifier, compact: Boolean = false) {
    val reduced = LocalReducedMotion.current
    val measurer = rememberTextMeasurer()
    val reveal = remember(entry.id) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(entry.id) {
        if (!reduced) reveal.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
    }
    val caption = when (entry.phase) {
        TimerPhase.Paused -> "PAUSIERT"
        TimerPhase.Ringing -> "ABGELAUFEN"
        TimerPhase.Running -> entry.name?.let(de.heimdash.data.TimerEmoji::label)?.uppercase() ?: entry.duration.caption()
    }
    Canvas(modifier.aspectRatio(1f).semantics {
        contentDescription = "${entry.name ?: AppText.get(R.string.face_timer)}: ${entry.remaining(Instant.ofEpochMilli(clock.value)).clockText()}"
    }) {
        val now = Instant.ofEpochMilli(clock.value)
        drawTickRing(if (entry.phase == TimerPhase.Ringing) TICKS.toFloat() else TICKS * entry.fraction(now), reveal.value, if (entry.phase == TimerPhase.Paused) TimerOrange.copy(alpha = 0.55f) else TimerOrange)
        val side = size.minDimension
        val time = measurer.measure(
            entry.remaining(now).clockText(),
            TextStyle(
                fontFamily = InterDisplay,
                fontWeight = FontWeight.Medium,
                fontSize = (side * if (entry.remaining(now).toHours() > 0) 0.2f else 0.27f).toSp(),
                letterSpacing = (-0.02).em,
                fontFeatureSettings = "tnum",
                color = Color.White,
            ),
        )
        val label = if (compact) null else measurer.measure(
            caption,
            TextStyle(fontFamily = Inter, fontSize = (side * 0.042f).toSp(), fontWeight = FontWeight.SemiBold, letterSpacing = 0.12.em, color = TimerOrange),
            maxLines = 1,
        )
        val top = (size.height - time.size.height - (label?.size?.height ?: 0)) / 2f
        drawText(time, topLeft = Offset((size.width - time.size.width) / 2f, top))
        label?.let { drawText(it, topLeft = Offset((size.width - it.size.width) / 2f, top + time.size.height)) }
    }
}

@Preview(name = "Timer", device = "spec:width=1280dp,height=800dp,dpi=320")
@Composable
private fun TimerDialPreview() {
    val clock = remember { mutableLongStateOf(0L) }
    HeimDashTheme {
        TimerDial(
            TimerEntry(1, "Pizza", Duration.ofMinutes(15), Duration.ofMinutes(15), TimerPhase.Running, Instant.ofEpochMilli(600_000)),
            clock,
            Modifier.padding(24.dp),
        )
    }
}
