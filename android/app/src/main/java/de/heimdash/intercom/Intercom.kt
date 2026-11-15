package de.heimdash.intercom

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Einstieg ins Gegensprechen (Durchsage an Lautsprecher und andere HeimDash-Tablets).
 *
 * Wer einen Knopf dafür anbietet (Kontrollzentrum, Kameras, Türklingel), ruft nur [open] auf, optional mit einem
 * vorgewählten Raum oder Lautsprecher. Die Vollbild-Ansicht legt `HeimDashApp` über alles (`IntercomOverlay`); sie
 * nimmt sofort auf, zeigt den Pegel und spielt die Aufnahme nach „Senden“ auf den gewählten Zielen ab. Siehe
 * docs/DESIGN.md, Abschnitt „Gegensprechen“.
 */
object Intercom {
    /** Vorwahl beim Öffnen. */
    sealed interface Preset {
        data object Everywhere : Preset
        data class Room(val roomId: String) : Preset
        data class Speaker(val entityId: String) : Preset
    }

    /** Die Vollbild-Ansicht ist offen. */
    var visible by mutableStateOf(false)
        private set

    /** Womit die offene Ansicht startet; jedes [open] setzt es neu. */
    var preset: Preset by mutableStateOf(Preset.Everywhere)
        private set

    /** Zählt jedes [open] hoch, damit ein erneutes Öffnen eine frische Aufnahme beginnt. */
    var session by mutableStateOf(0)
        private set

    /**
     * Gibt die Frames des einen Mikrofon-Recorders weiter (16 kHz, Mono, 16 Bit), `null` beendet das. Gesetzt von
     * `HeimDashApp` auf `WakeWordEngine.capture`, damit kein zweiter Recorder neben dem Wakeword läuft. Ohne diesen
     * Weg öffnet die Aufnahme selbst ein Mikrofon.
     */
    var capture: ((sink: ((samples: ShortArray, count: Int) -> Unit)?) -> Unit)? = null

    /** Öffnet das Gegensprechen. [preset]: Ziel, mit dem es startet (Standard: an alle). */
    fun open(preset: Preset = Preset.Everywhere) {
        this.preset = preset
        session++
        visible = true
    }

    fun close() {
        visible = false
    }
}
