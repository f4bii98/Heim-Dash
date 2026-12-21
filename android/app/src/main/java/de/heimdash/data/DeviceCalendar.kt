package de.heimdash.data

import androidx.annotation.StringRes
import de.heimdash.tr
import de.heimdash.R
import android.Manifest
import android.accounts.Account
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.CalendarContract
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Wie der Sprachassistent mit Terminen umgeht, bevor er sie an den KI-Anbieter schickt. */
enum class AiCalendarAccess(@StringRes val labelRes: Int, @StringRes val descriptionRes: Int) {
    Off(R.string.dca_off, R.string.dca_off_d),
    AlwaysAsk(R.string.dca_ask, R.string.dca_ask_d),
    AskOnChange(R.string.dca_change, R.string.dca_change_d),
    NeverAsk(R.string.dca_never, R.string.dca_never_d),
    ;

    val label: String get() = tr(labelRes)
    val description: String get() = tr(descriptionRes)
}

/** Ergebnis von [Calendars.aiGate]: was der Assistent vor dem Lesen tun muss. */
enum class AiCalendarGate { Denied, Ask, Allowed }

/** Ein Android-Konto, das Kalender synchronisiert, z. B. ein Google-Konto. */
data class CalendarAccount(val name: String, val type: String, val calendars: List<CalendarSource>) {
    val isGoogle get() = type == "com.google"
}

/** Ein per Link abonnierter Kalender, z. B. ein öffentlich freigegebener iCloud-Kalender; nur lesbar. */
data class CalendarSubscription(val id: String, val url: String, val name: String, val color: Int)

/**
 * Termine für Kalender-App, Kalender-Face und Termine-Widget.
 * Sie kommen aus den Kalendern, die Android synchronisiert (z. B. ein oder mehrere Google-Konten
 * aus den Android-Einstellungen – HeimDash braucht dafür keine eigene Anmeldung), und aus den
 * `calendar.*`-Entitäten von Home Assistant, dazu abonnierte Kalender-Links wie freigegebene
 * iCloud-Kalender. Jeder Kalender lässt sich einzeln ausblenden.
 * Ohne Freigabe und ohne Home Assistant bleibt es beim Demo-Kalender.
 */
object Calendars {
    private const val TAG = "Calendars"
    private var device: DeviceCalendar? = null
    private val ha = HaCalendar { version++ }
    private var ics: IcsCalendars? = null
    private lateinit var prefs: SharedPreferences

    /** Ändert sich bei jeder Kalender-Änderung, damit Anzeigen neu lesen. */
    private var version by mutableIntStateOf(0)

    /** Ob echte Termine angezeigt werden. */
    var live by mutableStateOf(false)
        private set

    /** Ob HeimDash die Kalender von Android lesen darf. */
    var granted by mutableStateOf(false)
        private set

    /** Android-Konten mit ihren Kalendern, auch ausgeblendete. */
    var accounts by mutableStateOf<List<CalendarAccount>>(emptyList())
        private set

    /** Ausgeblendete Kalender als [CalendarSource.id]; neue Kalender erscheinen so von selbst. */
    var hidden by mutableStateOf<Set<String>>(emptySet())
        private set

    var aiAccess by mutableStateOf(AiCalendarAccess.Off)
        private set

    /** Abonnierte Kalender-Links in der Reihenfolge, in der sie hinzugefügt wurden. */
    var subscriptions by mutableStateOf<List<CalendarSubscription>>(emptyList())
        private set

    fun init(context: Context) {
        if (device == null) {
            prefs = context.applicationContext.getSharedPreferences("calendars", Context.MODE_PRIVATE)
            hidden = prefs.getStringSet("hidden", null).orEmpty()
            aiAccess = runCatching { AiCalendarAccess.valueOf(prefs.getString("ai_access", null) ?: "") }.getOrDefault(AiCalendarAccess.Off)
            subscriptions = loadSubscriptions()
            ics = IcsCalendars(File(context.applicationContext.filesDir, "ics")) { version++ }
            device = DeviceCalendar(context.applicationContext) {
                accounts = device?.accounts().orEmpty()
                updateLive()
                version++
            }
        }
        refresh()
    }

