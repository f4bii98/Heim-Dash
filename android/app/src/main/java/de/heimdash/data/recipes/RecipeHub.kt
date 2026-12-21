package de.heimdash.data.recipes

import de.heimdash.ui.AppText
import de.heimdash.R
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.heimdash.data.TimerPhase
import de.heimdash.data.Timers
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.Executors

/** Seiten der Rezepte-App. */
enum class RecipeScreen { Library, Detail, Cooking, Finish, Shopping, Browser }

/** Für heute vorgemerktes Rezept („Heute: Ofen-Lachs“), bis es gekocht oder verworfen ist; gilt nur an [date]. */
data class TodayPlan(val recipe: Recipe, val servings: Int, val date: LocalDate)

data class RecipePrefs(
    val servings: Int = 2,
    /** Freitext für die KI: „keine Pilze, unter der Woche vegetarisch“. */
    val likes: String = "",
)

/**
 * Gemeinsamer Stand der Rezepte-App für Oberfläche, lokale Sprachbefehle und KI-Werkzeuge. Alles auf dem
 * Hauptthread aufrufen; gespeichert wird im Hintergrund als eine JSON-Datei.
 */
object RecipeHub {
    val saved = mutableStateListOf<Recipe>()
    /** Was wann gekocht wurde, neueste zuerst. */
    val history = mutableStateListOf<CookLog>()
    /** Zwischenfragen zum offenen bzw. laufenden Rezept; beginnt mit jedem Rezept neu. */
    val qa = mutableStateListOf<RecipeQa>()
    private var qaFor: String? = null
    /** Die Rezepte-App ist gerade zu sehen; nur dann landen Antworten der KI in [qa]. */
    var visible by mutableStateOf(false)
    val ideas = mutableStateListOf<IdeaCard>()
    /** Rückfrage der KI über den Ideen. */
    var ideaQuestion by mutableStateOf<String?>(null)
    /** „Heute nicht“ weggewischte Ideen (Titel), gelten bis Mitternacht. */
    val dismissed = mutableStateListOf<String>()
    private var dismissedOn: LocalDate = LocalDate.now()
    /** Rezept auf der Detailseite; kann von der KI stammen und noch nicht gespeichert sein. */
    var shown by mutableStateOf<Recipe?>(null)
        private set
    var shownServings by mutableStateOf(2)
    var session by mutableStateOf<CookingSession?>(null)
        private set
    /** Gerade fertig gekocht; die Abschlussseite fragt nach Bewertung und Foto. */
    var finished by mutableStateOf<CookingSession?>(null)
        private set
    var screen by mutableStateOf(RecipeScreen.Library)
    var prefs by mutableStateOf(RecipePrefs())
        private set
    /** Idee, deren vollständiges Rezept die KI gerade schreibt. */
    var loadingIdea by mutableStateOf<String?>(null)
    /** Kurzer Hinweis unten in der App („Auf die Einkaufsliste gesetzt“). */
    var notice by mutableStateOf<String?>(null)

    /** Fragt die KI wie per Sprache, mit Sprachblase; gesetzt von der Oberfläche. */
    var ask: (String) -> Unit = {}
    /** Fragt die KI ohne Sprachblase; die Antwort steht dann im Rezept (siehe [askAbout]). */
    var askQuiet: (String) -> Unit = {}
    /** Öffnet die Spracheingabe, wie das Herunterziehen der Sprachblase. */
    var listen: () -> Unit = {}
    /** Nach „Frage stellen“: Die nächste Antwort gehört ins Rezept, auch wenn sie lokal kam („Wie viel Mehl?“). */
    private var voiceQuestion = false
    /** Öffnet die Rezepte-App vorn, etwa für Ideen oder den Kochmodus. */
    var open: () -> Unit = {}
    /**
     * Zeigt die Rezepte-App hinter der Antwort des Assistenten, wenn er ein Rezept geöffnet hat. Antippt man die
     * Rezept-Karte in der Blase, holt [reveal] es nach vorn; sonst bleibt es auf der Detailseite liegen.
     */
    var peek: () -> Unit = {}
    var vision: VisionReader? = null
        private set

    private var timers: Timers? = null

    /** Prüfliste: Zutaten je Rezept, die da sind („hab ich“), nur bis die App neu startet. */
    private val checked = androidx.compose.runtime.mutableStateMapOf<String, Set<String>>()

