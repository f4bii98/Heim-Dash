package de.heimdash.data

import de.heimdash.tr
import de.heimdash.R
import androidx.compose.runtime.mutableStateListOf
import de.heimdash.assistant.intent.Normalizer
import java.time.Duration
import java.time.Instant

enum class TimerPhase { Running, Paused, Ringing }
enum class TimerKind { Timer, Alarm, Reminder }

/**
 * Ein Küchentimer, unveränderlich; jede Aktion ersetzt ihn in [Timers.entries]. Gespeichert wird der Endzeitpunkt,
 * nicht die Restzeit, damit ein laufender Timer einen Neustart der App übersteht.
 */
data class TimerEntry(
    val id: Long,
    /** Optional, z. B. „Pizza“. */
    val name: String?,
    /** Länge wie gestartet, für „Wiederholen“ und die Liste der letzten Timer. */
    val original: Duration,
    /** Länge samt „+1 Min“, Bezug für den Ring. */
    val duration: Duration,
    val phase: TimerPhase,
    /** Läuft: Ende. Klingelt: seit wann. Pausiert: ohne Bedeutung. */
    val endsAt: Instant,
    /** Nur pausiert: Restzeit beim Anhalten. */
    val pausedRemaining: Duration = Duration.ZERO,
    val kind: TimerKind = TimerKind.Timer,
) {
    /** Restzeit, nie negativ. */
    fun remaining(now: Instant): Duration = when (phase) {
        TimerPhase.Running -> Duration.between(now, endsAt).coerceAtLeast(Duration.ZERO)
        TimerPhase.Paused -> pausedRemaining
        TimerPhase.Ringing -> Duration.ZERO
    }

    /** Anteil der verbleibenden Zeit, 1 beim Start, 0 beim Ablauf. */
    fun fraction(now: Instant): Float =
        (remaining(now).toMillis().toFloat() / duration.toMillis().coerceAtLeast(1)).coerceIn(0f, 1f)

    /** „Pizza-Timer“ oder „Timer“, für Anzeige und Sprache. */
    val title: String get() = when (kind) {
        TimerKind.Timer -> name?.let { tr(R.string.timer_named, it) } ?: tr(R.string.app_timer)
        TimerKind.Alarm -> name?.let { tr(R.string.timer_alarm_named, it) } ?: tr(R.string.app_alarms)
        TimerKind.Reminder -> name?.let { tr(R.string.timer_reminder_named, it) } ?: tr(R.string.timer_reminder)
    }
}

/** Ein zuletzt benutzter Timer zum erneuten Starten. */
data class RecentTimer(val name: String?, val duration: Duration)

/** Wo [Timers] seinen Zustand ablegt; in der App SharedPreferences, in Tests eine Variable. */
interface TimerStorage {
    fun load(): String?
    fun save(data: String)
}

/**
 * Alle Timer dieses Tablets. Mehrere laufen gleichzeitig; abgelaufene klingeln, bis sie gestoppt, verlängert
 * oder wiederholt werden. [tick] muss regelmäßig laufen (siehe `TimerAlarm`), damit Abläufe erkannt werden.
 */
class Timers(private val clock: () -> Instant = Instant::now) {
    val entries = mutableStateListOf<TimerEntry>()
    val recents = mutableStateListOf<RecentTimer>()
    private var storage: TimerStorage? = null

    /** Lädt den gespeicherten Zustand. Während der Pause abgelaufene Timer klingeln, sehr alte verfallen. */
    fun attach(storage: TimerStorage) {
        this.storage = storage
        val (saved, recent) = TimerCodec.decode(storage.load().orEmpty())
        val now = clock()
        entries.setAll(saved.mapNotNull { e ->
            val overdue = e.phase == TimerPhase.Running && !now.isBefore(e.endsAt) ||
                e.phase == TimerPhase.Ringing
            if (overdue && Duration.between(e.endsAt, now) > MissedLimit) null else e
        })
        recents.setAll(recent)
        tick(now)
    }