    /** Nach einer neuen Freigabe oder bei Rückkehr zu HeimDash. */
    fun refresh() {
        val d = device ?: return
        d.reload()
        granted = d.granted()
        accounts = d.accounts()
        ha.clear()
        ics?.refresh(subscriptions)
        updateLive()
        version++
    }

    /** Kalender aus Home Assistant, als Quellen mit fester Farbe je Entität. */
    val haCalendars: List<CalendarSource>
        get() = HomeAssistant.calendarEntities.mapIndexed { i, (id, name) ->
            CalendarSource(name, HaPalette[i % HaPalette.size], id = "ha:$id", account = "Home Assistant")
        }

    /** Abonnierte Kalender als Quellen; ihre IDs beginnen mit „ics:“. */
    val subscribedCalendars: List<CalendarSource>
        get() = subscriptions.map { CalendarSource(it.name, Color(it.color), id = it.id, account = tr(R.string.dc_subscribed)) }

    /** Alle Kalender, auch ausgeblendete, z. B. zum Zuordnen an Personen. */
    val allCalendars: List<CalendarSource>
        get() = accounts.flatMap { it.calendars } + haCalendars + subscribedCalendars

    /**
     * Lädt den Kalender hinter [link] (auch `webcal://`) und abonniert ihn.
     * Wirft mit einer lesbaren Meldung, wenn der Link keinen Kalender liefert.
     */
    suspend fun subscribe(link: String): CalendarSubscription {
        val url = Ics.httpUrl(link)
        check(subscriptions.none { it.url == url }) { tr(R.string.dc_already) }
        val store = checkNotNull(ics)
        val (text, feed) = store.download(url)
        val subscription = CalendarSubscription(
            id = "ics:" + UUID.randomUUID().toString().take(8),
            url = url,
            name = feed.name ?: "iCloud-Kalender",
            color = feed.colorArgb ?: HaPalette[subscriptions.size % HaPalette.size].toArgb(),
        )
        store.put(subscription.id, text, feed)
        subscriptions = subscriptions + subscription
        saveSubscriptions()
        updateLive()
        version++
        return subscription
    }

    fun unsubscribe(subscription: CalendarSubscription) {
        subscriptions = subscriptions - subscription
        saveSubscriptions()
        ics?.remove(subscription.id)
        hidden = hidden - subscription.id
        prefs.edit().putStringSet("hidden", hidden).apply()
        updateLive()
        version++
    }

    private fun loadSubscriptions(): List<CalendarSubscription> = runCatching {
        val array = JSONArray(prefs.getString("subscriptions", null) ?: return emptyList())
        (0 until array.length()).map { i ->
            array.getJSONObject(i).run { CalendarSubscription(getString("id"), getString("url"), getString("name"), getInt("color")) }
        }
    }.getOrDefault(emptyList())

    private fun saveSubscriptions() {
        val array = JSONArray(subscriptions.map { JSONObject().put("id", it.id).put("url", it.url).put("name", it.name).put("color", it.color) })
        prefs.edit().putString("subscriptions", array.toString()).apply()
    }

    /** Von Home Assistant aufgerufen, wenn sich Kalender-Entitäten oder ihr Zustand ändern. */
    internal fun onHomeAssistantChanged() {
        ha.clear()
        updateLive()
        version++
    }

    fun isShown(source: CalendarSource) = source.id !in hidden

    // Persönliche Kalender: Kalender-ID → Profil. Sie erscheinen nur, solange ihre Person angemeldet ist.
    private var owners: Map<String, String> = emptyMap()
    private var viewer: String? = null

    /** Von [ProfileStore] nach jeder Änderung an Personen oder angemeldetem Profil. */
    fun setPersonal(owners: Map<String, String>, viewer: String) {
        if (owners == this.owners && viewer == this.viewer) return
        val relevant = owners.isNotEmpty() || this.owners.isNotEmpty()
        this.owners = owners
        this.viewer = viewer
        if (relevant) {
            ha.clear()
            version++
        }
    }

    /** Eingeschaltet und nicht der persönliche Kalender einer anderen Person. */
    private fun isVisible(source: CalendarSource) = isShown(source) && owners[source.id].let { it == null || it == viewer }

    fun setShown(source: CalendarSource, shown: Boolean) {
        hidden = if (shown) hidden - source.id else hidden + source.id
        prefs.edit().putStringSet("hidden", hidden).apply()
        ha.clear()
        version++
    }

