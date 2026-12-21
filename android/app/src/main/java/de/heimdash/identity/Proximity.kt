package de.heimdash.identity

import androidx.annotation.StringRes
import de.heimdash.tr
import de.heimdash.R
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt

/** Wie nah jemand dem Tablet ist, grob aus der Frontkamera geschätzt. */
enum class Nearness(@StringRes val labelRes: Int) {
    /** Seit einer Weile keine Bewegung und kein Gesicht. */
    Away(R.string.prox_away),

    /** Bewegung im Raum, aber kein Gesicht nah vor dem Tablet. */
    Room(R.string.prox_room),

    /** Ein Gesicht ist seit einem Moment nah vor dem Tablet (etwa unter 50 cm): Jemand schaut gezielt drauf. */
    Near(R.string.prox_near),;

    val label: String get() = tr(labelRes)

}

/**
 * [reaching]: Etwas Großes bewegt sich dicht vor der Kamera, meist eine Hand auf dem Weg zum Bildschirm.
 * [approach]: Wie weit jemand auf dem Weg von „Im Raum“ zu „Nah dran“ ist, 0..1 in Schritten von 1/50. 0 heißt kein
 * Gesicht oder weiter als etwa 80 cm, 1 heißt die Schwelle zu [Nearness.Near] ist erreicht.
 */
data class ProximityState(val nearness: Nearness = Nearness.Away, val reaching: Boolean = false, val approach: Float = 0f) {
    val label get() = if (reaching) tr(R.string.prox_hand) else nearness.label
}

/**
 * Gemeinsamer Nähe-Stand für die Anzeige, etwa um je nach Abstand ein anderes Face zu zeigen. Die Kamera schreibt
 * auf dem Hauptthread; ohne laufende Kamera steht er auf [Nearness.Away].
 */
object Proximity {
    var state by mutableStateOf(ProximityState())
        internal set
}

/**
 * Leitet aus einzelnen Kamerabildern einen ruhigen Nähe-Stand ab.
 *
 * - Der Abstand kommt aus der Gesichtsbreite als Anteil der langen Bildseite: Ein Gesicht (~15 cm) füllt bei einer
 *   Frontkamera mit etwa 70° Blickwinkel in 60 cm Abstand rund 18 %, in 1 m rund 11 %. Zwischen [nearEnter] und
 *   [nearLeave] liegt Spielraum, damit der Stand an der Grenze nicht hin- und herspringt.
 * - Nah dran heißt: gezielt draufschauen. Das Gesicht muss [dwellMs] lang ohne Unterbrechung über [nearEnter] liegen;
 *   einzelne Bilder ohne Gesicht überbrückt [dwellGraceMs]. Wer nur vorbeigeht oder kurz herschaut, bleibt „Im Raum“.
 * - Eine nahende Hand verdeckt schnell einen großen Teil des Bildes. Ändern sich in [reachHits] Bildern hintereinander
 *   mindestens [reachShare] der Rasterfelder, gilt das als [ProximityState.reaching]. Das ist eine Schätzung: Wer
 *   dicht an der Kamera vorbeigeht, löst es ebenso aus. Darum macht es allein nicht mehr „Nah dran“.
 */
