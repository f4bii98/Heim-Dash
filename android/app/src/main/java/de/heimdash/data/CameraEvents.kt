package de.heimdash.data

import de.heimdash.AppLanguage

import androidx.annotation.StringRes

import de.heimdash.tr
import de.heimdash.R
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Was eine Kamera gesehen hat; bestimmt Text und Symbol in der Ereignisliste. Höhere [priority] gewinnt beim Zusammenfassen. */
enum class CameraEventKind(val priority: Int, @StringRes val labelRes: Int) {
    Doorbell(4, R.string.ce_doorbell),
    Person(3, R.string.ce_person),
    Vehicle(2, R.string.ce_vehicle),
    Animal(2, R.string.ce_animal),
    Motion(1, R.string.ce_motion),
    Sound(0, R.string.ce_sound),
    ;

    val label: String get() = tr(labelRes)
}

/**
 * Eine Entität, aus deren Verlauf Ereignisse werden: ein `binary_sensor.*` (an = Ereignis läuft) oder
 * eine `event.*`-Entität (jeder neue Zeitstempel ist ein Ereignis, etwa ein Klingeldruck).
 */
data class CameraEventSource(val entityId: String, val kind: CameraEventKind) {
    val isEventEntity get() = entityId.startsWith("event.")
}

/** Ein Ereignis mit Beginn und, wenn es schon vorbei ist, Ende. */
data class CameraEvent(val kind: CameraEventKind, val start: Instant, val end: Instant?) {
    val durationSeconds: Long? get() = end?.let { (it.epochSecond - start.epochSecond).coerceAtLeast(0) }
}

/** Abschnitt der Ereignisliste: „Heute“, „Gestern“ oder ein Datum. */
data class CameraEventDay(val title: String, val events: List<CameraEvent>)

object CameraEvents {
    /** So weit zurück reicht die Liste; die History von Home Assistant hält meist zehn Tage. */
    const val DAYS = 2L

    private val Ignored = setOf("connectivity", "problem", "tamper", "update", "battery", "battery_charging", "power", "plug", "running", "safety")

    /**
     * Ob und als was eine Entität am Kamera-Gerät Ereignisse liefert. [deviceClass] kommt aus den Attributen,
     * Namen helfen bei Integrationen ohne passende Klasse (ONVIF „Person Detection“, Frigate „…_person_occupancy“).
     */
    fun classify(entityId: String, deviceClass: String?, name: String?): CameraEventKind? {
        val domain = entityId.substringBefore('.')
        if (domain != "binary_sensor" && domain != "event") return null
        if (deviceClass in Ignored) return null
        val text = (entityId + " " + name.orEmpty()).lowercase(Locale.ROOT)
        return when {
            deviceClass == "doorbell" || listOf("doorbell", "klingel", "ring", "button_press").any { it in text } -> CameraEventKind.Doorbell
            listOf("person", "people", "face").any { it in text } -> CameraEventKind.Person
            listOf("vehicle", "car_", "_car", "fahrzeug", "auto").any { it in text } -> CameraEventKind.Vehicle
            listOf("animal", "dog", "cat", "pet", "tier", "hund", "katze").any { it in text } -> CameraEventKind.Animal
            deviceClass == "sound" || listOf("sound", "audio", "geräusch", "noise", "cry").any { it in text } -> CameraEventKind.Sound
            deviceClass in setOf("motion", "occupancy", "presence", "moving") || listOf("motion", "bewegung", "cell").any { it in text } -> CameraEventKind.Motion
            domain == "event" -> CameraEventKind.Motion
            else -> null
        }
    }

