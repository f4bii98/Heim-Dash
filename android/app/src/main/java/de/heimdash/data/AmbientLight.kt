package de.heimdash.data

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.time.LocalTime

/**
 * Umgebungshelligkeit für die automatische Displayhelligkeit.
 *
 * Gemessen wird mit dem Lichtsensor, falls das Tablet einen hat: Er misst direkt in Lux und kostet fast nichts. Ohne
 * Sensor schätzt die Frontkamera aus dem Bild, das sie für Bewegung und Gesichter ohnehin aufnimmt (mittlere Luma
 * geteilt durch Belichtungszeit mal ISO). Beide liefern höchstens eine Messung pro Sekunde, auf einem
 * Hintergrund-Thread; geglättet wird dort mit [AmbientFilter]. Der Hauptthread erfährt nur echte Änderungen.
 *
 * Der Helligkeitsregler im Kontrollzentrum setzt bei eingeschalteter Automatik einen [offset], wie bei iOS.
 */
object AmbientLight {
    private const val Prefs = "display"
    private const val OffsetKey = "brightness_offset"
    private const val SampleMs = 1_000L
    /** So lange nach einer Bewegung am Regler folgt die Helligkeit ohne Überblenden. */
    private const val UserFollowMs = 600L

    /** Geglättete Umgebungshelligkeit 0..1 oder `null`, solange nichts gemessen ist. Nur der Hauptthread schreibt. */
    var ambient by mutableStateOf<Float?>(null)
        private set

    /** Lux vom Sensor oder Szenenmaß der Kamera, zur Anzeige in den Einstellungen. */
    var reading by mutableStateOf<String?>(null)
        private set

    /** Versatz des Reglers zur Automatik, siehe [BrightnessCurve.withOffset]. */
    var offset by mutableFloatStateOf(0f)
        private set

    /** Von Hand gewählte Helligkeit bei ausgeschalteter Automatik; `null` heißt Systemhelligkeit. */
    var manual by mutableStateOf<Float?>(null)
        private set

    private var userAt = Long.MIN_VALUE / 2
    private val main = Handler(Looper.getMainLooper())
    private var appContext: Context? = null

    private val filter = AmbientFilter()
    private var lastCameraAt = Long.MIN_VALUE / 2
    private var lastReading: String? = null

    private var sensorManager: SensorManager? = null
    private var sensor: Sensor? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var listening = false
    @Volatile private var lux = -1f

    fun load(context: Context) {
        appContext = context.applicationContext
        offset = context.getSharedPreferences(Prefs, Context.MODE_PRIVATE).getFloat(OffsetKey, 0f)
    }

    fun hasSensor(context: Context): Boolean {
        if (sensorManager == null) {
            sensorManager = context.applicationContext.getSystemService(SensorManager::class.java)
            sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)
        }
        return sensor != null
    }

    /** Sensor nur, solange die Helligkeit geregelt wird und HeimDash sichtbar ist. Auf dem Hauptthread aufrufen. */
    fun listen(context: Context, on: Boolean) {
        if (!hasSensor(context) || on == listening) return
        listening = on
        if (on) {
            val t = HandlerThread("Umgebungslicht", Process.THREAD_PRIORITY_BACKGROUND).also { it.start() }
            val h = Handler(t.looper)
            thread = t
            handler = h
            sensorManager?.registerListener(listener, sensor, SampleMs.toInt() * 1_000, h)
            h.postDelayed(tick, SampleMs)
        } else {
            sensorManager?.unregisterListener(listener)
            handler?.removeCallbacks(tick)
            thread?.quitSafely()
            thread = null
            handler = null
        }
    }

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val first = lux < 0f
            lux = event.values[0].coerceAtLeast(0f)
            // Der erste Wert gleich, damit nach dem Start nicht eine Sekunde die Systemhelligkeit gilt.
            if (first) offerSensor()
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    /**
     * Einmal pro Sekunde den letzten Sensorwert in den Filter geben. Lichtsensoren melden nur Änderungen; ohne diesen
     * Takt bliebe der Filter bei gleichbleibendem Licht stehen.
     */
    private val tick = object : Runnable {
        override fun run() {
            offerSensor()
            handler?.postDelayed(this, SampleMs)
        }
    }

    private fun offerSensor() {
        val l = lux
        if (l < 0f) return
        offer(BrightnessCurve.luxAmbient(l), "${l.toInt()} lx")
    }

    /**
     * Messung aus dem Kamerabild, auf dem Kamera-Thread aufrufen. [luma] 0..255, [exposureSec] und [iso] aus dem
     * Aufnahmeergebnis. Mit Lichtsensor wird die Kamera nicht gebraucht.
     */
    fun fromCamera(luma: Float, exposureSec: Float, iso: Int) {
        if (sensor != null) return
        val now = SystemClock.uptimeMillis()
        if (now - lastCameraAt < SampleMs) return
        val a = BrightnessCurve.cameraAmbient(luma, exposureSec, iso) ?: return
        lastCameraAt = now
        offer(a, "Kamera %.1f".format(BrightnessCurve.cameraScene(luma, exposureSec, iso)))
    }

    /** Läuft auf dem Sensor- oder Kamera-Thread. */
    private fun offer(a: Float, text: String) {
        val changed = synchronized(filter) { filter.offer(a, SystemClock.uptimeMillis()) }
        val newReading = text.takeIf { it != lastReading }
        lastReading = text
        if (changed != null || newReading != null) main.post {
            if (changed != null) ambient = changed
            if (newReading != null) reading = newReading
        }
    }

    /** Automatische Displayhelligkeit ohne Versatz; ohne Messung nur nach der Uhr. */
    fun autoLevel(minuteOfDay: Int): Float =
        BrightnessCurve.level(ambient ?: BrightnessCurve.clockAmbient(minuteOfDay), minuteOfDay)

    /** Gewünschte Fensterhelligkeit 0..1, oder -1 für die Systemhelligkeit. */
    fun target(auto: Boolean, minuteOfDay: Int): Float =
        if (auto) BrightnessCurve.withOffset(autoLevel(minuteOfDay), offset) else manual ?: -1f

    /** Der Nutzer hat am Regler [wanted] gewählt: mit Automatik als Versatz, sonst als feste Helligkeit. Hauptthread. */
    fun userSet(wanted: Float, auto: Boolean) {
        userAt = SystemClock.uptimeMillis()
        if (auto) {
            offset = BrightnessCurve.offsetFor(autoLevel(nowMinute()), wanted)
            // Beim Ziehen kommen viele Werte; gespeichert wird erst, wenn eine halbe Sekunde Ruhe ist.
            main.removeCallbacks(saveOffset)
            main.postDelayed(saveOffset, 500)
        } else {
            manual = wanted.coerceIn(BrightnessCurve.Floor, 1f)
        }
    }

    /** Versatz und Handwert vergessen, etwa beim Umschalten der Automatik. */
    fun resetUser() {
        offset = 0f
        manual = null
        main.removeCallbacks(saveOffset)
        saveOffset.run()
    }

    /** Ob der Regler gerade bewegt wird; dann ohne Überblenden folgen. */
    fun userActive(): Boolean = SystemClock.uptimeMillis() - userAt < UserFollowMs

    private val saveOffset = Runnable {
        appContext?.getSharedPreferences(Prefs, Context.MODE_PRIVATE)?.edit { putFloat(OffsetKey, offset) }
    }

    fun nowMinute(): Int = LocalTime.now().let { it.hour * 60 + it.minute }
}
