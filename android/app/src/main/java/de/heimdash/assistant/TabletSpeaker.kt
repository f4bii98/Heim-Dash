package de.heimdash.assistant

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager

/**
 * Eingebauter Lautsprecher und eingebautes Mikrofon des Tablets. Sprache, Töne und Zuhören laufen immer hierüber,
 * auch wenn ein Bluetooth-Lautsprecher verbunden ist: Bluetooth ist für Musik da, nicht für Antworten des Assistenten.
 */
object TabletSpeaker {
    @Volatile private var audio: AudioManager? = null

    fun init(context: Context) {
        if (audio == null) audio = context.applicationContext.getSystemService(AudioManager::class.java)
    }

    /** Eingebauter Lautsprecher; `null`, wenn es keinen gibt oder [init] noch nicht lief. */
    fun output(): AudioDeviceInfo? =
        audio?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }

    /** Eingebautes Mikrofon; `null`, wenn es keins gibt oder [init] noch nicht lief. */
    fun input(): AudioDeviceInfo? =
        audio?.getDevices(AudioManager.GET_DEVICES_INPUTS)?.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }

    /** Läuft Medienton gerade über Bluetooth? Dann muss Androids Stimme den Umweg über eine Datei gehen. */
    fun bluetoothConnected(): Boolean = audio?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.any {
        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
    } == true
}