    /**
     * Ereignisse aus der Antwort von `history/history_during_period` (kompaktes Format: `s` Zustand,
     * `lc`/`lu` Sekunden seit 1970). Überlappende Ereignisse verschiedener Sensoren derselben Kamera,
     * etwa Bewegung und Person zugleich, werden zu einem zusammengefasst; der wichtigere Typ gewinnt.
     * Neueste zuerst.
     */
    fun parse(history: JSONObject, sources: List<CameraEventSource>, since: Instant): List<CameraEvent> {
        val raw = mutableListOf<CameraEvent>()
        for (source in sources) {
            val rows = history.optJSONArray(source.entityId) ?: continue
            var openSince: Instant? = null
            var previous: String? = null
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                val state = row.optString("s")
                val at = row.time() ?: continue
                if (source.isEventEntity) {
                    // Der Zustand ist der Zeitstempel des letzten Ereignisses; jeder neue ist ein Druck oder eine Erkennung.
                    val stamp = runCatching { java.time.OffsetDateTime.parse(state).toInstant() }.recoverCatching { Instant.parse(state) }.getOrNull()
                    if (stamp != null && state != previous && !stamp.isBefore(since)) raw += CameraEvent(source.kind, stamp, stamp)
                    previous = state
                    continue
                }
                when (state) {
                    "on" -> if (openSince == null) openSince = at
                    else -> openSince?.let {
                        raw += CameraEvent(source.kind, maxOf(it, since), at)
                        openSince = null
                    }
                }
            }
            openSince?.let { raw += CameraEvent(source.kind, maxOf(it, since), null) }
        }
        return merge(raw)
    }

    /** Überlappende oder bis zu [gapSeconds] auseinanderliegende Ereignisse zusammenfassen. */
    internal fun merge(events: List<CameraEvent>, gapSeconds: Long = 5): List<CameraEvent> {
        val sorted = events.sortedBy { it.start }
        val out = mutableListOf<CameraEvent>()
        for (e in sorted) {
            val last = out.lastOrNull()
            val joins = last != null && (last.end == null || !e.start.isAfter(last.end.plusSeconds(gapSeconds)))
            if (joins) {
                val end = if (last.end == null || e.end == null) null else maxOf(last.end, e.end)
                val kind = if (e.kind.priority > last.kind.priority) e.kind else last.kind
                out[out.lastIndex] = CameraEvent(kind, last.start, end)
            } else {
                out += e
            }
        }
        return out.asReversed().toList()
    }

    private val DayFormat: DateTimeFormatter get() = AppLanguage.formatter("EEEE, d. MMMM", "EEEE, MMMM d")

    /** Nach Tagen gruppiert, neueste zuerst. */
    fun byDay(events: List<CameraEvent>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<CameraEventDay> =
        events.groupBy { it.start.atZone(zone).toLocalDate() }
            .toSortedMap(compareByDescending { it })
            .map { (day, list) ->
                val title = when (day) {
                    today -> tr(R.string.day_today)
                    today.minusDays(1) -> tr(R.string.ce_yesterday)
                    else -> DayFormat.format(day)
                }
                CameraEventDay(title, list.sortedByDescending { it.start })
            }

    /** „31 Sek.“, „2 Min.“, „1 Std. 5 Min.“; null läuft noch. */
    fun durationText(seconds: Long?): String = when {
        seconds == null -> tr(R.string.ce_running)
        seconds < 1 -> "kurz"
        seconds < 60 -> tr(R.string.ce_sec, seconds)
        seconds < 3600 -> tr(R.string.ce_min, seconds / 60)
        else -> tr(R.string.ce_h, seconds / 3600) + (seconds % 3600 / 60).takeIf { it > 0 }?.let { tr(R.string.ce_min_part, it) }.orEmpty()
    }

    /** Ein paar Ereignisse für die Demo-Kameras, damit die Liste ohne Home Assistant etwas zeigt. */
    fun demo(cameraId: String, now: Instant): List<CameraEvent> {
        val seed = cameraId.hashCode().toLong().let { if (it < 0) -it else it }
        val kinds = if (cameraId == "door") listOf(CameraEventKind.Person, CameraEventKind.Doorbell, CameraEventKind.Motion, CameraEventKind.Person)
        else listOf(CameraEventKind.Motion, CameraEventKind.Animal, CameraEventKind.Motion, CameraEventKind.Person)
        return (0 until 7).map { i ->
            val start = now.minusSeconds(1_800L + i * (9_000L + (seed % 1_700)) + i * i * 1_100L)
            CameraEvent(kinds[i % kinds.size], start, start.plusSeconds(8L + (seed / (i + 1)) % 80))
        }
    }

    private fun JSONObject.time(): Instant? {
        val seconds = when {
            has("lc") -> optDouble("lc")
            has("lu") -> optDouble("lu")
            else -> return null
        }
        if (seconds.isNaN()) return null
        return Instant.ofEpochMilli((seconds * 1000).toLong())
    }
}

