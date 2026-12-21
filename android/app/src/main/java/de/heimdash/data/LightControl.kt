package de.heimdash.data

import androidx.annotation.StringRes
import de.heimdash.R
import de.heimdash.tr
import kotlin.math.abs

/** Was ein Licht an Farbe kann, aus `supported_color_modes` von Home Assistant. */
enum class ColorSupport {
    None,

    /** Nur Weißtöne von warm bis kalt (`color_temp`). */
    Temperature,

    /** Farben (hs, xy, rgb, rgbw, rgbww); fast immer auch Weißtöne. */
    Full,
    ;

    val temperature get() = this != None
    val colors get() = this == Full

    companion object {
        private val ColorModes = setOf("hs", "xy", "rgb", "rgbw", "rgbww")

        fun of(modes: Collection<String>): ColorSupport = when {
            modes.any { it in ColorModes } -> Full
            "color_temp" in modes -> Temperature
            else -> None
        }
    }
}

/** Gemeinsamer Nenner mehrerer Lichter, z. B. eines Raums: Farbe nur, wenn alle sie können. */
fun commonColorSupport(lights: List<Device>): ColorSupport =
    if (lights.isEmpty()) ColorSupport.None else lights.minOf { it.colorSupport }

/** Farbe eines Lichts: Farbton und Sättigung wie bei Home Assistant (0–360, 0–100) oder ein Weißton in Kelvin. */
sealed interface LightColor {
    data class Hs(val hue: Float, val saturation: Float) : LightColor
    data class White(val kelvin: Int) : LightColor
}

/** Farben mit Namen, wie man sie sagt; die KI wählt per [key], die Rückmeldung zeigt [label]. */
enum class NamedColor(val key: String, @StringRes val labelRes: Int, val color: LightColor) {
    Red("rot", R.string.lc_red, LightColor.Hs(0f, 100f)),
    Orange("orange", R.string.lc_orange, LightColor.Hs(28f, 100f)),
    Yellow("gelb", R.string.lc_yellow, LightColor.Hs(52f, 100f)),
    Green("gruen", R.string.lc_green, LightColor.Hs(120f, 100f)),
    Turquoise("tuerkis", R.string.lc_turquoise, LightColor.Hs(175f, 90f)),
    Blue("blau", R.string.lc_blue, LightColor.Hs(230f, 100f)),
    Purple("lila", R.string.lc_purple, LightColor.Hs(275f, 90f)),
    Pink("pink", R.string.lc_pink, LightColor.Hs(320f, 80f)),
    WarmWhite("warmweiss", R.string.lc_warm, LightColor.White(2700)),
    NeutralWhite("neutralweiss", R.string.lc_neutral, LightColor.White(4000)),
    ColdWhite("kaltweiss", R.string.lc_cold, LightColor.White(6000)),
    ;

    val white get() = color is LightColor.White

    companion object {
        fun of(key: String): NamedColor? = entries.firstOrNull { it.key == key }

        /** Nächster Name zu [color]: gleiche Art, kleinster Abstand im Farbton bzw. in Kelvin. */
        fun closest(color: LightColor): NamedColor? = when (color) {
            is LightColor.Hs -> if (color.saturation < 20f) null else entries.filter { it.color is LightColor.Hs }.minByOrNull {
                val d = abs((it.color as LightColor.Hs).hue - color.hue) % 360f
                minOf(d, 360f - d)
            }
            is LightColor.White -> entries.filter { it.white }.minByOrNull { abs((it.color as LightColor.White).kelvin - color.kelvin) }
        }
    };

    val label: String get() = tr(labelRes)
}

/**
 * Optimistische Anzeige: Nach einem Befehl zeigt die Oberfläche sofort den erwarteten Zustand und hält ihn,
 * bis Home Assistant ihn meldet oder [holdMs] vorbei ist. Zwischenstände (Lampen, die noch ausdimmen und
 * so lange „on“ melden) überschreiben ihn nicht. Schlägt der Befehl fehl, gibt [clear] den echten Zustand frei.
 */
class PendingStates(private val clock: () -> Long, private val holdMs: Long = 5_000) {
    private data class Expected(val on: Boolean?, val level: Int?, val until: Long)

    private val expected = HashMap<String, Expected>()

    fun expect(ids: Collection<String>, on: Boolean? = null, level: Int? = null) {
        val until = clock() + holdMs
        ids.forEach { expected[it] = Expected(on, level, until) }
    }

    fun clear(ids: Collection<String>) {
        ids.forEach(expected::remove)
    }

    fun isPending(id: String) = expected[id]?.let { clock() <= it.until } == true

    /** Was für [incoming] angezeigt wird: der gemeldete Zustand oder, solange er abweicht, der erwartete. */
    fun reconcile(incoming: Device): Device {
        val e = expected[incoming.id] ?: return incoming
        if (clock() > e.until) {
            expected.remove(incoming.id)
            return incoming
        }
        val onMatches = e.on == null || incoming.isOn == e.on
        // Helligkeit kommt gerundet zurück (0–255 → %), ausgeschaltet zählt sie nicht.
        val levelMatches = e.level == null || !incoming.isOn || abs(incoming.level - e.level) <= 2
        if (onMatches && levelMatches) {
            expected.remove(incoming.id)
            return incoming
        }
        return incoming.copy(isOn = e.on ?: incoming.isOn, level = e.level ?: incoming.level)
    }
}

/**
 * Fasst schnelle Werte zusammen, z. B. vom Helligkeitsregler: höchstens ein Befehl je [intervalMs], dazwischen
 * zählt nur der neueste Wert; beim Loslassen geht der Endwert sofort raus. Ohne Zeitgeber, damit testbar:
 * Wer [offer] aufruft, wartet [delayMs] und ruft dann [poll].
 */
class CommandThrottle<T : Any>(private val intervalMs: Long, private val clock: () -> Long) {
    private var lastAt: Long? = null
    private var lastSent: T? = null
    private var waiting: T? = null

    private fun sent(value: T, now: Long): T {
        lastAt = now
        lastSent = value
        waiting = null
        return value
    }

    /** Neuer Wert. Gibt ihn zurück, wenn er sofort raus darf; sonst wartet er als neuester (ältere verfallen). */
    fun offer(value: T): T? {
        val now = clock()
        val last = lastAt
        if (last == null || now - last >= intervalMs) return sent(value, now)
        waiting = value
        return null
    }

    /** Wie lange bis der wartende Wert raus darf; null, wenn nichts wartet. */
    fun delayMs(): Long? {
        if (waiting == null) return null
        return ((lastAt ?: 0L) + intervalMs - clock()).coerceAtLeast(0)
    }

    /** Den wartenden Wert, sobald er fällig ist. */
    fun poll(): T? {
        val value = waiting ?: return null
        val now = clock()
        if (now - (lastAt ?: 0L) < intervalMs) return null
        return sent(value, now)
    }

    /** Loslassen: der Endwert sofort, ein wartender verfällt; null, wenn genau dieser Wert schon gesendet wurde. */
    fun finish(value: T): T? {
        waiting = null
        if (value == lastSent) return null
        return sent(value, clock())
    }
}