    /**
     * Im Gespräch genannte Zutaten („Ich hab noch Zucchini und Feta“); gelten in der Prüfliste anfangs als da und
     * steuern, was den Vorschlägen fehlt. Nicht gespeichert, verfällt nach [HaveLifetime].
     */
    var have by mutableStateOf<List<String>>(emptyList())
        private set
    private var haveSince: Instant = Instant.EPOCH

    /** Genannte Zutaten setzen (leer: vergessen). */
    fun setHave(items: List<String>, now: Instant = Instant.now()) {
        have = items.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(20)
        haveSince = now
    }

    /** [have], solange es nicht älter als [HaveLifetime] ist. */
    fun activeHave(now: Instant = Instant.now()): List<String> =
        if (have.isNotEmpty() && Duration.between(haveSince, now) > HaveLifetime) emptyList() else have

    /** Was in der Prüfliste als da gilt; ohne eigene Auswahl Grundzutaten und [have] (siehe [Checklist.defaults]). */
    fun checkedIngredients(recipe: Recipe): Set<String> = checked[recipe.id] ?: Checklist.defaults(recipe, activeHave())

    /** Was einer Vorschlagskarte fehlt, gemessen an [have]; `null`, solange nichts genannt ist. */
    fun missingFor(card: IdeaCard): List<String>? {
        val present = activeHave().takeIf { it.isNotEmpty() } ?: return null
        val names = card.savedId?.let(::recipe)?.ingredients?.map { it.name } ?: card.mainIngredients
        if (names.isEmpty()) return null
        return names.filter { n -> !Checklist.isStaple(n) && present.none { FoodNames.matches(it, n) } }
    }

    // region Webseiten

    /** Adresse, die der Rezept-Browser öffnen soll; der Browser meldet die tatsächlich geladene in [pageUrl]. */
    var page by mutableStateOf<String?>(null)
    /** Gerade im Rezept-Browser geladene Adresse und Titel. */
    var pageUrl by mutableStateOf<String?>(null)
    var pageTitle by mutableStateOf<String?>(null)
    /** Die Seite trägt ein schema.org-Rezept; dann klappt „Als Rezept“ ohne KI. */
    var pageHasRecipe by mutableStateOf(false)
    /** „Als Rezept“ läuft gerade. */
    var importing by mutableStateOf(false)
    /** Vom Browser gesetzt: wandelt die offene Seite um (auch per Sprache und KI). */
    var convertPage: (() -> Unit)? = null
    private var pageReturn = RecipeScreen.Library

    /** Öffnet [url] im Rezept-Browser; nur http(s). */
    fun openPage(url: String): Boolean {
        val clean = url.trim().takeIf { it.startsWith("https://") || it.startsWith("http://") } ?: return false
        if (screen != RecipeScreen.Browser) pageReturn = if (screen == RecipeScreen.Detail || screen == RecipeScreen.Shopping) screen else RecipeScreen.Library
        page = clean
        pageHasRecipe = false
        loadingIdea = null
        screen = RecipeScreen.Browser
        return true
    }

    /** Sucht Rezepte im Netz und zeigt die Treffer im Rezept-Browser. */
    fun searchRecipes(query: String) {
        val q = query.trim().takeIf { it.isNotEmpty() } ?: return
        openPage("https://duckduckgo.com/?kl=" + AppText.get(R.string.rec_search_region) + "&q=" + java.net.URLEncoder.encode(AppText.get(R.string.rec_search_query, q), "UTF-8"))
    }

    fun closePage() {
        screen = pageReturn
    }

    /**
     * Macht aus der offenen Seite ein Rezept: erst aus den schema.org-Daten ([blocks]), sonst liest die KI den
     * Seitentext. Liefert das Rezept oder wirft mit einem fertigen Satz.
     */
    suspend fun importPage(blocks: List<String>, url: String, text: String): Recipe {
        WebRecipe.read(blocks, url, newId())?.let { return it }
        val reader = vision ?: throw VisionReader.Unavailable(AppText.get(R.string.rec_page_no_recipe))
        if (!reader.available) throw VisionReader.Unavailable(AppText.get(R.string.rec_page_no_recipe_key))
        return when (val parsed = AiRecipeReader.read(reader.readText(text, VisionReader.PagePrompt), newId())) {
            is RecipeParse.Ok -> parsed.recipe.copy(source = RecipeSource(SourceKind.Web, url, hostOf(url)))
            is RecipeParse.Bad -> throw VisionReader.Unavailable(AppText.get(R.string.rec_page_none_found))
        }
    }

    // endregion

    /** Für heute vorgemerkt; `null`, wenn nichts oder nur von einem früheren Tag. */
    var today by mutableStateOf<TodayPlan?>(null)
        private set

