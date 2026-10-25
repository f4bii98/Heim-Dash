package de.heimdash.data

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateListOf
import java.net.Inet6Address
import java.net.InetAddress
import java.util.concurrent.Executors

/** Ein Home-Assistant-Server im Heimnetz. */
data class HaServer(val name: String, val url: String)

/**
 * Sucht Home Assistant im WLAN. Home Assistant meldet sich per mDNS als `_home-assistant._tcp`
 * und nennt im TXT-Eintrag seinen Namen und seine Adresse im Heimnetz.
 */
class HaDiscovery(context: Context) {
    private val nsd = context.getSystemService(NsdManager::class.java)
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var listener: NsdManager.DiscoveryListener? = null

    val servers = mutableStateListOf<HaServer>()

    fun start() {
        if (listener != null) return
        val l = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) = resolve(info)
            override fun onServiceLost(info: NsdServiceInfo) = Unit
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { listener = null }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        listener = l
        nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, l)
    }

    fun stop() {
        listener?.let { runCatching { nsd.stopServiceDiscovery(it) } }
        listener = null
    }

    private fun resolve(info: NsdServiceInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            nsd.registerServiceInfoCallback(info, executor, object : NsdManager.ServiceInfoCallback {
                override fun onServiceUpdated(resolved: NsdServiceInfo) {
                    runCatching { nsd.unregisterServiceInfoCallback(this) }
                    val address = resolved.hostAddresses.firstOrNull { it !is Inet6Address } ?: resolved.hostAddresses.firstOrNull()
                    found(resolved, address)
                }

                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit
                override fun onServiceLost() = Unit
                override fun onServiceInfoCallbackUnregistered() = Unit
            })
        } else {
            @Suppress("DEPRECATION")
            nsd.resolveService(info, object : NsdManager.ResolveListener {
                override fun onServiceResolved(resolved: NsdServiceInfo) = found(resolved, resolved.host)
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
            })
        }
    }

    private fun found(resolved: NsdServiceInfo, address: InetAddress?) {
        val txt = resolved.attributes.mapValues { (_, v) -> v?.toString(Charsets.UTF_8).orEmpty() }
        val url = txt["internal_url"]?.takeIf { it.isNotBlank() }
            ?: txt["base_url"]?.takeIf { it.isNotBlank() }
            ?: address?.let { "http://${it.hostAddress}:${resolved.port}" }
            ?: return
        val server = HaServer(txt["location_name"]?.takeIf { it.isNotBlank() } ?: resolved.serviceName, url.trimEnd('/'))
        // Listen von Compose nur auf dem Hauptthread ändern.
        main.post { if (servers.none { it.url == server.url }) servers += server }
    }

    private companion object {
        const val SERVICE_TYPE = "_home-assistant._tcp"
    }
}
