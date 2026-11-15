package de.heimdash.data

import android.content.Context
import androidx.core.content.edit
import kotlin.math.abs

/**
 * Farben für Lichter, zuletzt genutzte zuerst. Anfangs drei Weißtöne und sieben Farben wie in Apples Home-App;
 * eine im Farbrad bestätigte Farbe rückt nach vorn ([used]). Daraus kommen die Vorgaben der Farbblume ([flower])
 * und die Punkte im Popup einzelner Lichter. Gilt für alle Räume und Lichter.
 */
object LightPalette {
    val Defaults: List<LightColor> =
        listOf(2700, 4000, 6000).map { LightColor.White(it) } +
            listOf(0f, 30f, 50f, 120f, 200f, 260f, 310f).map { LightColor.Hs(it, if (it == 50f) 70f else 85f) }

    private const val Key = "colors"
    private fun prefs(context: Context) = context.getSharedPreferences("light_palette", Context.MODE_PRIVATE)

    fun load(context: Context): List<LightColor> =
        prefs(context).getString(Key, null)?.let(::decode) ?: Defaults

    fun save(context: Context, colors: List<LightColor>) = prefs(context).edit { putString(Key, encode(colors)) }

    /** „w:2700;hs:120.0:85.0“. Leere Liste bleibt leer (alles entfernt ist ein gültiger Zustand). */
    fun encode(colors: List<LightColor>): String = colors.joinToString(";") {
        when (it) {
            is LightColor.White -> "w:${it.kelvin}"
            is LightColor.Hs -> "hs:${it.hue}:${it.saturation}"
        }
    }

    fun decode(text: String): List<LightColor> = text.split(";").filter { it.isNotBlank() }.mapNotNull { part ->
        val p = part.split(":")
        when {
            p[0] == "w" && p.size == 2 -> p[1].toIntOrNull()?.let { LightColor.White(it) }
            p[0] == "hs" && p.size == 3 -> {
                val h = p[1].toFloatOrNull() ?: return@mapNotNull null
                val s = p[2].toFloatOrNull() ?: return@mapNotNull null
                LightColor.Hs(h.coerceIn(0f, 360f), s.coerceIn(0f, 100f))
            }
            else -> null
        }
    }

    /** So viele Vorgaben hat die Farbblume; der sechste Platz im Kreis ist das Farbrad. */
    const val FlowerSize = 5

    /** Höchstens so viele Farben merkt sich die Palette. */
    private const val MaxColors = 12

    /**
     * Vorgaben der Farbblume im Uhrzeigersinn ab oben: bei Farblichtern kalt-, neutral- und warmweiß, dann die
     * aktuelle bzw. zuletzt genutzten Farben; bei reinen Weißlichtern fünf Stufen über ihren Bereich.
     */
    fun flower(palette: List<LightColor>, current: LightColor?, support: ColorSupport, minK: Int, maxK: Int): List<LightColor> {
        if (!support.temperature) return emptyList()
        val lo = minOf(minK, maxK)
        val hi = maxOf(minK, maxK)
        if (!support.colors) return (0 until FlowerSize).map { LightColor.White(lo + (hi - lo) * (FlowerSize - 1 - it) / (FlowerSize - 1)) }.distinct()
        val whites = listOf(6000, 4000, 2700).map { LightColor.White(it.coerceIn(lo, hi)) }.distinct()
        val colors = mutableListOf<LightColor.Hs>()
        (listOfNotNull(current as? LightColor.Hs) + palette.filterIsInstance<LightColor.Hs>() + Defaults.filterIsInstance<LightColor.Hs>())
            .forEach { c -> if (colors.none { matches(c, it) }) colors += c }
        return whites + colors.take(FlowerSize - whites.size)
    }

    /** [color] als zuletzt genutzt vorn einsortieren; Weißtöne bleiben, wo sie sind (die Blume hat sie fest). */
    fun used(palette: List<LightColor>, color: LightColor): List<LightColor> {
        if (color !is LightColor.Hs) return palette
        return (listOf(color) + palette.filterNot { matches(color, it) }).take(MaxColors)
    }

    /** Ob [current] (vom Licht gemeldet, also gerundet) dieser Farbe aus der Palette entspricht. */
    fun matches(current: LightColor?, preset: LightColor): Boolean = when {
        current is LightColor.White && preset is LightColor.White -> abs(current.kelvin - preset.kelvin) < 150
        current is LightColor.Hs && preset is LightColor.Hs -> {
            val dh = abs(current.hue - preset.hue).let { minOf(it, 360f - it) }
            dh < 8 && abs(current.saturation - preset.saturation) < 15
        }
        else -> false
    }
}
