package de.heimdash.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/** Wann erinnert wird: am Abend vor der Abholung (Tonne rausstellen) oder am Abholtag selbst. */
enum class WasteReminderDay(val label: String) {
    Eve("Am Vorabend"),
    PickupDay("Am Abholtag"),
}

/**
 * Erinnerung zum Müllrausbringen. Ist an einem Erinnerungstag jemand da, kommt ab [fromHour] bis [untilHour] Uhr
 * höchstens alle [intervalMin] Minuten eine Erinnerung: als Animation ([animation]) und gesprochen ([speak]).
 * „Erledigt“ beendet sie für diesen Tag.
 */
data class WasteReminderSettings(
    val enabled: Boolean = true,
    val day: WasteReminderDay = WasteReminderDay.Eve,
    val fromHour: Int = 15,
    val untilHour: Int = 22,
    val intervalMin: Int = 60,
    val speak: Boolean = true,
    val animation: Boolean = true,
) {
    companion object {
        val FromChoices = (6..21).toList()
        val UntilChoices = (12..23).toList()
        val IntervalChoices = listOf(30, 60, 90, 120)
    }
}

/** Was heute rausmuss; [pickupDate] ist der Abholtag. */
data class WasteDue(val kinds: List<String>, val pickupDate: LocalDate) {
    val title: String get() = joinKinds(kinds)
}

/** Abholungen, an die [now] erinnern soll: die von morgen (Vorabend) oder von heute (Abholtag). */
fun wasteDue(pickups: List<WastePickup>, now: LocalDateTime, settings: WasteReminderSettings): WasteDue? {
    val day = when (settings.day) {
        WasteReminderDay.Eve -> now.toLocalDate().plusDays(1)
        WasteReminderDay.PickupDay -> now.toLocalDate()
    }
    val kinds = pickups.filter { it.date == day }.map { it.title.trim() }.filter { it.isNotEmpty() }.distinct()
    return if (kinds.isEmpty()) null else WasteDue(kinds, day)
}

/**
 * Soll jetzt erinnert werden? Nur im Zeitfenster, nicht nach „Erledigt“ für diesen Abholtag ([doneFor]) und frühestens
 * [WasteReminderSettings.intervalMin] Minuten nach der letzten Erinnerung ([lastAt]).
 */
fun wasteReminderDue(due: WasteDue?, now: LocalDateTime, settings: WasteReminderSettings, lastAt: LocalDateTime?, doneFor: LocalDate?): Boolean {
    if (!settings.enabled || due == null) return false
    if (doneFor == due.pickupDate) return false
    val hour = now.hour
    if (hour < settings.fromHour || hour >= settings.untilHour) return false
    return lastAt == null || Duration.between(lastAt, now).toMinutes() >= settings.intervalMin
}

/** „Gelber Sack“, „Gelber Sack und Papier“, „Bio, Papier und Restmüll“. */
fun joinKinds(items: List<String>): String =
    if (items.size <= 1) items.joinToString() else items.dropLast(1).joinToString(", ") + " und " + items.last()

/** Ein paar abwechselnde, freundlich-witzige Sätze. [variant] wählt einen aus. */
fun wasteReminderSpeech(due: WasteDue, eve: Boolean, variant: Int): String {
    val what = due.title
    val lines = if (eve) listOf(
        "Kleine Erinnerung: Morgen kommt die Müllabfuhr. $what muss heute noch raus.",
        "Psst! Die Tonne möchte heute noch Gassi gehen. $what bitte rausbringen.",
        "Der Müll bringt sich leider nicht von alleine raus. Morgen wird $what abgeholt.",
        "Achtung, Müll-Alarm! Morgen früh kommt die Abfuhr. Wer bringt $what raus?",
        "Ich will ja nicht drängeln, aber: $what. Heute Abend. Raus damit.",
    ) else listOf(
        "Heute ist Abholtag: $what muss raus, falls noch nicht geschehen.",
        "Psst! Heute wird $what abgeholt. Steht die Tonne schon draußen?",
        "Müll-Alarm! Heute kommt die Abfuhr für $what.",
    )
    return lines[Math.floorMod(variant, lines.size)]
}

/** Gespeicherte Einstellungen und Stand der Müll-Erinnerung. Auf dem Hauptthread. */
object WasteReminders {
    private const val Prefs = "waste_reminder"

    var settings by mutableStateOf(WasteReminderSettings())
        private set

    /** Zuletzt erinnert; übersteht Neustarts, damit nach einem Absturz nicht sofort wieder gesprochen wird. */
    var lastAt: LocalDateTime? = null
        private set

    /** Abholtag, für den „Erledigt“ gedrückt wurde. */
    var doneFor by mutableStateOf<LocalDate?>(null)
        private set