    /** Laufend oder pausiert. */
    val active get() = entries.filter { it.phase != TimerPhase.Ringing }
    val ringing get() = entries.filter { it.phase == TimerPhase.Ringing }

    fun start(length: Duration, name: String? = null, kind: TimerKind = TimerKind.Timer): TimerEntry {
        require(!length.isNegative && !length.isZero) { "Zeitpunkt muss in der Zukunft liegen" }
        val clean = name?.trim()?.takeIf { it.isNotEmpty() }
        val entry = TimerEntry(
            id = (entries.maxOfOrNull { it.id } ?: 0) + 1,
            name = clean,
            original = length,
            duration = length,
            phase = TimerPhase.Running,
            endsAt = clock() + length,
            kind = kind,
        )
        entries.add(entry)
        if (kind == TimerKind.Timer) remember(RecentTimer(clean, length))
        persist()
        return entry
    }

    fun pause(id: Long) = update(id) {
        if (it.phase != TimerPhase.Running) it
        else it.copy(phase = TimerPhase.Paused, pausedRemaining = it.remaining(clock()))
    }

    fun resume(id: Long) = update(id) {
        if (it.phase != TimerPhase.Paused) it
        else it.copy(phase = TimerPhase.Running, endsAt = clock() + it.pausedRemaining)
    }

    /** Eine Minute mehr; ein klingelnder Timer läuft dann noch eine Minute. */
    fun addMinute(id: Long) = update(id) {
        val minute = Duration.ofMinutes(1)
        when (it.phase) {
            TimerPhase.Running -> it.copy(endsAt = it.endsAt + minute, duration = it.duration + minute)
            TimerPhase.Paused -> it.copy(pausedRemaining = it.pausedRemaining + minute, duration = it.duration + minute)
            TimerPhase.Ringing -> it.copy(phase = TimerPhase.Running, endsAt = clock() + minute, duration = minute)
        }
    }

    /** Noch einmal mit der ursprünglichen Länge. */
    fun repeat(id: Long) = update(id) {
        it.copy(phase = TimerPhase.Running, endsAt = clock() + it.original, duration = it.original)
    }

    /** Abbrechen oder, wenn er klingelt, stoppen. */
    fun cancel(id: Long) {
        if (entries.removeAll { it.id == id }) persist()
    }

    fun stopRinging() {
        if (entries.removeAll { it.phase == TimerPhase.Ringing }) persist()
    }

    fun cancelAll() {
        if (entries.isEmpty()) return
        entries.clear()
        persist()
    }

    fun get(id: Long) = entries.firstOrNull { it.id == id }

    /** Timer mit diesem Namen; Groß- und Kleinschreibung sowie Umlaute egal. */
    fun named(name: String): List<TimerEntry> {
        val key = nameKey(name)
        return entries.filter { it.name != null && nameKey(it.name) == key }
    }

    /** Markiert abgelaufene Timer als klingelnd und gibt sie zurück. */
    fun tick(now: Instant = clock()): List<TimerEntry> {
        val due = entries.filter { it.phase == TimerPhase.Running && !now.isBefore(it.endsAt) }
        if (due.isEmpty()) return emptyList()
        for (e in due) {
            val i = entries.indexOfFirst { it.id == e.id }
            entries[i] = e.copy(phase = TimerPhase.Ringing)
        }
        persist()
        return due
    }

    /** Nächster Ablauf eines laufenden Timers, für den Wecker im System. */
    fun nextEnd(): Instant? = entries.filter { it.phase == TimerPhase.Running }.minOfOrNull { it.endsAt }

    private fun update(id: Long, change: (TimerEntry) -> TimerEntry) {
        val i = entries.indexOfFirst { it.id == id }
        if (i < 0) return
        val next = change(entries[i])
        if (next == entries[i]) return
        entries[i] = next
        persist()
    }