    fun todayPlan(day: LocalDate = LocalDate.now()): TodayPlan? = today?.takeIf { it.date == day }

    fun planToday(recipe: Recipe, servings: Int, day: LocalDate = LocalDate.now()) {
        today = TodayPlan(recipe(recipe.id) ?: recipe, servings, day)
        persist()
    }

    fun clearToday() {
        today = null
        persist()
    }

    fun toggleIngredient(recipe: Recipe, id: String) {
        val now = checkedIngredients(recipe)
        checked[recipe.id] = if (id in now) now - id else now + id
    }

    /** „Hab ich alles“: jede Zutat gilt als da. */
    fun haveAll(recipe: Recipe) {
        checked[recipe.id] = recipe.ingredients.map { it.id }.toSet()
    }

    /** „Sahne fehlt“ ([present] = false) bzw. „Sahne hab ich“; liefert die getroffenen Zutaten. */
    fun mark(recipe: Recipe, names: List<String>, present: Boolean): List<Ingredient> {
        val hit = Checklist.find(recipe, names)
        if (hit.isNotEmpty()) {
            val ids = hit.map { it.id }.toSet()
            val now = checkedIngredients(recipe)
            checked[recipe.id] = if (present) now + ids else now - ids
        }
        return hit
    }

    /** Laufende und klingelnde Küchen-Timer, für die Pillen im Kochmodus. */
    fun kitchenTimers(): List<de.heimdash.data.TimerEntry> =
        timers?.entries?.filter { it.kind == de.heimdash.data.TimerKind.Timer }.orEmpty()

    fun cancelTimer(id: Long) {
        timers?.cancel(id)
    }
    private var file: File? = null
    private val writer = Executors.newSingleThreadExecutor()
    private var loaded = false

    fun init(context: Context, timers: Timers, vision: VisionReader) {
        this.timers = timers
        this.vision = vision
        if (loaded) return
        loaded = true
        file = File(context.filesDir, "recipes.json")
        // Synchron wie bisher (Aufrufer erwartet die Sammlung sofort); die Datei ist klein.
        val existing = file?.takeIf { it.exists() }
        val data = existing?.let { f -> runCatching { JSONObject(f.readText()) }.getOrNull() }
        if (data == null) {
            saved.addAll(SampleRecipes.all)
            if (existing == null) {
                persist()
            } else {
                // Kaputt oder unlesbar: nicht mit den Beispielen überschreiben, sondern beiseitelegen, damit sich die
                // eigenen Rezepte noch retten lassen. Gelingt das nicht, bleibt die Datei unangetastet.
                val backup = File(existing.parentFile, "recipes.json.corrupt-${System.currentTimeMillis()}")
                if (existing.renameTo(backup)) {
                    android.util.Log.w("RecipeHub", "recipes.json unlesbar, gesichert als ${backup.name}")
                    persist()
                } else {
                    android.util.Log.w("RecipeHub", "recipes.json unlesbar und nicht zu sichern; bleibt unverändert")
                }
            }
        } else {
            saved.addAll(data.optJSONArray("saved").objects().mapNotNull { runCatching { RecipeCodec.decode(it) }.getOrNull() })
            history.addAll(CookLogCodec.decode(data.optJSONArray("history")))
            session = data.optJSONObject("session")?.let(CookingSessionCodec::decode)
            today = data.optJSONObject("today")?.let { t ->
                runCatching { TodayPlan(RecipeCodec.decode(t.getJSONObject("recipe")), t.optInt("servings", 2), LocalDate.parse(t.getString("date"))) }.getOrNull()
            }?.takeIf { it.date == LocalDate.now() }
            data.optJSONObject("prefs")?.let { p ->
                prefs = RecipePrefs(p.optInt("servings", 2).coerceIn(1, 12), p.optString("likes"))
            }
            shownServings = prefs.servings
            if (session != null) screen = RecipeScreen.Cooking
        }
    }

    // region Sammlung

    fun recipe(id: String) = saved.firstOrNull { it.id == id }

    fun newId(prefix: String = "r") = "${prefix}_" + UUID.randomUUID().toString().take(8)

    fun save(recipe: Recipe): Recipe {
        val stored = recipe.copy(saved = true)
        val i = saved.indexOfFirst { it.id == recipe.id }
        if (i >= 0) saved[i] = stored else saved.add(0, stored)
        if (shown?.id == recipe.id) shown = stored
        persist()
        return stored
    }

    fun delete(id: String) {
        saved.removeAll { it.id == id }
        if (shown?.id == id) shown = shown?.copy(saved = false)
        persist()
    }

