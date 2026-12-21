package de.heimdash.data

import de.heimdash.tr
import de.heimdash.R
import android.content.Context
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Welcher Sensor gerade benutzt wird. */
enum class PrivacySensor { Camera, Microphone }

/** Ein laufender Zugriff mit lesbarem Grund, z. B. „Wakeword hört zu“. */
data class PrivacyUse(val sensor: PrivacySensor, val label: String)

/**
 * Zentraler Stand, ob HeimDash gerade Kamera oder Mikrofon benutzt, für den Punkt oben wie bei Apple.
 * Nutzer melden sich mit [report] (nur Status, an ihrem Start und Stopp ändert das nichts). Zusätzlich beobachtet
 * [watch] das System: eigene Mikrofon-Aufnahmen und belegte Kameras. So fallen auch Zugriffe auf, die sich nicht
 * selbst melden (z. B. die Profilbild-Kamera); sie erscheinen dann ohne eigenen Namen.
 */
object PrivacyState {
    private val uses = mutableStateMapOf<String, PrivacyUse>()
    private var systemMic by mutableStateOf(false)
    private var busyCameras by mutableStateOf(emptySet<String>())
    private val standby = mutableStateMapOf<String, Boolean>()
    private var watching = false

    /**
     * Eigene Aufnahmen, die das System meldet, zählen nicht, solange nur ein Bereitschafts-Zuhörer läuft ([standby]):
     * Das Wakeword prüft lokal, ob es fiel, und behält nichts. Wie bei „Hey Siri“ erscheint der Punkt erst, wenn
     * wirklich zugehört wird; das meldet die Spracherkennung selbst.
     */
    private val systemMicCounts get() = systemMic && standby.isEmpty()

    val cameraActive get() = uses.any { (key, use) -> key != "face" && use.sensor == PrivacySensor.Camera } ||
        (busyCameras.isNotEmpty() && !uses.containsKey("face"))
    val micActive get() = systemMicCounts || uses.values.any { it.sensor == PrivacySensor.Microphone }

    /** Lesbare Gründe; ohne eigene Meldung nur „Kamera“ bzw. „Mikrofon“. */
    val labels: List<String>
        get() = buildList {
            uses.values.filter { it.sensor == PrivacySensor.Camera }.mapTo(this) { it.label }
            if (isEmpty() && busyCameras.isNotEmpty()) add(tr(R.string.cmn_camera))
            val mic = uses.values.filter { it.sensor == PrivacySensor.Microphone }.map { it.label }
            addAll(mic)
            if (mic.isEmpty() && systemMicCounts) add(tr(R.string.cmn_microphone))
        }.distinct()

    /** Meldet einen Zugriff unter [key] an ([active] = true) oder ab. */
    fun report(key: String, sensor: PrivacySensor, label: String, active: Boolean) {
        if (active) uses[key] = PrivacyUse(sensor, label) else uses.remove(key)
    }

    /** Meldet unter [key] eine Aufnahme an oder ab, die nur auf das Wakeword wartet und keinen Punkt zeigt. */
    fun standby(key: String, active: Boolean) {
        if (active) standby[key] = true else standby.remove(key)
    }

    /** Einmalig beim Start: System-Rückmeldungen zu Aufnahmen und Kameras abonnieren. */
    fun watch(context: Context) {
        if (watching) return
        watching = true
        val main = Handler(Looper.getMainLooper())
        context.getSystemService(AudioManager::class.java)?.let { audio ->
            // Nicht privilegierte Apps sehen hier nur ihre eigenen Aufnahmen.
            systemMic = audio.activeRecordingConfigurations.isNotEmpty()
            audio.registerAudioRecordingCallback(object : AudioManager.AudioRecordingCallback() {
                override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
                    systemMic = configs.isNotEmpty()
                }
            }, main)
        }
        context.getSystemService(CameraManager::class.java)?.registerAvailabilityCallback(object : CameraManager.AvailabilityCallback() {
            override fun onCameraAvailable(cameraId: String) { busyCameras = busyCameras - cameraId }
            override fun onCameraUnavailable(cameraId: String) { busyCameras = busyCameras + cameraId }
        }, main)
    }
}