    fun selectAiAccess(access: AiCalendarAccess) {
        aiAccess = access
        prefs.edit().putString("ai_access", access.name).apply()
    }

    /** Stößt bei allen Android-Konten eine Synchronisation der Kalender an. */
    fun syncNow() {
        val extras = Bundle().apply {
            putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
            putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
        }
        accounts.forEach { runCatching { ContentResolver.requestSync(Account(it.name, it.type), CalendarContract.AUTHORITY, extras) } }
    }

    private fun updateLive() {
        live = accounts.isNotEmpty() || HomeAssistant.calendarEntities.isNotEmpty() || subscriptions.isNotEmpty()
    }

    val sources: List<CalendarSource>
        get() {
            version
            if (!live) return DemoCalendar.sources
            return allCalendars.filter(::isVisible)
        }

    fun eventsOn(date: LocalDate): List<CalEvent> {
        version
        if (!live) return DemoCalendar.eventsOn(date)
        val shownHa = haCalendars.filter(::isVisible)
        val events = device!!.eventsOn(date).filter { isVisible(it.calendar) } + ha.eventsOn(date, shownHa) +
            ics?.eventsOn(date, subscribedCalendars.filter(::isVisible)).orEmpty()
        return events.sortedWith(compareBy({ !it.allDay }, { it.start }))
    }

    /** Kalender, aus denen das Widget „Abholung“ wählen kann: auch ausgeblendete, aber keine persönlichen anderer Personen. */
    val pickupCandidates: List<CalendarSource>
        get() {
            version
            if (!live) return DemoCalendar.sources
            return allCalendars.filter { owners[it.id].let { o -> o == null || o == viewer } }
        }

    /** Termine genau dieser Kalender ([CalendarSource.id]) an [date], unabhängig davon, ob sie ausgeblendet sind. */
    fun eventsIn(ids: Set<String>, date: LocalDate): List<CalEvent> {
        version
        if (ids.isEmpty()) return emptyList()
        if (!live) return DemoCalendar.eventsOn(date).filter { it.calendar.id in ids }
        return device?.eventsOn(date).orEmpty().filter { it.calendar.id in ids } +
            ha.eventsOn(date, haCalendars.filter { it.id in ids }) +
            ics?.eventsOn(date, subscribedCalendars.filter { it.id in ids }).orEmpty()
    }

    /** Für die KI zählen erkannte Identität und Freigaben, niemals nur das zuletzt angezeigte Profil. */
    fun assistantSources(profileId: String?): List<CalendarSource> {
        if (!live) return emptyList()
        return ((if (device?.granted() == true) accounts.flatMap { it.calendars } else emptyList()) + haCalendars + subscribedCalendars).filter { source ->
            isShown(source) && owners[source.id].let { owner -> owner == null || profileId != null && owner == profileId }
        }
    }

    /** Wartet auf Home Assistant; ein noch ladender Monatscache darf nicht „keine Termine“ ergeben. */
    suspend fun assistantEvents(from: LocalDate, to: LocalDate, profileId: String?): List<CalEvent> {
        val sources = assistantSources(profileId)
        val allowed = sources.map { it.id }.toSet()
        val events = mutableListOf<CalEvent>()
        val subscribed = sources.filter { it.id.startsWith("ics:") }
        if (subscribed.isNotEmpty()) checkNotNull(ics).ensureLoaded(subscriptions.filter { it.id in allowed })
        var day = from
        while (day <= to) {
            events += device?.eventsOn(day).orEmpty().filter { it.calendar.id in allowed }
            events += ics?.eventsOn(day, subscribed).orEmpty()
            day = day.plusDays(1)
        }
        val remote = sources.filter { it.id.startsWith("ha:") }
        if (remote.isNotEmpty()) {
            val zone = ZoneId.systemDefault()
            val result = HomeAssistant.calendarEvents(remote.map { it.id.removePrefix("ha:") }, from.atStartOfDay(zone).toOffsetDateTime(), to.plusDays(1).atStartOfDay(zone).toOffsetDateTime())
            for (source in remote) {
                val rows = result[source.id.removePrefix("ha:")] ?: error(tr(R.string.dc_not_loaded))
                for (i in 0 until rows.length()) {
                    val row = rows.getJSONObject(i)
                    val startText = row.getString("start")
                    val endText = row.getString("end")
                    val allDay = startText.length == 10
                    fun parse(t: String) = if (t.length == 10) LocalDate.parse(t).atStartOfDay() else
                        runCatching { OffsetDateTime.parse(t).atZoneSameInstant(zone).toLocalDateTime() }.getOrElse { LocalDateTime.parse(t) }
                    val begin = parse(startText)
                    val end = parse(endText)
                    val byDay = HashMap<LocalDate, MutableList<CalEvent>>()
                    var month = YearMonth.from(from)
                    while (month <= YearMonth.from(to)) {
                        addSpanning(byDay, month, row.optString("summary", tr(R.string.dc_untitled)), source, begin, end, allDay)
                        month = month.plusMonths(1)
                    }
                    events += byDay.filterKeys { it >= from && it <= to }.values.flatten()
                }
            }
        }
        return events.sortedWith(compareBy({ it.date }, { it.start }))
    }