    fun toggleFavorite(recipe: Recipe) {
        val next = (recipe(recipe.id) ?: recipe).copy(favorite = !recipe.favorite)
        save(next)
        notice = if (next.favorite) AppText.get(R.string.rec_favorite) else AppText.get(R.string.rec_unfavorited)
    }

    /**
     * Rezept geändert (von Hand oder per KI). Läuft es gerade, übernimmt der Kochmodus die Änderung; gespeicherte
     * Rezepte werden mitgespeichert, wenn [keep] gilt.
     */
    fun edit(next: Recipe, keep: Boolean = next.saved) {
        val stored = if (keep) save(next) else next
        if (shown?.id == next.id) shown = stored
        session?.takeIf { it.recipe.id == next.id }?.let { update(it.withRecipe(stored)) }
    }

    /** Alle Kochtage eines Rezepts, neueste zuerst. */
    fun cooked(recipeId: String): List<CookLog> = history.filter { it.recipeId == recipeId }.sortedByDescending { it.date }

    /** Rezept aus dem Verlauf öffnen: gespeichert, sonst die Kopie von damals. */
    fun openLog(log: CookLog) {
        val r = recipe(log.recipeId) ?: log.recipe ?: return run { notice = AppText.get(R.string.rec_gone) }
        showRecipe(r, log.servings)
    }

    fun updatePrefs(next: RecipePrefs) {
        prefs = next
        persist()
    }

    // endregion

    // region Ideen und Auswahl

    fun showIdeas(cards: List<IdeaCard>, question: String?) {
        resetDismissedIfNewDay()
        ideas.clear()
        ideas.addAll(cards.filter { c -> dismissed.none { it.equals(c.title, ignoreCase = true) } })
        ideaQuestion = question?.trim()?.takeIf { it.isNotEmpty() }
        loadingIdea = null
        screen = RecipeScreen.Library
    }

    fun dismiss(card: IdeaCard) {
        resetDismissedIfNewDay()
        dismissed += card.title
        ideas.removeAll { it.id == card.id }
    }

    /**
     * Tippt man eine Idee an: gespeicherte sofort zeigen, Ideen aus dem Netz als Webseite öffnen (umwandeln per
     * Knopf), nur erfundene Ideen schreibt die KI als ganzes Rezept.
     */
    fun choose(card: IdeaCard) {
        val savedRecipe = card.savedId?.let(::recipe)
        if (savedRecipe != null) return showRecipe(savedRecipe)
        card.sourceUrl?.let { if (openPage(it)) return }
        loadingIdea = card.id
        ask(
            "Ich nehme die Idee „${card.title}“" + (card.sourceUrl?.let { " (Quelle: $it)" } ?: "") +
                ". Zeig mir das vollständige Rezept für ${prefs.servings} Portionen.",
        )
    }

    /** Wohin „Zurück“ auf der Rezeptseite führt: zur Webseite, aus der das Rezept kam, sonst zum Start. */
    private var detailReturn = RecipeScreen.Library

    fun showRecipe(recipe: Recipe, servings: Int? = null) {
        detailReturn = if (screen == RecipeScreen.Browser) RecipeScreen.Browser else RecipeScreen.Library
        resetQa(recipe.id)
        shown = recipe
        shownServings = servings ?: if (recipe.saved) prefs.servings else recipe.servings
        loadingIdea = null
        screen = RecipeScreen.Detail
    }

    /**
     * Holt das Rezept [id] auf die Detailseite, etwa nach einem Tipp auf die Rezept-Karte. Ein laufender Kochmodus
     * bleibt vorn. Liefert `false`, wenn das Rezept weder offen noch gespeichert ist.
     */
    fun reveal(id: String): Boolean {
        if (screen == RecipeScreen.Cooking && session != null) return true
        val r = shown?.takeIf { it.id == id } ?: recipe(id) ?: return false
        if (shown?.id == r.id) {
            loadingIdea = null
            screen = RecipeScreen.Detail
        } else showRecipe(r)
        return true
    }

    fun closeDetail() {
        screen = if (detailReturn == RecipeScreen.Browser && page != null) RecipeScreen.Browser else RecipeScreen.Library
    }

    // endregion

    // region Kochen

    fun startCooking(recipe: Recipe, servings: Int, now: Instant = Instant.now()) {
        resetQa(recipe.id)
        session = CookingSession(recipe, servings.coerceIn(1, 20), now)
        screen = RecipeScreen.Cooking
        persist()
    }

