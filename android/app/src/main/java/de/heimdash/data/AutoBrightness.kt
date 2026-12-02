package de.heimdash.data

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Reine Rechenlogik der automatischen Displayhelligkeit, ohne Android: Umrechnung der Messwerte in eine
 * Umgebungshelligkeit 0..1, Kurve zur Displayhelligkeit mit der Uhrzeit als Zusatzsignal und Versatz durch den Regler.
 *
 * Die Umgebungshelligkeit („ambient“) ist logarithmisch: 0 heißt dunkler Raum (um 1 lx), 1 helles Tageslicht im Raum.
 */
object BrightnessCurve {
    /** Untergrenze tagsüber, auch im abgedunkelten Raum. */
    const val MinDay = 0.04f
    /** Untergrenze tief in der Nacht: sehr dunkel, aber noch lesbar (0 wäre das Minimum des Geräts). */
    const val MinNight = 0.012f
    /** Tiefer geht auch der Regler nicht. */
    const val Floor = 0.01f
    /** Ab diesem Anteil der Umgebungshelligkeit ist die Kurve oben angekommen; tagsüber lieber etwas zu hell. */
    private const val FullAt = 0.85f
    /** Nachts ergibt dieselbe Raumhelligkeit bis zu so viel weniger Displayhelligkeit. */
    private const val NightDamping = 0.2f
    /** Größter Versatz durch den Regler, in der Wurzel-Skala (siehe [withOffset]). */
    const val MaxOffset = 0.6f

    // Lichtsensor: log10(lx + 1). Bis etwa 1 lx dunkel, ab etwa 160 lx voll. Der Sensor sitzt hinter dem Glas und misst
    // tagsüber im Wohnzimmer oft nur 15–30 lx.
    private const val LuxDark = 0.3f
    private const val LuxBright = 2.2f
    // Kamera: log10(Luma / (Belichtung in s × ISO)). Wohnzimmer abends etwa 0,5, tagsüber hell etwa 2.
    private const val CameraDark = -0.5f
    private const val CameraBright = 2.3f

    /** Umgebungshelligkeit 0..1 aus [lux] vom Lichtsensor. */
    fun luxAmbient(lux: Float): Float = norm(log10(lux.coerceAtLeast(0f) + 1f), LuxDark, LuxBright)

    /**
     * Umgebungshelligkeit 0..1 aus dem Kamerabild: mittlere Luma (0..255) geteilt durch Belichtungszeit mal ISO. So
     * hebt sich die Belichtungsautomatik heraus, die ein dunkles Bild sonst hochregelt. `null` ohne Belichtungswerte.
     */
    fun cameraAmbient(luma: Float, exposureSec: Float, iso: Int): Float? {
        if (exposureSec <= 0f || iso <= 0) return null
        return norm(cameraScene(luma, exposureSec, iso), CameraDark, CameraBright)
    }

    /** Logarithmisches Szenenmaß der Kamera, zur Anzeige in den Einstellungen. */
    fun cameraScene(luma: Float, exposureSec: Float, iso: Int): Float =
        log10(luma.coerceAtLeast(1f) / (exposureSec * iso))

    /**
     * Wie sehr es Nacht ist, 0..1, nach der Uhrzeit in Minuten des Tages: ab 21 Uhr steigend, 23 bis 5:30 Uhr ganz Nacht,
     * bis 7 Uhr wieder Tag.
     */
    fun nightness(minuteOfDay: Int): Float {
        val m = ((minuteOfDay % 1440) + 1440) % 1440
        return when {
            m < 5 * 60 + 30 -> 1f
            m < 7 * 60 -> 1f - (m - (5 * 60 + 30)) / 90f
            m < 21 * 60 -> 0f
            m < 23 * 60 -> (m - 21 * 60) / 120f
            else -> 1f
        }
    }

    /** Displayhelligkeit 0..1 zur Umgebungshelligkeit [ambient] um [minuteOfDay], ohne Versatz. */
    fun level(ambient: Float, minuteOfDay: Int): Float {
        val n = nightness(minuteOfDay)
        val floor = MinDay + (MinNight - MinDay) * n
        val top = 1f - NightDamping * n
        val a = (ambient.coerceIn(0f, 1f) / FullAt).coerceAtMost(1f)
        return floor + (top - floor) * a
    }

    /** Ohne jede Messung (keine Kamera, kein Sensor) wenigstens nach der Uhr: tagsüber mittel, nachts dunkel. */
    fun clockAmbient(minuteOfDay: Int): Float {
        val n = nightness(minuteOfDay)
        return 0.55f * (1f - n)
    }