/**
 * Vorschaubilder für die Ereignisliste. Home Assistant hebt alte Kamerabilder nicht auf; deshalb holt das Tablet
 * beim Beginn eines Ereignisses selbst ein kleines Standbild und legt es in `files/camera-events/` ab.
 * Je Kamera höchstens ein Bild in 30 Sekunden, älter als drei Tage wird gelöscht.
 */
object CameraEventShots {
    private const val TAG = "CameraEventShots"
    private const val MIN_GAP_MS = 30_000L
    private const val KEEP_MS = 3 * 24 * 3_600_000L
    /** Kantenlänge der Vorschaubilder in Pixeln. */
    const val SIZE = 360

    private var dir: File? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lastShot = ConcurrentHashMap<String, Long>()
    private const val PRUNE_GAP_MS = 3_600_000L
    @Volatile private var lastPrune = 0L

    fun init(context: Context) {
        if (dir != null) return
        dir = File(context.filesDir, "camera-events")
        scope.launch { prune() }
    }

    private fun folder(cameraId: String) = dir?.let { File(it, cameraId.replace(Regex("[^a-zA-Z0-9_.]"), "_")) }

    /** Ein Ereignis beginnt gerade: Standbild holen und ablegen. */
    fun capture(cameraId: String, load: suspend () -> ImageBitmap?) {
        val now = System.currentTimeMillis()
        val last = lastShot[cameraId] ?: 0L
        if (now - last < MIN_GAP_MS) return
        lastShot[cameraId] = now
        val target = folder(cameraId) ?: return
        scope.launch {
            val image = runCatching { load() }.getOrNull() ?: return@launch
            runCatching {
                target.mkdirs()
                File(target, "$now.jpg").outputStream().use { image.asAndroidBitmap().compress(Bitmap.CompressFormat.JPEG, 72, it) }
            }.onFailure { Log.w(TAG, "Vorschaubild nicht gespeichert", it) }
            // Auch im Dauerbetrieb aufräumen, nicht nur beim Start; höchstens einmal pro Stunde.
            if (System.currentTimeMillis() - lastPrune > PRUNE_GAP_MS) prune()
        }
    }

    /** Zeitpunkte (ms) der abgelegten Bilder einer Kamera. */
    suspend fun times(cameraId: String): List<Long> = withContext(Dispatchers.IO) {
        folder(cameraId)?.listFiles()?.mapNotNull { it.name.removeSuffix(".jpg").toLongOrNull() }?.sorted().orEmpty()
    }

    /** Das Bild, das zu einem Ereignis passt: kurz vor bis 20 Sekunden nach Beginn aufgenommen. */
    fun match(times: List<Long>, start: Instant): Long? {
        val ms = start.toEpochMilli()
        return times.filter { it in (ms - 5_000)..(ms + 20_000) }.minByOrNull { kotlin.math.abs(it - ms) }
    }

    suspend fun load(cameraId: String, time: Long): ImageBitmap? = withContext(Dispatchers.IO) {
        val file = folder(cameraId)?.let { File(it, "$time.jpg") }?.takeIf { it.exists() } ?: return@withContext null
        val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565; inSampleSize = 1 }
        runCatching { BitmapFactory.decodeFile(file.path, options)?.asImageBitmap() }.getOrNull()
    }

    private fun prune() {
        lastPrune = System.currentTimeMillis()
        val cutoff = System.currentTimeMillis() - KEEP_MS
        dir?.listFiles()?.forEach { cam ->
            cam.listFiles()?.forEach { f -> if ((f.name.removeSuffix(".jpg").toLongOrNull() ?: 0L) < cutoff) f.delete() }
        }
    }
}