    fun update(next: CookingSession) {
        session = next
        persist()
    }

    /** Aktuellen bzw. angegebenen Schritt erledigen; passive Schritte starten ihren Timer. */
    fun complete(step: Step? = null, now: Instant = Instant.now()): Step? {
        val s = session ?: return null
        val target = step ?: s.current(now) ?: return null
        val next = s.complete(target, now)
        if (next.progress[target.id] is StepProgress.Running) target.timer?.let { startTimer(it, onlyIfIdle = true) }
        update(next)
        return target
    }

    fun back() = session?.let { update(it.back()) }

    /**
     * Der laufende Kochvorgang als Live-Aktivität für die Pille oben („Schritt 2 von 5“), solange man woanders ist.
     * Im Kochmodus selbst nicht, der zeigt alles groß.
     */
    fun liveActivity(now: Instant = Instant.now()): de.heimdash.data.LiveActivity? {
        val s = session ?: return null
        if (visible && screen == RecipeScreen.Cooking) return null
        val steps = s.recipe.steps
        val current = s.current(now)
        val index = current?.let { steps.indexOf(it) }?.takeIf { it >= 0 }
        return de.heimdash.data.LiveActivity(
            id = "heimdash_cooking",
            title = s.recipe.title,
            subtitle = index?.let { AppText.get(R.string.rec_step_of, it + 1, steps.size) } ?: AppText.get(R.string.rec_only_waiting),
            icon = "mdi:chef-hat",
            accent = 0xFFFF9F0AL,
            progress = if (steps.isEmpty()) null else s.doneCount().toFloat() / steps.size,
            eta = s.finishAt(now),
            priority = 50,
            details = listOfNotNull(current?.text),
        )
    }

    fun startTimer(timer: StepTimer, onlyIfIdle: Boolean = false) {
        val t = timers ?: return
        if (onlyIfIdle && t.named(timer.name).any { it.phase != TimerPhase.Ringing }) return
        t.start(Duration.ofSeconds(timer.seconds.toLong()), timer.name)
    }

    /** Rezept-Timer stoppen bzw. abbrechen. */
    fun stopTimer(name: String) {
        val t = timers ?: return
        t.named(name).forEach { t.cancel(it.id) }
    }

    /** Erinnerung zum Anfangen, klingelt wie ein Timer. */
    fun remind(after: Duration, title: String) {
        timers?.start(after, AppText.get(R.string.rec_cooking_title, title).take(40), de.heimdash.data.TimerKind.Reminder)
    }

    /**
     * Wozu gehört ein Timer? Erst über den laufenden Kochvorgang (Schritt mit diesem Timer-Namen), sonst nach
     * Stichwörtern im Namen. `null`, wenn nichts passt.
     */
    fun timerKind(name: String?): TimerKind? {
        val n = name?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        session?.recipe?.steps?.firstOrNull { it.timer?.name?.lowercase() == n }?.let { step ->
            when (step.resource) {
                Resource.Oven -> return TimerKind.Oven
                Resource.Fridge -> return TimerKind.Cold
                Resource.Stove -> return if (PotWords.any { it in n } || PotWords.any { it in step.text.lowercase() }) TimerKind.Pot else TimerKind.Stove
                null -> if (step.attention == Attention.Passive) return TimerKind.Rest
            }
        }
        return when {
            OvenWords.any { it in n } -> TimerKind.Oven
            ColdWords.any { it in n } -> TimerKind.Cold
            PotWords.any { it in n } -> TimerKind.Pot
            PanWords.any { it in n } -> TimerKind.Stove
            RestWords.any { it in n } -> TimerKind.Rest
            else -> null
        }
    }

    enum class TimerKind { Oven, Stove, Pot, Cold, Rest }

    private val OvenWords = listOf("ofen", "back", "pizza", "auflauf", "blech", "kuchen", "brot", "gratin", "vorheiz", "lasagne", "grill")
    private val PotWords = listOf("nudel", "spaghetti", "pasta", "reis", "kartoffel", "wasser", "suppe", "curry", "eier", "köchel", "koch", "brühe", "soße", "sauce", "linsen", "gnocchi")
    private val PanWords = listOf("pfanne", "brat", "anbrat", "zwiebel", "steak", "herd", "röst")
    private val ColdWords = listOf("kühl", "kalt", "gefrier", "frost")
    private val RestWords = listOf("ruhe", "teig", "zieh", "marin", "quell", "geh")