class ProximityTracker(
    // Etwa 50 cm. Mit 0,16 (rechnerisch 70 cm) schaltete das Tablet schon aus deutlich größerer Entfernung um.
    private val nearEnter: Float = 0.22f,
    // Ab etwa 80 cm; vorher 0,10 (rechnerisch 1,1 m), davor 1,5 m – beides wirkte zu früh.
    private val approachFrom: Float = 0.14f,
    // Die Kamera liefert im Ruhemodus etwa ein Bild pro Sekunde; ein einzelnes verpasstes Gesicht darf den Übergang
    // nicht auf 0 zurückwerfen.
    private val approachHoldMs: Long = 2_500,
    private val nearLeave: Float = 0.17f,
    // So lange muss man an der Schwelle draufschauen, bis umgeschaltet wird.
    private val dwellMs: Long = 1_400,
    // Die Gesichtserkennung verliert ein Gesicht mal für ein Bild; so lange zählt das Draufschauen weiter.
    private val dwellGraceMs: Long = 700,
    private val nearHoldMs: Long = 2_500,
    private val roomHoldMs: Long = 3 * 60_000L,
    private val reachShare: Float = 0.3f,
    private val reachHits: Int = 2,
    private val reachHoldMs: Long = 1_500,
) {
    private var near = false
    private var lastNearAt = Long.MIN_VALUE / 2
    private var lastPresenceAt = Long.MIN_VALUE / 2
    private var lastReachAt = Long.MIN_VALUE / 2
    private var reachRun = 0
    private var approach = 0f
    private var lastFaceAt = Long.MIN_VALUE / 2
    private var dwellSince: Long? = null
    private var lastAboveAt = Long.MIN_VALUE / 2

    var state = ProximityState()
        private set

    /**
     * Ein ausgewertetes Bild.
     * @param faceShare Breite des größten Gesichts geteilt durch die lange Bildseite; `null`, wenn kein Gesicht zu sehen war.
     * @param facesChecked Wurde in diesem Bild überhaupt nach Gesichtern gesucht? Sonst bleibt der Gesichtsstand stehen.
     * @param motionShare Anteil der geänderten Rasterfelder, 0..1.
     * @param moved Hat die Bewegungserkennung in diesem Bild angeschlagen?
     */
    fun offer(now: Long, faceShare: Float?, facesChecked: Boolean, motionShare: Float, moved: Boolean): ProximityState {
        if (moved || faceShare != null) lastPresenceAt = now

        if (facesChecked) {
            val share = faceShare ?: 0f
            if (near && share >= nearLeave) lastNearAt = now
            if (share >= nearEnter || (near && share >= nearLeave)) {
                if (dwellSince == null) dwellSince = now
                lastAboveAt = now
            }
        }
        if (now - lastAboveAt > dwellGraceMs) dwellSince = null
        dwellSince?.let { since ->
            if (!near && now - since >= dwellMs) {
                near = true
                lastNearAt = now
            }
        }
        if (facesChecked) {
            val share = faceShare ?: 0f
            if (faceShare != null) {
                lastFaceAt = now
                // Auf 1/50 gerundet, damit Rauschen in der Gesichtsbreite nicht jedes Bild einen neuen Stand auslöst.
                // Weich gemacht wird der Verlauf erst in der Anzeige.
                approach = (((share - approachFrom) / (nearEnter - approachFrom)).coerceIn(0f, 1f) * 50).roundToInt() / 50f
            }
        }
        // Ein einzelnes Bild ohne Gesicht soll den Übergang nicht zurückspringen lassen.
        if (now - lastFaceAt > approachHoldMs) approach = 0f
        if (near && now - lastNearAt > nearHoldMs) near = false

        reachRun = if (motionShare >= reachShare) reachRun + 1 else 0
        if (reachRun >= reachHits) lastReachAt = now
        val reaching = now - lastReachAt <= reachHoldMs
        if (reaching) lastPresenceAt = now

        val nearness = when {
            near -> Nearness.Near
            now - lastPresenceAt <= roomHoldMs -> Nearness.Room
            else -> Nearness.Away
        }
        state = ProximityState(nearness, reaching, if (nearness == Nearness.Near) 1f else approach)
        return state
    }

    /** Kamera aus oder gewechselt: alles vergessen. */
    fun reset() {
        near = false
        lastNearAt = Long.MIN_VALUE / 2
        lastPresenceAt = Long.MIN_VALUE / 2
        lastReachAt = Long.MIN_VALUE / 2
        reachRun = 0
        approach = 0f
        lastFaceAt = Long.MIN_VALUE / 2
        dwellSince = null
        lastAboveAt = Long.MIN_VALUE / 2
        state = ProximityState()
    }
}
