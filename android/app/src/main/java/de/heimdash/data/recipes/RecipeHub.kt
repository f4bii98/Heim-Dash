package de.heimdash.data.recipes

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
enum class RecipeScreen { Library, Ideas, Compare, Detail, Cooking, Finish, Pantry, Shopping }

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
    val pantry = mutableStateListOf<PantryItem>()
    val ideas = mutableStateListOf<IdeaCard>()
    /** Rückfrage der KI über dem Moodboard. */
    var ideaQuestion by mutableStateOf<String?>(null)
    /** „Heute nicht“ weggewischte Ideen (Titel), gelten bis Mitternacht. */
    val dismissed = mutableStateListOf<String>()
    private var dismissedOn: LocalDate = LocalDate.now()
    /** Zum Vergleichen vorgemerkte Ideen. */
    val picked = mutableStateListOf<String>()
    var compare by mutableStateOf<List<IdeaCard>>(emptyList())
        private set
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
    /** Öffnet die Rezepte-App vorn, etwa für das Moodboard oder den Kochmodus. */
    var open: () -> Unit = {}
    /**
     * Zeigt die Rezepte-App hinter der Antwort des Assistenten, wenn er ein Rezept geöffnet hat. Antippt man die
     * Rezept-Karte in der Blase, holt [reveal] es nach vorn; sonst bleibt es auf der Detailseite liegen.
     */
    var peek: () -> Unit = {}
    var vision: VisionReader? = null
        private set

    private var timers: Timers? = null

    /** Abgehakte Zutaten je Rezept, nur bis die App neu startet. Was im Vorrat ist, gilt anfangs als abgehakt. */
    private val checked = androidx.compose.runtime.mutableStateMapOf<String, Set<String>>()

    fun checkedIngredients(recipe: Recipe): Set<String> = checked[recipe.id]
        ?: recipe.ingredients.filter { i -> pantry.any { Pantry.matches(it.name, i.name) } }.map { it.id }.toSet()

    fun toggleIngredient(recipe: Recipe, id: String) {
        val now = checkedIngredients(recipe)
        checked[recipe.id] = if (id in now) now - id else now + id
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
        val data = runCatching { file?.takeIf { it.exists() }?.readText()?.let(::JSONObject) }.getOrNull()
        if (data == null) {
            saved.addAll(SampleRecipes.all)
            persist()
        } else {
            saved.addAll(data.optJSONArray("saved").objects().mapNotNull { runCatching { RecipeCodec.decode(it) }.getOrNull() })
            pantry.addAll(ReceiptCodec.decode(data.optJSONArray("pantry")))
            history.addAll(CookLogCodec.decode(data.optJSONArray("history")))
            session = data.optJSONObject("session")?.let(CookingSessionCodec::decode)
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
        notice = if (next.favorite) "Zu den Favoriten" else "Aus den Favoriten entfernt"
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
        val r = recipe(log.recipeId) ?: log.recipe ?: return run { notice = "Dieses Rezept ist nicht mehr vorhanden" }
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
        picked.clear()
        loadingIdea = null
        screen = RecipeScreen.Ideas
    }

    fun dismiss(card: IdeaCard) {
        resetDismissedIfNewDay()
        dismissed += card.title
        ideas.removeAll { it.id == card.id }
        picked.remove(card.id)
    }

    fun togglePick(card: IdeaCard) {
        if (card.id in picked) picked.remove(card.id) else if (picked.size < 3) picked.add(card.id)
    }

    fun compareIdeas(cards: List<IdeaCard>) {
        compare = cards.take(3)
        screen = RecipeScreen.Compare
    }

    /** Tippt man eine Idee an: gespeicherte sofort zeigen, sonst schreibt die KI das ganze Rezept. */
    fun choose(card: IdeaCard) {
        val savedRecipe = card.savedId?.let(::recipe)
        if (savedRecipe != null) return showRecipe(savedRecipe)
        loadingIdea = card.id
        ask(
            "Ich nehme die Idee „${card.title}“" + (card.sourceUrl?.let { " (Quelle: $it)" } ?: "") +
                ". Zeig mir das vollständige Rezept für ${prefs.servings} Portionen.",
        )
    }

    fun showRecipe(recipe: Recipe, servings: Int? = null) {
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
        screen = if (ideas.isNotEmpty() && shown?.saved != true) RecipeScreen.Ideas else RecipeScreen.Library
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
        timers?.start(after, "Kochen: $title".take(40), de.heimdash.data.TimerKind.Reminder)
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

    /** Abschluss: Bewertung, Notiz, Foto; auf Wunsch gespeichert und aus dem Vorrat abgebucht. */
    fun completeFinish(rating: Int?, notes: String?, photo: String?, keep: Boolean, usePantry: Boolean, today: LocalDate = LocalDate.now()) {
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
        persist()
        if (usePantry) {
            val used = r.ingredients.map { it.name }
            pantry.removeAll { item -> used.any { Pantry.matches(item.name, it) } }
            persist()
        }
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
        qa.indices.filter { !qa[it].finished }.forEach { qa[it] = qa[it].copy(finished = true, failed = qa[it].answer.isEmpty(), answer = qa[it].answer.ifEmpty { "Keine Antwort" }) }
    }

    // endregion

    // region Vorrat und Einkauf

    fun addPantry(items: List<PantryItem>) {
        pantry.addAll(items)
        persist()
    }

    fun removePantry(id: String) {
        pantry.removeAll { it.id == id }
        persist()
    }

    fun shiftPantry(id: String, days: Long) {
        val i = pantry.indexOfFirst { it.id == id }
        if (i < 0) return
        pantry[i] = pantry[i].copy(bestBefore = pantry[i].bestBefore.plusDays(days))
        persist()
    }

    /** Zutaten, die nicht im Vorrat sind; Salz, Pfeffer und Wasser setzt niemand auf die Liste. */
    fun missing(recipe: Recipe): List<Ingredient> = recipe.ingredients.filter { i ->
        Basics.none { Pantry.matches(i.name, it) && i.name.length <= it.length + 3 } && pantry.none { Pantry.matches(it.name, i.name) }
    }

    /** Setzt Einträge auf die Einkaufsliste in Home Assistant; liefert eine Meldung. */
    /**
     * Für eine Antwort zur Einkaufsliste: die Liste zeigen, außer beim Kochen oder Abschließen, das bleibt stehen.
     * Liefert, ob umgeschaltet wurde.
     */
    fun focusShopping(): Boolean {
        if (screen == RecipeScreen.Cooking || screen == RecipeScreen.Finish) return false
        screen = RecipeScreen.Shopping
        return true
    }

    suspend fun addToShoppingList(items: List<String>): String {
        return try {
            val list = de.heimdash.data.ShoppingList.add(items)
            "${items.size} ${if (items.size == 1) "Eintrag" else "Einträge"} auf „${list.name}“"
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: de.heimdash.data.ShoppingUnavailable) { e.message.orEmpty() }
        catch (_: Exception) { "Die Einkaufsliste hat nicht geantwortet" }
    }

    suspend fun readReceipt(photo: Bitmap): List<PantryItem> {
        val reader = vision ?: throw VisionReader.Unavailable("Fotos lesen ist nicht eingerichtet")
        val json = reader.read(photo, VisionReader.ReceiptPrompt)
        return ReceiptCodec.read(json, LocalDate.now()) { newId("p") }
    }

    suspend fun readRecipePhoto(photo: Bitmap): RecipeParse {
        val reader = vision ?: throw VisionReader.Unavailable("Fotos lesen ist nicht eingerichtet")
        val parsed = AiRecipeReader.read(reader.read(photo, VisionReader.RecipePrompt), newId())
        return if (parsed is RecipeParse.Ok) parsed.copy(recipe = parsed.recipe.copy(source = RecipeSource(SourceKind.Own, name = "Vom Foto"))) else parsed
    }

    // endregion

    /** Eine kurze Beschreibung des Stands für die KI, bei jeder Anfrage neu. */
    fun contextLine(now: Instant = Instant.now(), today: LocalDate = LocalDate.now()): String? = buildString {
        if (prefs.likes.isNotBlank()) appendLine("Essensvorlieben im Haushalt: ${prefs.likes.trim()}")
        appendLine("Standardportionen: ${prefs.servings}")
        if (saved.isNotEmpty()) appendLine("Meine Rezepte: " + saved.take(40).joinToString("; ") { r ->
            "${r.title} [${r.id}]" + (r.rating?.let { ", $it★" } ?: "") + (r.lastCooked?.let { ", zuletzt ${it.format(DateFormat)}" } ?: "")
        })
        val soon = Pantry.sorted(pantry).filter { Pantry.urgency(it, today) != Urgency.Later }
        if (soon.isNotEmpty()) appendLine("Vorrat, muss bald weg: " + soon.take(12).joinToString(", ") { "${it.name} (${daysText(it.daysLeft(today))})" })
        val later = pantry.filter { Pantry.urgency(it, today) == Urgency.Later }
        if (later.isNotEmpty()) appendLine("Weiterer Vorrat: " + later.take(25).joinToString(", ") { it.name })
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
                RecipeScreen.Library -> "Seite „Meine Rezepte“"
                RecipeScreen.Ideas -> "Seite „Ideen“ (Moodboard)"
                RecipeScreen.Compare -> "Vergleich von Ideen"
                RecipeScreen.Detail -> "Detailseite eines Rezepts"
                RecipeScreen.Cooking -> "Kochmodus"
                RecipeScreen.Finish -> "Abschluss nach dem Kochen (Bewertung)"
                RecipeScreen.Pantry -> "Vorrat"
                RecipeScreen.Shopping -> "Einkaufsliste"
            } + ". Fragen wie „wie lange noch?“, „was ist das?“ oder „kann ich das ersetzen?“ beziehen sich auf das, was dort zu sehen ist.",
        )
        when (screen) {
            RecipeScreen.Ideas -> if (ideas.isNotEmpty()) appendLine("Moodboard zeigt: " + ideas.mapIndexed { i, c -> "${i + 1}. ${c.title}" }.joinToString("; ") +
                (if (picked.isNotEmpty()) ". Vorgemerkt: " + ideas.withIndex().filter { it.value.id in picked }.joinToString(", ") { "${it.index + 1}" } else ""))
            RecipeScreen.Compare -> appendLine("Vergleich zeigt: " + compare.joinToString("; ") { it.title })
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

    private fun daysText(days: Long) = when {
        days < 0 -> "abgelaufen"
        days == 0L -> "heute"
        days == 1L -> "morgen"
        else -> "in $days Tagen"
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
            .put("pantry", ReceiptCodec.encode(pantry.toList()))
            .put("history", CookLogCodec.encode(history.take(300)))
            .putOpt("session", session?.let(CookingSessionCodec::encode))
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

    private val Basics = listOf("Salz", "Pfeffer", "Wasser")
    private val DateFormat = DateTimeFormatter.ofPattern("d.M.")
    val TimeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
}