    /** Restzeit eines Rezept-Timers, falls er läuft. */
    fun timerLeft(name: String, now: Instant = Instant.now()): Duration? =
        timers?.named(name)?.firstOrNull()?.remaining(now)

    fun timerRinging(name: String): Boolean = timers?.named(name)?.any { it.phase == TimerPhase.Ringing } == true

    /**
     * Regelmäßig aufrufen: Laufende passive Schritte gelten als fertig, sobald ihre Zeit um ist und ihr Timer
     * gestoppt wurde (oder es keinen gab).
     */
    fun tick(now: Instant = Instant.now()) {
        val s = session ?: return
        var next = s
        for (step in s.running()) {
            val end = s.endOf(step) ?: continue
            val timerGone = step.timer?.let { timers?.named(it.name).isNullOrEmpty() } ?: true
            if (!now.isBefore(end) && timerGone) next = next.finishRunning(step, now)
        }
        if (next != s) update(next)
    }

    fun finishCooking() {
        val s = session ?: return
        finished = s
        session = null
        screen = RecipeScreen.Finish
        persist()
    }

    fun cancelCooking() {
        session = null
        screen = if (shown != null) RecipeScreen.Detail else RecipeScreen.Library
        persist()
    }

    /** Abschluss: Bewertung, Notiz, Foto; auf Wunsch gespeichert. */
    fun completeFinish(rating: Int?, notes: String?, photo: String?, keep: Boolean, today: LocalDate = LocalDate.now()) {
        val s = finished ?: return
        val r = s.recipe
        val updated = (recipe(r.id) ?: r).copy(
            rating = rating ?: r.rating,
            notes = notes?.trim()?.takeIf { it.isNotEmpty() } ?: r.notes,
            imageFile = photo ?: r.imageFile,
            imageGenerated = if (photo != null) false else r.imageGenerated,
            lastCooked = today,
            cookedCount = r.cookedCount + 1,
        )
        if (keep || recipe(r.id) != null) save(updated)
        val stored = recipe(r.id)
        history.add(0, CookLog(newId("c"), r.id, r.title, today, s.servings, rating, photo ?: updated.imageFile, recipe = if (stored == null) updated else null))
        if (this.today?.recipe?.id == r.id) this.today = null
        persist()
        finished = null
        shown = if (keep || recipe(r.id) != null) recipe(r.id) else null
        screen = RecipeScreen.Library
    }

    // endregion

    // region Zwischenfragen

    private fun resetQa(recipeId: String) {
        if (qaFor != recipeId) qa.clear()
        qaFor = recipeId
    }

    /** Frage zum Rezept, getippt oder als Vorschlag angetippt; die Antwort erscheint im Rezept und wird vorgelesen. */
    fun askAbout(question: String) {
        val q = question.trim().takeIf { it.isNotEmpty() } ?: return
        closeOpenQa()
        qa.add(RecipeQa(System.nanoTime(), q))
        askQuiet(q)
    }

    /** Knopf „Frage stellen“: Sprachblase öffnen, zuhören; die Antwort landet im Rezept. */
    fun askByVoice() {
        closeOpenQa()
        voiceQuestion = true
        listen()
    }

    /**
     * Stand der KI-Antwort, aus dem Assistenten gemeldet. Eine offene Frage bekommt die Antwort; ohne offene Frage
     * entsteht ein neuer Eintrag, wenn die Antwort von der KI kommt ([fromAi]), etwa nach „Hey Jarvis, kann ich statt
     * Butter Öl nehmen?“. Lokale Befehle wie „weiter“ landen nicht hier.
     */
    fun noteAnswer(transcript: String, text: String, finished: Boolean, failed: Boolean, fromAi: Boolean) {
        if (!visible || screen != RecipeScreen.Cooking && screen != RecipeScreen.Detail) return
        val i = qa.indexOfLast { !it.finished }
        when {
            i >= 0 -> qa[i] = qa[i].copy(answer = text, finished = finished, failed = failed)
            (fromAi || voiceQuestion) && transcript.isNotBlank() && text.isNotBlank() -> {
                val last = qa.lastOrNull()
                if (last != null && last.question == transcript && last.answer.isNotEmpty() && text.startsWith(last.answer.take(20))) {
                    qa[qa.lastIndex] = last.copy(answer = text, finished = finished, failed = failed)
                } else qa.add(RecipeQa(System.nanoTime(), transcript, text, finished, failed))
            }
        }
        if (finished) voiceQuestion = false
        while (qa.size > 12) qa.removeAt(0)
    }

