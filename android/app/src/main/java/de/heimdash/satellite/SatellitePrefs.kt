package de.heimdash.satellite

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import kotlin.random.Random

/** Schalter und feste Kennung des Sprachsatelliten. */
object SatellitePrefs {
    private const val KeyEnabled = "enabled"
    private const val KeyMac = "mac"
    private const val KeySpeakers = "speakers"
    private const val KeyOutput = "output"
    private const val KeyVolume = "volume"
    private fun prefs(context: Context) = context.getSharedPreferences("satellite", Context.MODE_PRIVATE)

    /** Aus, bis man es einschaltet. */
    fun enabled(context: Context) = prefs(context).getBoolean(KeyEnabled, false)
    fun setEnabled(context: Context, on: Boolean) = prefs(context).edit { putBoolean(KeyEnabled, on) }

    /** Lautsprecher, die als Ausgabe zur Wahl stehen, je Zeile „Name<Tab>media_player.…“. */
    fun speakers(context: Context): List<SatelliteSpeaker> = prefs(context).getString(KeySpeakers, null).orEmpty()
        .lines().mapNotNull { line -> line.split('\t').takeIf { it.size == 2 }?.let { SatelliteSpeaker(it[0], it[1]) } }
    fun setSpeakers(context: Context, list: List<SatelliteSpeaker>) =
        prefs(context).edit { putString(KeySpeakers, list.joinToString("\n") { "${it.name}\t${it.entityId}" }) }

    /** Lautstärke der Antworten auf dem Lautsprecher in Prozent, Standard 50; 0 = so laut, wie er gerade eingestellt ist. */
    fun volume(context: Context): Int = prefs(context).getInt(KeyVolume, 50)
    fun setVolume(context: Context, percent: Int) = prefs(context).edit { putInt(KeyVolume, percent) }

    /** Gewählte Ausgabe: Entität eines Lautsprechers, `null` = das Tablet selbst. */
    fun output(context: Context): String? = prefs(context).getString(KeyOutput, null)
    fun setOutput(context: Context, entityId: String?) = prefs(context).edit { putString(KeyOutput, entityId) }

    /**
     * Einmal erzeugt und dann fest: Daran erkennt Home Assistant das Tablet wieder, auch mit neuer IP. Lokal
     * verwaltete Adresse (02:…), damit sie mit keinem echten Gerät kollidiert.
     */
    fun identity(context: Context, version: String): SatelliteIdentity {
        val p = prefs(context)
        val mac = p.getString(KeyMac, null) ?: randomMac().also { p.edit { putString(KeyMac, it) } }
        val suffix = mac.replace(":", "").takeLast(6).lowercase()
        return SatelliteIdentity(
            name = "heimdash-$suffix",
            friendlyName = "HeimDash ${Build.MODEL}".take(120),
            mac = mac,
            model = Build.MODEL.take(127),
            manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }.take(20),
            version = version,
        )
    }

    private fun randomMac(): String {
        val b = Random.nextBytes(6)
        b[0] = 0x02
        return b.joinToString(":") { "%02X".format(it.toInt() and 0xFF) }
    }
}

/** Ein Lautsprecher in Home Assistant, auf dem die Antworten des Satelliten laufen können. */
data class SatelliteSpeaker(val name: String, val entityId: String)
