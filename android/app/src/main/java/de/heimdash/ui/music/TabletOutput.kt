package de.heimdash.ui.music

import de.heimdash.ui.AppText
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRouter2
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import de.heimdash.R
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/**
 * Lautstärke und Ausgabe des Tablets für YouTube Music, das direkt hier abspielt.
 * Android leitet Musik selbst auf einen verbundenen Bluetooth-Lautsprecher um; HeimDash zeigt ihn an
 * und öffnet zum Wechseln die Systemauswahl bzw. die Bluetooth-Einstellungen.
 */
internal class TabletOutput(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)

    var volume by mutableFloatStateOf(read())
        private set
    /** Name des externen Lautsprechers bzw. Kopfhörers, null fürs Tablet selbst. */
    var external by mutableStateOf<String?>(null)
        private set

    var externalType by mutableIntStateOf(AudioDeviceInfo.TYPE_UNKNOWN)
        private set
    val onBluetooth get() = externalType in BluetoothTypes
    val deviceIcon get() = if (externalType in setOf(AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET) ||
        external.orEmpty().lowercase().let { name -> listOf("headphone", "headset", "airpod", "earbud", "kopfhörer").any(name::contains) }) R.drawable.ic_headphones else R.drawable.ic_speaker

    private fun read() = audio.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat()

    fun set(value: Float) {
        val steps = (value.coerceIn(0f, 1f) * max).let { Math.round(it) }
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, steps, 0)
        volume = value.coerceIn(0f, 1f)
    }

    private fun refreshDevice() {
        val wanted = BluetoothTypes + setOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET)
        val device = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type in wanted }
        externalType = device?.type ?: AudioDeviceInfo.TYPE_UNKNOWN
        external = device?.let { it.productName?.toString()?.takeIf(String::isNotBlank) ?: if (onBluetooth) AppText.get(R.string.music_bluetooth) else AppText.get(R.string.music_headphones) }

    }

    private companion object {
        val BluetoothTypes = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLE_HEADSET)
    }

    /** Hört auf Lautstärketasten und neue Geräte, solange die Musik-App sichtbar ist. */
    fun watch(): () -> Unit {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) { volume = read() }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter("android.media.VOLUME_CHANGED_ACTION"), ContextCompat.RECEIVER_NOT_EXPORTED)
        val devices = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) { refreshDevice(); volume = read() }
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) { refreshDevice(); volume = read() }
        }
        audio.registerAudioDeviceCallback(devices, Handler(Looper.getMainLooper()))
        volume = read(); refreshDevice()
        return {
            context.unregisterReceiver(receiver)
            audio.unregisterAudioDeviceCallback(devices)
        }
    }

    /** Ab Android 14 die Ausgabeauswahl des Systems, sonst die Bluetooth-Einstellungen. */
    fun openPicker(): Boolean {
        if (Build.VERSION.SDK_INT >= 34 && runCatching { MediaRouter2.getInstance(context).showSystemOutputSwitcher() }.getOrDefault(false)) return true
        return openBluetooth()
    }

    fun openBluetooth(): Boolean = runCatching {
        context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
}

@Composable
internal fun rememberTabletOutput(): TabletOutput {
    val context = LocalContext.current.applicationContext
    val output = remember { TabletOutput(context) }
    DisposableEffect(output) {
        val release = output.watch()
        onDispose { release() }
    }
    return output
}