    private fun closeOpenQa() {
        qa.indices.filter { !qa[it].finished }.forEach { qa[it] = qa[it].copy(finished = true, failed = qa[it].answer.isEmpty(), answer = qa[it].answer.ifEmpty { AppText.get(R.string.rec_no_answer) }) }
    }

    // endregion

    // region Einkauf

    /** Zutaten, die laut Prüfliste fehlen. */
    fun missing(recipe: Recipe): List<Ingredient> {
        val present = checkedIngredients(recipe)
        return recipe.ingredients.filter { it.id !in present }
    }

    /** Ergebnis von [addMissing]: was neu draufsteht und was dort schon stand. */
    data class ShoppingAdd(val added: List<String>, val already: List<String>) {
        /** Fertiger Satz für Hinweis und Sprachausgabe. */
        val message: String get() = when {
            added.isEmpty() && already.isEmpty() -> AppText.get(R.string.rep_nothing_missing)
            added.isEmpty() -> AppText.get(R.string.rec_all_on_list)
            else -> AppText.plural(R.plurals.rec_added_to_list, added.size, added.size) +
                if (already.isEmpty()) "." else ", " + AppText.plural(R.plurals.rec_already_on_list, already.size, already.size) + "."
        }
    }

    /**
     * Setzt die fehlenden Zutaten von [recipe] mit Menge und Vermerk auf die Einkaufsliste. Was dort schon offen steht
     * (gleiche Zutat, auch ohne Menge), kommt nicht doppelt drauf. Wirft [de.heimdash.data.ShoppingUnavailable].
     */
    suspend fun addMissing(recipe: Recipe, servings: Int): ShoppingAdd {
        val wanted = missing(recipe)
        if (wanted.isEmpty()) return ShoppingAdd(emptyList(), emptyList())
        val open = de.heimdash.data.ShoppingList.openItems().second.map { de.heimdash.data.ShoppingList.plain(it.summary) }
        val (already, fresh) = wanted.partition { i -> open.any { FoodNames.matches(it, i.name) } }
        val factor = servings.toDouble() / recipe.servings.coerceAtLeast(1)
        val entries = fresh.map { Checklist.entry(it, factor, recipe.title) }
        if (entries.isNotEmpty()) de.heimdash.data.ShoppingList.add(entries)
        // Wer für ein Rezept einkauft, will es heute kochen: auf dem Start als „Heute: …“.
        planToday(recipe, servings)
        return ShoppingAdd(fresh.map { it.name }, already.map { it.name })
    }

    /**
     * Für eine Antwort zur Einkaufsliste: die Liste zeigen, außer beim Kochen oder Abschließen, das bleibt stehen.
     * Liefert, ob umgeschaltet wurde.
     */
    fun focusShopping(): Boolean {
        if (screen == RecipeScreen.Cooking || screen == RecipeScreen.Finish) return false
        screen = RecipeScreen.Shopping
        return true
    }

    suspend fun readRecipePhoto(photo: Bitmap): RecipeParse {
        val reader = vision ?: throw VisionReader.Unavailable(AppText.get(R.string.rec_photos_unavailable))
        val parsed = AiRecipeReader.read(reader.read(photo, VisionReader.RecipePrompt), newId())
        return if (parsed is RecipeParse.Ok) parsed.copy(recipe = parsed.recipe.copy(source = RecipeSource(SourceKind.Own, name = AppText.get(R.string.rec_from_photo)))) else parsed
    }

    // endregion

