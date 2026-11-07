package de.heimdash.satellite

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import kotlin.random.Random

/** Schalter und feste Kennung des Sprachsatelliten. */
object SatellitePrefs {
    private const val KeyEnabled = "enabled"
    private const val KeyMac = "mac"
    private fun prefs(context: Context) = context.getSharedPreferences("satellite", Context.MODE_PRIVATE)

    /** Aus, bis man es einschaltet. */
    fun enabled(context: Context) = prefs(context).getBoolean(KeyEnabled, false)
    fun setEnabled(context: Context, on: Boolean) = prefs(context).edit { putBoolean(KeyEnabled, on) }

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
