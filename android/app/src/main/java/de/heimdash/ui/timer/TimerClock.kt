package de.heimdash.ui.timer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import de.heimdash.data.TimerEntry
import de.heimdash.data.clockText
import kotlinx.coroutines.delay
import java.time.Instant

/**
 * Uhr für Timeranzeigen in Epoch-Millisekunden, viermal pro Sekunde, damit jede Anzeige ihren Sekundenwechsel
 * höchstens eine Viertelsekunde zu spät zeigt. Nur in Zeichen-Lambdas lesen: dann wird pro Tick nur neu
 * gezeichnet und nichts neu komponiert.
 */
@Composable
fun rememberTimerClock(): State<Long> = produceState(System.currentTimeMillis()) {
    while (true) {
        value = System.currentTimeMillis()
        delay(250)
    }
}

/** Restzeit als Text, beim Zeichnen aus [clock] berechnet. Die Breite reicht für die längste Anzeige. */
@Composable
fun LiveTime(entry: TimerEntry, clock: State<Long>, style: TextStyle, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val long = entry.duration.toHours() > 0
    val box = remember(style, long) { measurer.measure(if (long) "00:00:00" else "00:00", style).size }
    val size = with(density) { androidx.compose.ui.unit.DpSize(box.width.toDp(), box.height.toDp()) }
    Canvas(modifier.size(size)) {
        val layout = measurer.measure(entry.remaining(Instant.ofEpochMilli(clock.value)).clockText(), style)
        drawText(layout, topLeft = Offset((this.size.width - layout.size.width) / 2f, 0f))
    }
}