    /** Gerade gezeigte Erinnerung; `null`, wenn keine offen ist. */
    var showing by mutableStateOf<WasteDue?>(null)
        private set

    /** Zähler für die Sätze, damit nicht jedes Mal derselbe kommt. */
    var count = 0
        private set

    private var context: Context? = null

    fun load(context: Context) {
        if (this.context != null) return
        this.context = context.applicationContext
        val p = context.getSharedPreferences(Prefs, Context.MODE_PRIVATE)
        val d = WasteReminderSettings()
        settings = WasteReminderSettings(
            enabled = p.getBoolean("enabled", d.enabled),
            day = p.getString("day", null)?.let { raw -> WasteReminderDay.entries.firstOrNull { it.name == raw } } ?: d.day,
            fromHour = p.getInt("from_hour", d.fromHour),
            untilHour = p.getInt("until_hour", d.untilHour),
            intervalMin = p.getInt("interval_min", d.intervalMin),
            speak = p.getBoolean("speak", d.speak),
            animation = p.getBoolean("animation", d.animation),
        )
        lastAt = p.getString("last_at", null)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        doneFor = p.getString("done_for", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        count = p.getInt("count", 0)
    }

    fun update(settings: WasteReminderSettings) {
        this.settings = settings
        prefs()?.edit {
            putBoolean("enabled", settings.enabled)
            putString("day", settings.day.name)
            putInt("from_hour", settings.fromHour)
            putInt("until_hour", settings.untilHour)
            putInt("interval_min", settings.intervalMin)
            putBoolean("speak", settings.speak)
            putBoolean("animation", settings.animation)
        }
    }

    /** Alle Abholungen der nächsten Wochen: aus dem Müllkalender von Home Assistant und aus den Kalendern des Widgets. */
    fun pickups(today: LocalDate): List<WastePickup> {
        val fromHa = if (LiveActivities.settings.waste) LiveActivities.wastePickups else emptyList()
        return (fromHa + devicePickups(today)).distinctBy { it.date to it.title.trim().lowercase() }
    }

    private var deviceCache: List<WastePickup> = emptyList()
    private var deviceCacheDay: LocalDate? = null
    private var deviceCacheAt = 0L

    /** Abholungen aus den Kalendern des Widgets, höchstens einmal pro Minute neu gelesen (die Live-Aktivität fragt oft). */
    fun devicePickups(today: LocalDate): List<WastePickup> {
        val now = System.currentTimeMillis()
        if (deviceCacheDay != today || now - deviceCacheAt > 60_000L) {
            deviceCache = runCatching { PickupReminders.pickups(today) }.getOrDefault(emptyList())
            deviceCacheDay = today
            deviceCacheAt = now
        }
        return deviceCache
    }

    /** Erinnerung zeigen und als gezeigt merken; [due] ist, was rausmuss. */
    fun show(due: WasteDue, now: LocalDateTime) {
        showing = due
        lastAt = now
        count++
        prefs()?.edit {
            putString("last_at", now.toString())
            putInt("count", count)
        }
    }

    private var testPending = false

    /** „Jetzt ausprobieren“ in den Einstellungen: Die Erinnerung erscheint, sobald der Startbildschirm zu sehen ist. */
    fun test() {
        testPending = true
    }

    /** Holt eine offene Vorführung ab. */
    fun takeTest(): Boolean = testPending.also { testPending = false }

    /** Vorführung zeigen, ohne die Stunde oder den Zähler zu verbrauchen. */
    fun preview(due: WasteDue) {
        showing = due
    }

    /** Erinnerung schließen, ohne den Tag abzuhaken. */
    fun dismiss() {
        showing = null
    }

    /** „Erledigt“: Für diesen Abholtag kommt keine Erinnerung mehr. */
    fun done(due: WasteDue) = done(due.pickupDate)

    /**
     * „Erledigt“ für den Abholtag [pickupDate], etwa vom Schieberegler der Live-Aktivität: keine Erinnerung mehr, die
     * Live-Aktivität verschwindet für diesen Tag und ein laufendes Schlummern endet.
     */
    fun done(pickupDate: LocalDate) {
        showing = null
        doneFor = pickupDate
        LiveSnoozes.clear(WasteSchedule.Id)
        prefs()?.edit { putString("done_for", pickupDate.toString()) }
    }

    private var remindPending = false

    /** Die geschlummerte Müll-Aktivität ist wieder da: gleich mit Animation und Stimme erinnern. */
    fun remindNow() {
        remindPending = true
    }

    /** Holt eine offene Erinnerung nach dem Schlummern ab. */
    fun takeRemind(): Boolean = remindPending.also { remindPending = false }

    private fun prefs() = context?.getSharedPreferences(Prefs, Context.MODE_PRIVATE)
}
