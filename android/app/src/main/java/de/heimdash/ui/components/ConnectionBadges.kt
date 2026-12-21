package de.heimdash.ui.components

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.heimdash.R
import de.heimdash.data.WifiQuality
import de.heimdash.data.WifiQualityRules
import de.heimdash.ui.theme.HdColors

private val Red = Color(0xFFFF453A)

private fun NetworkCapabilities?.quality(): WifiQuality {
    if (this == null) return WifiQuality.Disconnected
    val dbm = signalStrength.takeIf { it != Int.MIN_VALUE && it < 0 }
    return WifiQualityRules.of(
        anyNetwork = true,
        wifi = hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
        dbm = dbm,
        validated = hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
    )
}

/** Güte der Netzverbindung, live über einen Netzwerk-Callback. */
@Composable
fun rememberWifiQuality(): WifiQuality {
    val context = LocalContext.current
    val manager = remember { context.getSystemService(ConnectivityManager::class.java) }
    var quality by remember { mutableStateOf(manager?.getNetworkCapabilities(manager.activeNetwork).quality()) }
    DisposableEffect(manager) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { quality = caps.quality() }
            override fun onLost(network: Network) { quality = WifiQuality.Disconnected }
        }
        val registered = runCatching { manager?.registerDefaultNetworkCallback(callback) }.isSuccess
        onDispose { if (registered) runCatching { manager?.unregisterNetworkCallback(callback) } }
    }
    return quality
}

/**
 * Kleine Statussymbole oben rechts, nur wenn etwas nicht stimmt: WLAN weg (rot), schwach oder ohne Internet (orange)
 * und keine Verbindung zu Home Assistant ([haDown], orange). Sonst bleibt die Oberfläche leer.
 */
@Composable
fun ConnectionBadges(wifi: WifiQuality, haDown: Boolean, modifier: Modifier = Modifier) {
    if (wifi == WifiQuality.Good && !haDown) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        when (wifi) {
            WifiQuality.Disconnected -> Icon(painterResource(R.drawable.ic_wifi_off), stringResource(R.string.net_wifi_off), Modifier.size(22.dp), tint = Red)
            WifiQuality.Weak -> Icon(painterResource(R.drawable.ic_wifi_weak), stringResource(R.string.net_wifi_weak), Modifier.size(22.dp), tint = HdColors.SystemOrange)
            WifiQuality.NoInternet -> Icon(painterResource(R.drawable.ic_wifi_off), stringResource(R.string.net_wifi_no_internet), Modifier.size(22.dp), tint = HdColors.SystemOrange)
            WifiQuality.Good -> Unit
        }
        if (haDown) Icon(painterResource(R.drawable.ic_cloud_off), stringResource(R.string.net_ha_off), Modifier.size(22.dp), tint = HdColors.SystemOrange)
    }
}
