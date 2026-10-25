package de.heimdash.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.Duration
import java.time.Instant

enum class TimerPhase { Idle, Active, Paused }

/**
 * Ein Küchentimer nach dem Modell der `timer.*`-Entität von Home Assistant:
 * Dauer, Ende (`finishes_at`) solange er läuft, Rest (`remaining`) solange er pausiert.
 */
class KitchenTimer {
    var phase by mutableStateOf(TimerPhase.Idle)
        private set
    var duration: Duration by mutableStateOf(Duration.ofMinutes(15))
        private set
    private var finishesAt: Instant by mutableStateOf(Instant.EPOCH)
    private var pausedRemaining: Duration by mutableStateOf(Duration.ZERO)

    /** Bei jedem Start neu, damit ein geschlossenes Timer-Face beim nächsten Start wiederkommt. */
    var runId by mutableStateOf(0)
        private set

    fun start(length: Duration) {
        duration = length
        finishesAt = Instant.now() + length
        phase = TimerPhase.Active
        runId++
    }

    fun pause() {
        if (phase != TimerPhase.Active) return
        pausedRemaining = remaining()
        phase = TimerPhase.Paused
    }

    fun resume() {
        if (phase != TimerPhase.Paused) return
        finishesAt = Instant.now() + pausedRemaining
        phase = TimerPhase.Active
    }

    fun cancel() {
        phase = TimerPhase.Idle
    }

    /** Restzeit, nie negativ. Läuft ein Timer ab, gilt er als beendet. */
    fun remaining(now: Instant = Instant.now()): Duration = when (phase) {
        TimerPhase.Idle -> duration
        TimerPhase.Paused -> pausedRemaining
        TimerPhase.Active -> Duration.between(now, finishesAt).coerceAtLeast(Duration.ZERO)
    }

    /** Wird jede Sekunde vom Face aufgerufen; setzt einen abgelaufenen Timer zurück. */
    fun tick(now: Instant = Instant.now()) {
        if (phase == TimerPhase.Active && !now.isBefore(finishesAt)) phase = TimerPhase.Idle
    }
}

private fun Duration.coerceAtLeast(min: Duration) = if (this < min) min else this

/** `15 MIN`, `45 SEC`, `1 MIN 30 SEC`, `1 H 30 MIN`, `1 H` – wie die Beschriftung bei HouseView. */
fun Duration.caption(): String {
    val h = toHours()
    val m = toMinutesPart()
    val s = toSecondsPart()
    return buildList {
        if (h > 0) add("$h H")
        if (m > 0) add("$m MIN")
        if (s > 0 && h == 0L) add("$s SEK")
    }.ifEmpty { listOf("0 SEK") }.joinToString(" ")
}

/** `m:ss`, ab einer Stunde `h:mm:ss`. */
fun Duration.clockText(): String {
    // Aufrunden, damit eine frisch gestartete 15-Minuten-Uhr 15:00 zeigt und nicht 14:59.
    val total = (toMillis() + 999) / 1000
    val h = total / 3600
    val m = total % 3600 / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
