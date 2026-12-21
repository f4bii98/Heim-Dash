package de.heimdash.data

import de.heimdash.tr
import de.heimdash.R
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** `device_class` von Abdeckungen, die Türen und Tore sind: Öffnen nur mit PIN bzw. Rückfrage, nie per Sprache. */
val GateDeviceClasses = setOf("garage", "gate", "door")

/** Würde Antippen [this] aufschließen bzw. ein Tor öffnen? Absperren und Schließen gehen ohne Rückfrage. */
fun Device.toggleOpensSecured(): Boolean = when (kind) {
    // Ein Schloss „an“ heißt verriegelt; Antippen schließt dann auf.
    DeviceKind.Lock -> isOn
    DeviceKind.Blinds -> gate && !isOn
    else -> false
}

/** Würde [level] ein Tor weiter öffnen als jetzt? */
fun Device.levelOpensSecured(level: Int): Boolean = kind == DeviceKind.Blinds && gate && level > 0 && (!isOn || level > this.level)

/** „Haustür aufschließen?“ / „Garagentor öffnen?“ */
fun Device.secureQuestion(): String = if (kind == DeviceKind.Lock) tr(R.string.sec_unlock_q, name) else tr(R.string.sec_open_q, name)

/** Beschriftung des Bestätigungsknopfs. */
fun Device.secureVerb(): String = if (kind == DeviceKind.Lock) tr(R.string.sec_unlock) else tr(R.string.cmn_open)

/**
 * Gesperrte Aktion, die auf PIN oder Rückfrage wartet. [run] sendet den Befehl, [cancel] räumt auf.
 */
class SecureRequest(val device: Device, val run: () -> Unit, val cancel: () -> Unit = {})

/**
 * Schaltstelle für alles, was Schlösser aufschließt oder Tore öffnet. [HomeState] stellt hier eine Anfrage, die
 * Oberfläche (`SecureActionLayer`) fragt nach der PIN bzw. per Dialog und gibt sie frei. Erst dann geht der Befehl
 * raus, und nur mit einer frischen, einmaligen Freigabe ([take]) sendet [HomeAssistant] ihn wirklich: Ein Weg an
 * der Abfrage vorbei endet so ohne Befehl statt mit offener Tür.
 */
object SecureActions {
    /** Wie lange eine Freigabe für den Befehl an Home Assistant gilt. */
    private const val GrantMs = 10_000L

    /** Offene Anfrage; die Oberfläche zeigt dazu den Ziffernblock oder den Dialog. */
    var request by mutableStateOf<SecureRequest?>(null)
        private set

    private val grants = HashMap<String, Long>()
    internal var clock: () -> Long = { System.nanoTime() / 1_000_000 }

    /** Neue Anfrage. Kommt eine für dasselbe Gerät (etwa beim Ziehen am Regler), ersetzt sie die alte still. */
    fun ask(request: SecureRequest) {
        val old = this.request
        if (old != null && old.device.id != request.device.id) old.cancel()
        this.request = request
    }

    /** PIN richtig bzw. bestätigt: Befehl freigeben und senden. */
    fun approve() {
        val r = request ?: return
        request = null
        grant(r.device.id)
        r.run()
    }

    /** Abgebrochen: nichts senden. */
    fun cancel() {
        val r = request ?: return
        request = null
        r.cancel()
    }

    @Synchronized
    fun grant(id: String) {
        grants[id] = clock() + GrantMs
    }

    /** Verbraucht die Freigabe für [id]; false, wenn es keine frische gibt. */
    @Synchronized
    fun take(id: String): Boolean {
        val until = grants.remove(id) ?: return false
        return clock() <= until
    }

    /** Für Sprache und KI: Warum ein Tor oder Schloss nicht per Stimme geöffnet wird. */
    fun voiceRefusal(): String = if (LockPin.isSet) tr(R.string.sec_open_at_tablet_pin) else tr(R.string.sec_open_at_tablet)
}