    /** Eine kurze Beschreibung des Stands für die KI, bei jeder Anfrage neu. */
    fun contextLine(now: Instant = Instant.now(), today: LocalDate = LocalDate.now()): String? = buildString {
        appendLine("Uhrzeit: ${now.atZone(ZoneId.systemDefault()).format(TimeFormat)}")
        if (prefs.likes.isNotBlank()) appendLine("Essensvorlieben im Haushalt: ${prefs.likes.trim()}")
        todayPlan(today)?.let { appendLine("Für heute vorgemerkt: ${it.recipe.title}" + (if (it.recipe.saved) " [${it.recipe.id}]" else "")) }
        if (history.isNotEmpty()) appendLine("Zuletzt gekocht: " + history.take(5).joinToString("; ") { "${it.title} (${it.date.format(DateFormat)})" })
        activeHave(now).takeIf { it.isNotEmpty() }?.let { appendLine("Genannt, ist da: ${it.joinToString(", ")}") }
        appendLine("Standardportionen: ${prefs.servings}")
        if (saved.isNotEmpty()) appendLine("Meine Rezepte: " + saved.take(40).joinToString("; ") { r ->
            "${r.title} [${r.id}]" + (r.rating?.let { ", $it★" } ?: "") + (r.lastCooked?.let { ", zuletzt ${it.format(DateFormat)}" } ?: "")
        })
        if (dismissed.isNotEmpty() && dismissedOn == today) appendLine("Heute nicht gewünscht: ${dismissed.joinToString(", ")}")
        session?.let { s ->
            val cur = s.current(now)
            append("Kochmodus läuft: ${s.recipe.title}, ${s.servings} Portionen, ${s.doneCount()} von ${s.recipe.steps.size} Schritten erledigt")
            cur?.let { step ->
                append(", jetzt Schritt ${s.recipe.steps.indexOf(step) + 1}: „${step.text}“")
                val need = step.ingredients.mapNotNull { s.recipe.ingredient(it)?.label(s.factor) }
                if (need.isNotEmpty()) append(" (braucht ${need.joinToString(", ")})")
            }
            s.running().forEach { st -> st.timer?.let { t -> timerLeft(t.name, now)?.let { left -> append(", Timer ${t.name} noch ${left.toMinutes()} min") } } }
            appendLine(", fertig um ${s.finishAt(now).atZone(ZoneId.systemDefault()).format(TimeFormat)}")
        }
        if (visible) appendLine(
            "Bildschirm: Rezepte-App, " + when (screen) {
                RecipeScreen.Library -> "Startseite mit „Was koche ich?“, Vorschlägen und Sammlung"
                RecipeScreen.Detail -> "Detailseite eines Rezepts"
                RecipeScreen.Cooking -> "Kochmodus"
                RecipeScreen.Finish -> "Abschluss nach dem Kochen (Bewertung)"
                RecipeScreen.Shopping -> "Einkaufsliste"
                RecipeScreen.Browser -> "Webseite ${pageUrl ?: page} („${pageTitle.orEmpty()}“)" + if (pageHasRecipe) ", enthält ein Rezept zum Übernehmen" else ""
            } + ". Fragen wie „wie lange noch?“, „was ist das?“ oder „kann ich das ersetzen?“ beziehen sich auf das, was dort zu sehen ist.",
        )
        when (screen) {
            RecipeScreen.Library -> if (ideas.isNotEmpty()) appendLine("Ideen zeigen: " + ideas.mapIndexed { i, c -> "${i + 1}. ${c.title}" }.joinToString("; "))
            RecipeScreen.Detail -> shown?.let {
                appendLine("Rezept offen: ${it.title} [${it.id}], ${shownServings} Portionen" + if (it.saved) ", gespeichert" else ", noch nicht gespeichert")
                appendLine(recipeBrief(it, shownServings.toDouble() / it.servings.coerceAtLeast(1)))
            }
            RecipeScreen.Cooking -> session?.let { appendLine(recipeBrief(it.recipe, it.factor)) }
            else -> Unit
        }
    }.trim().ifEmpty { null }

    /** Zutaten und Schritte kurz, damit die KI Zwischenfragen zum Rezept beantworten kann. */
    private fun recipeBrief(r: Recipe, factor: Double): String = buildString {
        append("Zutaten: ")
        append(r.ingredients.joinToString("; ") { it.label(factor) })
        append(". Schritte: ")
        append(r.steps.mapIndexed { i, s -> "${i + 1}. ${s.text} (${s.minutes} min)" }.joinToString(" "))
        r.notes?.let { append(" Notiz: $it") }
    }

    private fun resetDismissedIfNewDay() {
        val today = LocalDate.now()
        if (today != dismissedOn) {
            dismissed.clear()
            dismissedOn = today
        }
    }

    private fun persist() {
        val target = file ?: return
        val json = JSONObject()
            .put("saved", JSONArray(saved.map(RecipeCodec::encode)))
            .put("history", CookLogCodec.encode(history.take(300)))
            .putOpt("session", session?.let(CookingSessionCodec::encode))
            .putOpt("today", today?.let { JSONObject().put("recipe", RecipeCodec.encode(it.recipe)).put("servings", it.servings).put("date", it.date.toString()) })
            .put("prefs", JSONObject().put("version", 2).put("servings", prefs.servings).put("likes", prefs.likes))
            .toString()
        writer.execute {
            runCatching {
                val tmp = File(target.parentFile, target.name + ".tmp")
                tmp.writeText(json)
                tmp.renameTo(target)
            }
        }
    }

    private val DateFormat get() = de.heimdash.ui.AppFormat.date("dM")
    private val HaveLifetime: Duration = Duration.ofHours(2)
    val TimeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
}