    /**
     * Automatik plus Versatz. Der Versatz gilt in der Wurzel-Skala der Helligkeit, damit er sich ähnlich anfühlt, egal
     * ob die Automatik gerade hell oder dunkel ist: Wer tagsüber etwas heller zieht, bekommt nachts nur wenig mehr.
     */
    fun withOffset(auto: Float, offset: Float): Float {
        val root = sqrt(auto.coerceIn(0f, 1f)) + offset
        return (max(root, 0f) * max(root, 0f)).coerceIn(Floor, 1f)
    }

    /** Versatz, mit dem [withOffset] aus [auto] genau [wanted] macht. */
    fun offsetFor(auto: Float, wanted: Float): Float =
        (sqrt(wanted.coerceIn(Floor, 1f)) - sqrt(auto.coerceIn(0f, 1f))).coerceIn(-MaxOffset, MaxOffset)

    private fun norm(value: Float, low: Float, high: Float): Float = ((value - low) / (high - low)).coerceIn(0f, 1f)
}

/**
 * Glättet die Messwerte der Umgebungshelligkeit (etwa einer pro Sekunde) und meldet nur echte Änderungen.
 * - Heller wird es erst, wenn alle Messungen der letzten [brightenMs] heller waren; ein kurzer Lichtblitz zählt nicht.
 * - Dunkler wird es erst, wenn alle Messungen der letzten [darkenMs] dunkler waren. Eine Person, die kurz vor dem
 *   Tablet steht und Licht oder Kamera verdeckt, ändert also nichts.
 * - Beide Richtungen brauchen mindestens [hysteresis] Abstand zum aktuellen Wert, sonst bleibt alles, wie es ist.
 *
 * Messungen gelten als Treppe: Ein Wert gilt bis zur nächsten Messung. Nicht threadsicher.
 */
class AmbientFilter(
    private val brightenMs: Long = 4_000,
    private val darkenMs: Long = 30_000,
    private val hysteresis: Float = 0.05f,
) {
    private val times = LongArray(Capacity)
    private val values = FloatArray(Capacity)
    private var start = 0
    private var count = 0

    /** Aktuelle geglättete Umgebungshelligkeit oder `null` vor der ersten Messung. */
    var value: Float? = null
        private set

    /** Nimmt eine Messung [ambient] zum Zeitpunkt [now] (ms) auf; gibt den neuen Wert zurück, wenn er sich geändert hat. */
    fun offer(ambient: Float, now: Long): Float? {
        val a = ambient.coerceIn(0f, 1f)
        push(a, now)
        val current = value
        if (current == null) {
            value = a
            return a
        }
        // Nur so viele alte Messungen behalten, dass die längste Frist abgedeckt ist (eine davor als Anker).
        while (count > 1 && time(1) <= now - darkenMs) drop()

        val brighter = lowestSince(now - brightenMs)
        if (brighter != null && brighter >= current + hysteresis) {
            value = brighter
            return brighter
        }
        val darker = highestSince(now - darkenMs)
        if (darker != null && darker <= current - hysteresis) {
            value = darker
            return darker
        }
        return null
    }

    /** Vergisst alles, etwa nach einem Wechsel der Messquelle. */
    fun reset() {
        start = 0
        count = 0
        value = null
    }

    /** Kleinster Wert, der irgendwann in [from]..jetzt galt; `null`, wenn die Messungen nicht so weit zurückreichen. */
    private fun lowestSince(from: Long): Float? {
        var result = Float.MAX_VALUE
        var covered = false
        for (k in count - 1 downTo 0) {
            result = minOf(result, values[index(k)])
            if (time(k) <= from) {
                covered = true
                break
            }
        }
        return result.takeIf { covered }
    }

    private fun highestSince(from: Long): Float? {
        var result = -Float.MAX_VALUE
        var covered = false
        for (k in count - 1 downTo 0) {
            result = maxOf(result, values[index(k)])
            if (time(k) <= from) {
                covered = true
                break
            }
        }
        return result.takeIf { covered }
    }

    private fun push(v: Float, t: Long) {
        if (count == Capacity) drop()
        val i = index(count)
        times[i] = t
        values[i] = v
        count++
    }

    private fun drop() {
        start = (start + 1) % Capacity
        count--
    }

    private fun index(k: Int) = (start + k) % Capacity
    private fun time(k: Int) = times[index(k)]

    private companion object {
        /** Reicht bei einer Messung pro Sekunde für die Frist zum Abdunkeln. */
        const val Capacity = 64
    }
}