    suspend fun assistantCreate(context: Context, source: CalendarSource, title: String, start: LocalDateTime, end: LocalDateTime) {
        if (source.id.startsWith("ics:")) {
            error(tr(R.string.dc_readonly))
        } else if (source.id.startsWith("ha:")) {
            HomeAssistant.createCalendarEvent(source.id.removePrefix("ha:"), title, start, end)
        } else {
            check(ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED)
            val values = android.content.ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, source.id.removePrefix("android:").toLong())
                put(CalendarContract.Events.TITLE, title)
                put(CalendarContract.Events.DTSTART, start.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
                put(CalendarContract.Events.DTEND, end.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
                put(CalendarContract.Events.EVENT_TIMEZONE, ZoneId.systemDefault().id)
            }
            checkNotNull(context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values))
        }
        refresh()
    }

    /** Die nächsten Termine ab jetzt, höchstens [count], gesucht über die nächsten zwei Wochen. */
    fun upcoming(now: LocalDateTime, count: Int): List<CalEvent> {
        if (!live) {
            version
            return DemoCalendar.upcoming(now, count)
        }
        return (0L until 14L).asSequence()
            .map { now.toLocalDate().plusDays(it) }
            .flatMap { eventsOn(it).asSequence() }
            .filter { e -> e.date != now.toLocalDate() || e.allDay || (e.end ?: e.start!!) > now.toLocalTime() }
            .take(count)
            .toList()
    }

    /**
     * Ob der Sprachassistent [events] an den KI-Anbieter geben darf. Bei [AiCalendarGate.Ask] zeigt er
     * die Rückfrage und meldet eine Zustimmung mit [aiApproved]; bei „Bei Änderungen“ zählt dann jeder
     * dieser Termine als bekannt, bis er sich ändert.
     */
    fun aiGate(events: List<CalEvent>): AiCalendarGate = when (aiAccess) {
        AiCalendarAccess.Off -> AiCalendarGate.Denied
        AiCalendarAccess.AlwaysAsk -> AiCalendarGate.Ask
        AiCalendarAccess.NeverAsk -> AiCalendarGate.Allowed
        AiCalendarAccess.AskOnChange -> {
            val seen = prefs.getStringSet("ai_seen", null).orEmpty()
            if (events.all { aiKey(it) in seen }) AiCalendarGate.Allowed else AiCalendarGate.Ask
        }
    }

    fun aiApproved(events: List<CalEvent>) {
        // Schlüssel beginnen mit dem Datum; Vergangenes fällt nach einer Woche heraus.
        val cutoff = LocalDate.now().minusDays(7).toString()
        val seen = prefs.getStringSet("ai_seen", null).orEmpty().filter { it.substringBefore('|') >= cutoff }.toSet()
        prefs.edit().putStringSet("ai_seen", seen + events.map(::aiKey)).apply()
    }

    /** Vergisst alle bestätigten Termine, damit „Bei Änderungen“ wieder fragt. */
    fun resetAiApprovals() {
        prefs.edit().remove("ai_seen").apply()
    }

    private fun aiKey(e: CalEvent) = "${e.date}|" + "${e.calendar.id}|${e.start}|${e.end}|${e.title}".hashCode().toUInt().toString(36)

    private val HaPalette = listOf(
        Color(0xFF34C759), Color(0xFF0A84FF), Color(0xFFFF9F0A), Color(0xFFBF5AF2),
        Color(0xFF5AC8C8), Color(0xFFFF375F), Color(0xFFFFCC00), Color(0xFF8E8E93),
    )

    /**
     * Abonnierte Kalender-Links. Die zuletzt geladene Fassung liegt als Datei bereit, damit Termine
     * auch ohne Netz sofort erscheinen; beim Zurückkehren zu HeimDash wird nach 15 Minuten neu geladen.
     */
    private class IcsCalendars(private val dir: File, private val notifyChange: () -> Unit) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        private val client = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build()
        private val feeds = HashMap<String, IcsFeed>()
        private val fetchedAt = HashMap<String, Long>()
        private val loading = HashSet<String>()
        private val months = HashMap<Pair<String, YearMonth>, Map<LocalDate, List<CalEvent>>>()

        suspend fun download(url: String): Pair<String, IcsFeed> = withContext(Dispatchers.IO) {
            val request = Request.Builder().url(url).header("Accept", "text/calendar, */*").build()
            val text = runCatching {
                client.newCall(request).execute().use { response ->
                    check(response.isSuccessful) { tr(R.string.dc_link_error, response.code) }
                    response.body.string()
                }
            }.getOrElse { throw IllegalStateException(it.message?.takeIf { m -> m.startsWith(tr(R.string.dc_link_prefix)) } ?: tr(R.string.dc_unreachable), it) }
            val feed = runCatching { Ics.parse(text) }.getOrElse { throw IllegalStateException(tr(R.string.dc_no_calendar), it) }
            text to feed
        }

        fun put(id: String, text: String, feed: IcsFeed) {
            feeds[id] = feed
            fetchedAt[id] = SystemClock.elapsedRealtime()
            months.keys.removeAll { it.first == id }
            scope.launch(Dispatchers.IO) { runCatching { dir.mkdirs(); File(dir, "$id.ics").writeText(text) } }
        }

        fun remove(id: String) {
            feeds.remove(id)
            fetchedAt.remove(id)
            months.keys.removeAll { it.first == id }
            File(dir, "$id.ics").delete()
        }

        /** Liest gespeicherte Fassungen und lädt veraltete Abos im Hintergrund neu. */
        fun refresh(subscriptions: List<CalendarSubscription>) {
            for (sub in subscriptions) {
                val age = fetchedAt[sub.id]?.let { SystemClock.elapsedRealtime() - it }
                if (age != null && age < 15 * 60_000L || !loading.add(sub.id)) continue
                scope.launch {
                    if (sub.id !in feeds) {
                        withContext(Dispatchers.IO) { runCatching { Ics.parse(File(dir, "${sub.id}.ics").readText()) }.getOrNull() }
                            ?.let { feeds[sub.id] = it; months.keys.removeAll { k -> k.first == sub.id }; notifyChange() }
                    }
                    runCatching { download(sub.url) }
                        .onSuccess { (text, feed) -> put(sub.id, text, feed); notifyChange() }
                        .onFailure { Log.w(TAG, "Abo ${sub.name} nicht geladen", it) }
                    loading.remove(sub.id)
                }
            }
        }

        /** Für den Assistenten: fehlende Abos jetzt laden, statt „keine Termine“ zu melden. */
        suspend fun ensureLoaded(subscriptions: List<CalendarSubscription>) {
            for (sub in subscriptions) {
                if (sub.id in feeds) continue
                val (text, feed) = runCatching { download(sub.url) }.getOrElse { error(tr(R.string.dc_not_loaded)) }
                withContext(Dispatchers.Main) { put(sub.id, text, feed) }
            }
        }

        fun eventsOn(date: LocalDate, sources: List<CalendarSource>): List<CalEvent> {
            val month = YearMonth.from(date)
            return sources.flatMap { source ->
                val feed = feeds[source.id] ?: return@flatMap emptyList()
                val byDay = months.getOrPut(source.id to month) {
                    val days = HashMap<LocalDate, MutableList<CalEvent>>()
                    feed.occurrences(month.atDay(1), month.atEndOfMonth(), ZoneId.systemDefault()).forEach {
                        addSpanning(days, month, it.title, source, it.begin, it.end, it.allDay)
                    }
                    days
                }
                byDay[date].orEmpty()
            }
        }
    }

    /** Termine aus Home Assistant über `calendar.get_events`, monatsweise im Hintergrund geladen. */
    private class HaCalendar(private val notifyChange: () -> Unit) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        // Je Monat und Kalenderauswahl: Kalender-App und Widget „Abholung“ lesen verschiedene Kalender.
        private val months = HashMap<Pair<YearMonth, Set<String>>, Map<LocalDate, List<CalEvent>>>()
        private val loading = HashSet<Pair<YearMonth, Set<String>>>()
        private var generation = 0

        fun clear() {
            months.clear()
            loading.clear()
            generation++
        }

        fun eventsOn(date: LocalDate, sources: List<CalendarSource>): List<CalEvent> {
            if (sources.isEmpty() || HomeAssistant.status != HaStatus.Connected) return emptyList()
            val month = YearMonth.from(date)
            val key = month to sources.mapTo(HashSet()) { it.id }
            months[key]?.let { return it[date].orEmpty() }
            if (loading.add(key)) load(month, key, sources)
            return emptyList()
        }

        private fun load(month: YearMonth, key: Pair<YearMonth, Set<String>>, sources: List<CalendarSource>) {
            val started = generation
            scope.launch {
                val zone = ZoneId.systemDefault()
                val from = month.atDay(1).atStartOfDay(zone).toOffsetDateTime()
                val to = month.atEndOfMonth().plusDays(1).atStartOfDay(zone).toOffsetDateTime()
                val byId = sources.associateBy { it.id.removePrefix("ha:") }
                val result = runCatching { HomeAssistant.calendarEvents(byId.keys.toList(), from, to) }
                    .onFailure { Log.w(TAG, "Termine aus Home Assistant nicht geladen", it) }
                    .getOrNull()
                if (started != generation) return@launch
                if (result == null) {
                    // Später erneut versuchen, statt den Monat leer zu merken.
                    loading.remove(key)
                    delay(30_000)
                    if (started == generation) notifyChange()
                    return@launch
                }
                val byDay = HashMap<LocalDate, MutableList<CalEvent>>()
                result.forEach { (id, events) ->
                    val source = byId[id] ?: return@forEach
                    for (i in 0 until events.length()) {
                        val e = events.optJSONObject(i) ?: continue
                        val begin = parseHaTime(e.optString("start"), zone) ?: continue
                        val end = parseHaTime(e.optString("end"), zone) ?: begin
                        val allDay = e.optString("start").length == 10
                        val title = e.optString("summary").takeIf { it.isNotBlank() } ?: tr(R.string.dc_untitled)
                        addSpanning(byDay, month, title, source, begin, end, allDay)
                    }
                }
                months[key] = byDay
                notifyChange()
            }
        }

        /** HA liefert ganztägige Termine als Datum („2026-10-25“), sonst als Zeitpunkt mit Zone. */
        private fun parseHaTime(text: String, zone: ZoneId): LocalDateTime? = runCatching {
            when {
                text.length == 10 -> LocalDate.parse(text).atStartOfDay()
                else -> runCatching { OffsetDateTime.parse(text).atZoneSameInstant(zone).toLocalDateTime() }
                    .getOrElse { LocalDateTime.parse(text) }
            }
        }.getOrNull()
    }
}

