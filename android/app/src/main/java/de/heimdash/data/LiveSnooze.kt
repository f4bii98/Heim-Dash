package de.heimdash.data

import de.heimdash.tr
import de.heimdash.R
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.time.Duration
import java.time.Instant

/**
 * „In 30 Min.“, „In 1 Std.“: ausgeblendete Live-Aktivitäten, je `id` der Zeitpunkt, an dem sie wiederkommen und
 * erinnern. Rein, damit testbar; [LiveSnoozes] hält den Stand und speichert ihn.
 */
data class LiveSnoozeState(val until: Map<String, Instant> = emptyMap()) {

    /** Blendet [id] für [duration] ab [now] aus. Ein neues Schlummern ersetzt ein laufendes. */
    fun snooze(id: String, now: Instant, duration: Duration): LiveSnoozeState = copy(until = until + (id to now.plus(duration)))

    /** Ob [id] zum Zeitpunkt [now] noch schlummert. */
    fun isHidden(id: String, now: Instant): Boolean = until[id]?.let { now < it } == true

    /** Schlummern von [id] beenden, ohne zu erinnern (etwa nach „Erledigt“). */
    fun clear(id: String): LiveSnoozeState = if (id in until) copy(until = until - id) else this

    /**
     * Abgelaufene Einträge austragen. Zurück kommen die `id`s, an die jetzt erinnert werden soll, und der neue Stand.
     * Wer länger als [maxLate] überfällig ist (Tablet war aus, App lief nicht), kommt still wieder, ohne Erinnerung.
     */
    fun takeDue(now: Instant, maxLate: Duration = MaxLate): Pair<List<String>, LiveSnoozeState> {
        val over = until.filterValues { it <= now }
        if (over.isEmpty()) return emptyList<String>() to this
        val remind = over.filterValues { Duration.between(it, now) <= maxLate }.entries.sortedBy { it.value }.map { it.key }
        return remind to copy(until = until - over.keys)
    }

    /** Als Menge für SharedPreferences: „<Epoch-Millisekunden>|<id>“. */
    fun encode(): Set<String> = until.mapTo(LinkedHashSet()) { (id, at) -> "${at.toEpochMilli()}|$id" }

    companion object {
        /** Wählbare Zeiten in Minuten, wie die Knöpfe beim Aufklappen. */
        val Choices = listOf(30, 60)

        /** Länger überfällige Erinnerungen fallen still weg. */
        val MaxLate: Duration = Duration.ofHours(2)

        /** Liest [encode]; kaputte Einträge werden übergangen. */
        fun decode(raw: Set<String>?): LiveSnoozeState = LiveSnoozeState(
            raw.orEmpty().mapNotNull { entry ->
                val bar = entry.indexOf('|')
                if (bar <= 0 || bar == entry.lastIndex) return@mapNotNull null
                val ms = entry.substring(0, bar).toLongOrNull() ?: return@mapNotNull null
                entry.substring(bar + 1) to Instant.ofEpochMilli(ms)
            }.toMap(),
        )
    }
}

/** Beschriftung der Schlummer-Knöpfe: „In 30 Min.“, „In 1 Std.“, „In 2 Std.“. */
fun snoozeLabel(minutes: Int): String = when {
    minutes < 60 -> tr(R.string.snooze_min, minutes)
    minutes % 60 == 0 -> tr(R.string.snooze_h, minutes / 60)
    else -> tr(R.string.snooze_h_min, minutes / 60, minutes % 60)
}

/**
 * Stand der geschlummerten Live-Aktivitäten, übersteht Neustarts (SharedPreferences). Auf dem Hauptthread.
 * [remind] ist die Aktivität, an die gerade erinnert werden soll; die Dynamic Island klappt sie auf und setzt es
 * zurück.
 */
object LiveSnoozes {
    private const val Prefs = "live_snooze"
    private const val Key = "until"

    var state by mutableStateOf(LiveSnoozeState())
        private set

    var remind by mutableStateOf<String?>(null)

    private var context: Context? = null

    fun load(context: Context) {
        if (this.context != null) return
        this.context = context.applicationContext
        state = LiveSnoozeState.decode(prefs()?.getStringSet(Key, null))
    }

    fun isHidden(id: String, now: Instant): Boolean = state.isHidden(id, now)

    fun snooze(id: String, minutes: Int, now: Instant = Instant.now()) = save(state.snooze(id, now, Duration.ofMinutes(minutes.toLong())))

    fun clear(id: String) = save(state.clear(id))

    /** Abgelaufene austragen; zurück kommen die `id`s, an die jetzt erinnert werden soll. */
    fun takeDue(now: Instant): List<String> {
        val (due, next) = state.takeDue(now)
        if (next != state) save(next)
        return due
    }

    private fun save(next: LiveSnoozeState) {
        if (next == state) return
        state = next
        prefs()?.edit { putStringSet(Key, next.encode()) }
    }

    private fun prefs() = context?.getSharedPreferences(Prefs, Context.MODE_PRIVATE)
}
