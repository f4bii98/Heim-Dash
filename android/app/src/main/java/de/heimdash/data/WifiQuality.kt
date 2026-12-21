package de.heimdash.data

/** Zustand der Netzverbindung des Tablets für die Statussymbole; nur [Good] zeigt kein Symbol. */
enum class WifiQuality { Good, Weak, NoInternet, Disconnected }

object WifiQualityRules {
    /** Ab diesem Pegel (dBm) gilt das WLAN als schwach. */
    const val WeakDbm = -75

    /**
     * [anyNetwork]: es gibt irgendein aktives Netz; [wifi]: dieses Netz ist WLAN; [dbm]: Pegel oder null, wenn unbekannt;
     * [validated]: Android hat Internet über das Netz bestätigt. Ein anderes Netz als WLAN (etwa Ethernet) gilt als gut.
     */
    fun of(anyNetwork: Boolean, wifi: Boolean, dbm: Int?, validated: Boolean): WifiQuality = when {
        !anyNetwork -> WifiQuality.Disconnected
        !wifi -> WifiQuality.Good
        !validated -> WifiQuality.NoInternet
        dbm != null && dbm < WeakDbm -> WifiQuality.Weak
        else -> WifiQuality.Good
    }
}