/**
 * Trägt einen Termin an jedem Tag von [month] ein, den er berührt; ein Ende um Mitternacht zählt zum Vortag.
 * Zwischentage mehrtägiger Termine erscheinen ganztägig.
 */
private fun addSpanning(
    byDay: HashMap<LocalDate, MutableList<CalEvent>>, month: YearMonth,
    title: String, source: CalendarSource, begin: LocalDateTime, end: LocalDateTime, allDay: Boolean,
) {
    val firstDay = begin.toLocalDate()
    val endsAtMidnight = end.toLocalTime() == LocalTime.MIDNIGHT && end.isAfter(begin)
    val lastDay = maxOf(firstDay, if (endsAtMidnight) end.toLocalDate().minusDays(1) else end.toLocalDate())
    var day = firstDay
    while (!day.isAfter(lastDay)) {
        if (YearMonth.from(day) == month) {
            byDay.getOrPut(day) { mutableListOf() } += when {
                allDay || (day != firstDay && day != lastDay) -> CalEvent(title, day, source)
                else -> CalEvent(
                    title, day, source,
                    start = if (day == firstDay) begin.toLocalTime() else LocalTime.MIDNIGHT,
                    end = if (day == lastDay && !endsAtMidnight) end.toLocalTime() else LocalTime.of(23, 59),
                )
            }
        }
        day = day.plusDays(1)
    }
}