    private fun remember(recent: RecentTimer) {
        recents.removeAll { it.duration == recent.duration && it.name?.let(::nameKey) == recent.name?.let(::nameKey) }
        recents.add(0, recent)
        while (recents.size > MaxRecents) recents.removeAt(recents.lastIndex)
    }

    private fun persist() {
        storage?.save(TimerCodec.encode(entries, recents))
    }

    companion object {
        /** So lange nach dem Ablauf klingelt ein Timer nach einem Neustart noch nach. */
        val MissedLimit: Duration = Duration.ofMinutes(15)
        const val MaxRecents = 6

        fun nameKey(name: String) = Normalizer.fold(name.lowercase()).filter { it.isLetterOrDigit() }
    }
}

/** Zeilenformat für [TimerStorage]: Felder mit Tab getrennt, Namen ohne Tab und Zeilenumbruch. */
object TimerCodec {
    fun encode(entries: List<TimerEntry>, recents: List<RecentTimer>): String = buildString {
        for (e in entries) {
            appendLine(
                listOf(
                    "T", e.id, e.phase.name, e.original.toMillis(), e.duration.toMillis(),
                    e.endsAt.toEpochMilli(), e.pausedRemaining.toMillis(), clean(e.name), e.kind.name,
                ).joinToString("\t"),
            )
        }
        for (r in recents) appendLine(listOf("R", r.duration.toMillis(), clean(r.name)).joinToString("\t"))
    }

    fun decode(data: String): Pair<List<TimerEntry>, List<RecentTimer>> {
        val entries = mutableListOf<TimerEntry>()
        val recents = mutableListOf<RecentTimer>()
        for (line in data.lineSequence()) {
            val f = line.split('\t')
            runCatching {
                when (f[0]) {
                    "T" -> entries += TimerEntry(
                        id = f[1].toLong(),
                        phase = TimerPhase.valueOf(f[2]),
                        original = Duration.ofMillis(f[3].toLong()),
                        duration = Duration.ofMillis(f[4].toLong()),
                        endsAt = Instant.ofEpochMilli(f[5].toLong()),
                        pausedRemaining = Duration.ofMillis(f[6].toLong()),
                        name = f.getOrNull(7)?.takeIf { it.isNotEmpty() },
                        kind = f.getOrNull(8)?.let { runCatching { TimerKind.valueOf(it) }.getOrNull() } ?: TimerKind.Timer,
                    )
                    "R" -> recents += RecentTimer(f.getOrNull(2)?.takeIf { it.isNotEmpty() }, Duration.ofMillis(f[1].toLong()))
                }
            }
        }
        return entries to recents
    }

    private fun clean(name: String?) = name.orEmpty().replace(Regex("[\t\r\n]"), " ")
}

private fun Duration.coerceAtLeast(min: Duration) = if (this < min) min else this

private fun <T> MutableList<T>.setAll(items: List<T>) {
    clear()
    addAll(items)
}

/** `15 MIN`, `45 SEK`, `1 MIN 30 SEK`, `1 H 30 MIN`, `1 H` – wie die Beschriftung bei HouseView. */
fun Duration.caption(): String {
    val h = toHours()
    val m = toMinutesPart()
    val s = toSecondsPart()
    return buildList {
        if (h > 0) add("$h H")
        if (m > 0) add(tr(R.string.timer_min, m))
        if (s > 0 && h == 0L) add(tr(R.string.timer_sec, s))
    }.ifEmpty { listOf(tr(R.string.timer_zero_sec)) }.joinToString(" ")
}

/** `m:ss`, ab einer Stunde `h:mm:ss`. */
fun Duration.clockText(): String {
    // Aufrunden, damit eine frisch gestartete 15-Minuten-Uhr 15:00 zeigt und nicht 14:59.
    val total = (toMillis() + 999) / 1000
    val h = total / 3600
    val m = total % 3600 / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