/** Liest Termine monatsweise über CalendarContract und hält sie, bis sich ein Kalender ändert. */
private class DeviceCalendar(private val context: Context, private val notifyChange: () -> Unit) {
    private val months = HashMap<YearMonth, Map<LocalDate, List<CalEvent>>>()
    private var accounts: List<CalendarAccount> = emptyList()
    private var byId: Map<Long, CalendarSource> = emptyMap()

    // Synchronisiert Android neue Termine, wird der Zwischenspeicher verworfen.
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            reload()
            notifyChange()
        }
    }
    private var observing = false

    fun granted() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun reload() {
        months.clear()
        val granted = granted()
        // Beobachten geht erst mit Freigabe, sonst verweigert Android schon die Anmeldung.
        if (granted && !observing) {
            context.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer)
            observing = true
        }
        accounts = if (granted) loadAccounts() else emptyList()
        byId = accounts.flatMap { it.calendars }.associateBy { it.id.removePrefix("android:").toLong() }
    }

    fun accounts() = accounts

    fun eventsOn(date: LocalDate): List<CalEvent> =
        months.getOrPut(YearMonth.from(date)) { loadMonth(YearMonth.from(date)) }[date].orEmpty()

    private fun loadAccounts(): List<CalendarAccount> {
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
        )
        val rows = context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI, projection,
            "${CalendarContract.Calendars.SYNC_EVENTS} = 1", null,
            "${CalendarContract.Calendars.ACCOUNT_NAME} ASC, ${CalendarContract.Calendars.CALENDAR_DISPLAY_NAME} ASC",
        )?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val account = c.getString(3).orEmpty()
                    add(c.getString(4).orEmpty() to CalendarSource(
                        c.getString(1).orEmpty(), Color(c.getInt(2) or 0xFF000000.toInt()),
                        id = "android:${c.getLong(0)}", account = account,
                    ))
                }
            }
        }.orEmpty()
        return rows.groupBy({ it.second.account to it.first }, { it.second })
            .map { (key, calendars) -> CalendarAccount(key.first, key.second, calendars) }
    }

    private fun loadMonth(month: YearMonth): Map<LocalDate, List<CalEvent>> {
        if (!granted() || byId.isEmpty()) return emptyMap()
        val zone = ZoneId.systemDefault()
        // Einen Tag Rand, damit ganztägige Termine (in UTC gespeichert) an den Monatsgrenzen nicht fehlen.
        val from = month.atDay(1).minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = month.atEndOfMonth().plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .also {
                ContentUris.appendId(it, from)
                ContentUris.appendId(it, to)
            }
            .build()
        val projection = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.DISPLAY_COLOR,
            CalendarContract.Instances.CALENDAR_ID,
        )
        val byDay = HashMap<LocalDate, MutableList<CalEvent>>()
        context.contentResolver.query(uri, projection, null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
            while (c.moveToNext()) {
                val calendar = byId[c.getLong(5)] ?: continue
                val title = c.getString(0)?.takeIf { it.isNotBlank() } ?: tr(R.string.dc_untitled)
                val allDay = c.getInt(3) == 1
                // Termine können eine eigene Farbe haben; die Quelle bleibt für das Ausblenden dieselbe.
                val source = calendar.copy(color = Color(c.getInt(4) or 0xFF000000.toInt()))
                // Ganztägige Termine liegen in UTC, zeitgebundene in der lokalen Zone.
                val eventZone = if (allDay) ZoneOffset.UTC else zone
                val begin = Instant.ofEpochMilli(c.getLong(1)).atZone(eventZone).toLocalDateTime()
                val end = Instant.ofEpochMilli(c.getLong(2)).atZone(eventZone).toLocalDateTime()
                addSpanning(byDay, month, title, source, begin, end, allDay)
            }
        }
        return byDay
    }
}
