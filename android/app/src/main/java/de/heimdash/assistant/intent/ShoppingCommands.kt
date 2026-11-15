package de.heimdash.assistant.intent

import java.util.Locale
import java.util.regex.Pattern

/**
 * Schnellpfad ohne KI für „auf die Einkaufsliste“: erkennt typische Sätze und liefert die Artikel, so wie sie auf
 * der Liste stehen sollen („Schreib Eier und Butter auf die Liste“ → `Eier`, `Butter`). Arbeitet auf dem rohen
 * Text, weil [Normalizer] Artikel, „und“ und Umlaute verändert. Was nicht sicher passt, ist `null` und geht an
 * Licht-, Timer-Parser oder KI.
 */
object ShoppingCommands {

    fun parse(text: String): List<String>? {
        val t = clean(text)
        if (t.isEmpty()) return null
        explicit(t)?.let { return it }
        return implicit(t)
    }

    /** Nennt die Liste: „Setz Milch auf die Einkaufsliste“, „Füg Kaffee zur Einkaufsliste hinzu“, „Milch auf die Einkaufsliste“. */
    private fun explicit(t: String): List<String>? {
        val m = Explicit.matchEntire(t) ?: return null
        var verb = m.groups["verb"]?.value
        var raw = m.groups["items"]!!.value
        // Die Erkennung zieht „Schreib Hühnchen“ gern zu „Schreibhühnchen“ zusammen.
        if (verb == null) unglue(raw)?.let { (glued, rest) -> verb = glued; raw = rest }
        val tail = m.groups["tail"]?.value.orEmpty()
        val list = m.groups["list"]!!.value.lowercase(Locale.GERMAN)
        val tailWords = tail.lowercase(Locale.GERMAN).split(' ').filter { it.isNotEmpty() }
        if (tailWords.any { it !in TailVerbs && it !in Trailing }) return null
        // „auf die Liste“ allein ist zu vage; dann muss ein Verb dabei sein.
        if (list == "liste" && verb == null && tailWords.none { it in TailVerbs }) return null
        return items(raw, strict = false)
    }

    /** „schreibhühnchen milch“ → (`schreib`, `hühnchen milch`); `null`, wenn das erste Wort kein angeklebtes Verb hat. */
    private fun unglue(raw: String): Pair<String, String>? {
        val first = raw.substringBefore(' ')
        val lower = first.lowercase(Locale.GERMAN)
        val verb = GluedVerbs.firstOrNull { lower.startsWith(it) && lower.length >= it.length + 3 } ?: return null
        val rest = lower.removePrefix(verb)
        // Echte Wörter wie „Schreibpapier“ oder „Packband“ bleiben ganz.
        if (CompoundTails.any { rest.startsWith(it) }) return null
        return verb to (first.substring(verb.length) + raw.substring(first.length))
    }

    /** Ohne Liste: „Wir brauchen Klopapier“, „Die Milch ist alle“. Strenger, damit „Wir brauchen mehr Licht“ nicht passt. */
    private fun implicit(t: String): List<String>? {
        val m = Need.matchEntire(t) ?: Empty.matchEntire(t) ?: return null
        return items(m.groups["items"]!!.value, strict = true)
    }

    private fun items(raw: String, strict: Boolean): List<String>? {
        val parts = raw.split(Separator).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        val items = parts.map { part ->
            val words = part.split(' ').filter { it.isNotEmpty() }.toMutableList()
            while (words.isNotEmpty() && words.first().lowercase(Locale.GERMAN) in Leading) words.removeAt(0)
            while (words.isNotEmpty() && words.last().lowercase(Locale.GERMAN) in Trailing) words.removeAt(words.lastIndex)
            words
        }
        if (items.any { it.isEmpty() || it.size > MaxWords }) return null
        if (items.any { words -> words.any { it.lowercase(Locale.GERMAN) in Questions } }) return null
        if (strict && items.flatten().flatMap { Normalizer.name(it) }.any { it in NotGroceries || it in NeverItems }) return null
        return items.map { capitalize(it.joinToString(" ")) }.distinctBy { it.lowercase(Locale.GERMAN) }
    }

    private fun capitalize(item: String) = item.replaceFirstChar { it.titlecase(Locale.GERMAN) }

    /** Satzzeichen außer Komma weg, Füllwörter am Anfang weg; die Schreibweise bleibt („2 Liter Milch“). */
    private fun clean(text: String): String {
        var t = text
            .replace(Regex("[.!?;:„“”\"«»()]"), " ")
            .replace(Regex("\\s*,\\s*"), " , ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimEnd(',').trim()
        // „Hey, bitte …“, „Kannst du …“
        while (true) {
            val next = t.replace(Opening, "").trim().trimStart(',').trim()
            if (next == t) break
            t = next
        }
        return t
    }

    /** Was jemand über die Liste wissen will, ohne etwas daraufzusetzen. */
    enum class Query { Show, Read }

    /**
     * „Zeig die Einkaufsliste“ ([Query.Show]) oder „Was steht auf der Einkaufsliste?“, „Was müssen wir noch
     * einkaufen?“ ([Query.Read]); sonst `null`.
     */
    fun query(text: String): Query? {
        val t = clean(text).replace(" , ", " ")
        return when {
            ShowList.matches(t) -> Query.Show
            ReadList.matches(t) || ToBuy.matches(t) -> Query.Read
            else -> null
        }
    }

    /** Antwort auf [Query.Read]: alles bis acht Einträge, sonst die ersten sechs und wie viele noch; ohne Vermerke in Klammern. */
    fun readReply(entries: List<String>): String = entries.map { de.heimdash.data.ShoppingList.plain(it) }.distinct().let { items -> when {
        items.isEmpty() -> "Die Einkaufsliste ist leer."
        items.size == 1 -> "Auf der Einkaufsliste steht nur ${items[0]}."
        items.size <= 8 -> "Auf der Einkaufsliste: ${items.dropLast(1).joinToString(", ")} und ${items.last()}."
        else -> "Auf der Einkaufsliste stehen ${items.size} Sachen, unter anderem ${items.take(6).joinToString(", ")}."
    } }

    /** Antwort auf [Query.Show]: kurz, die Liste ist ja zu sehen. */
    fun showReply(count: Int): String = when (count) {
        0 -> "Die Einkaufsliste ist leer."
        1 -> "Eine Sache steht drauf."
        else -> "$count Sachen stehen drauf."
    }

    /** „Milch und Eier“, „Milch, Eier und Butter“ */
    fun reply(items: List<String>): String {
        val names = when (items.size) {
            1 -> items[0]
            else -> items.dropLast(1).joinToString(", ") + " und " + items.last()
        }
        return "$names ${if (items.size == 1) "steht" else "stehen"} auf der Einkaufsliste."
    }

    private const val MaxWords = 4

    /** Längere zuerst, damit „schreibe“ vor „schreib“ greift. */
    private val GluedVerbs = listOf("schreibe", "schreib", "setze", "setz", "füge", "füg", "trage", "trag", "packe", "pack")
    private val CompoundTails = listOf(
        "papier", "block", "blöcke", "heft", "waren", "tisch", "maschine", "zeug", "stift", "band", "folie", "tasche", "taschen",
        "ling", "linge", "kasten", "esel", "ung", "en", "er", "t ",
    )

    private fun regex(pattern: String) = Pattern.compile(pattern, Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE).toRegex()

    private val Opening = regex("^(hey|hallo|ok|okay|bitte|also|und|kannst du|könntest du|würdest du|kann man|du kannst|mal)\\b")

    private const val VerbAlternatives =
        "setz|setze|setzt|setzen|schreib|schreibe|schreibt|schreiben|pack|packe|packt|packen|tu|tue|tut|füg|füge|fügt|" +
            "trag|trage|tragt|leg|lege|notier|notiere|nimm|nehm|merk|merke|vermerk|vermerke|kommt|kommen|muss|müssen"
    private val TailVerbs = setOf(
        "setzen", "schreiben", "packen", "tun", "hinzufügen", "hinzu", "eintragen", "ein", "notieren", "nehmen", "drauf", "dazu",
        "rauf", "draufsetzen", "draufschreiben", "aufnehmen", "auf", "setzt", "schreibst", "setzt", "packst",
    )
    private val Explicit = regex(
        "^(?:(?<verb>$VerbAlternatives)\\s+)?(?:(?:bitte|mal|doch|noch|auch|du|ihr)\\s+)*(?<items>.+?)\\s+" +
            "(?:mit\\s+)?(?:(?:auf|in|an)\\s+(?:(?:die|unsere|meine|deine|eure)\\s+)?|zur\\s+|zu\\s+(?:(?:der|unserer|meiner|deiner|eurer)\\s+)?)" +
            "(?<list>einkaufsliste|einkaufszettel|shoppingliste|liste)(?<tail>(?:\\s+[a-zäöüß]+)*)$",
    )
    private const val ListWord = "(?:einkaufsliste|einkaufszettel|shoppingliste)"
    private const val Owner = "(?:(?:die|der|unsere|unserer|meine|meiner)\\s+)?"
    private val ShowList = regex(
        "^(?:(?:zeig|zeige|zeigt|öffne|öffnen|öffnet|mach|zeigen)\\s+)(?:(?:mir|uns|mal|bitte|doch)\\s+)*$Owner$ListWord(?:\\s+(?:an|auf|bitte))*$|" +
            "^$Owner$ListWord(?:\\s+(?:zeigen|öffnen|anzeigen|bitte))*$",
    )
    private val ReadList = regex(
        "^(?:(?:was|welche sachen|wie viel|wieviel)\\s+)(?:steht|stehen|ist)\\s+(?:(?:alles|noch|gerade|denn|so|da)\\s+)*(?:auf|in)\\s+$Owner(?:$ListWord|liste)(?:\\s+(?:drauf|drin))?$|" +
            "^(?:lies|lese|lest)\\s+(?:(?:mir|uns|mal|bitte|doch)\\s+)*$Owner$ListWord\\s+vor$",
    )
    private val ToBuy = regex("^was\\s+(?:muss|müssen|soll|sollen|brauche|brauchen)\\s+(?:ich|wir)\\s+(?:(?:noch|alles|heute|morgen)\\s+)*(?:einkaufen|kaufen|besorgen|holen)(?:\\s+gehen)?$")
    private val Need = regex("^(?:wir|ich)\\s+(?:brauchen|brauche|benötigen|benötige)\\s+(?:(?:noch|dringend|mal|wieder|unbedingt|bitte)\\s+)*(?<items>.+)$")
    private val Empty = regex("^(?<items>.+?)\\s+(?:ist|sind)\\s+(?:alle|aufgebraucht)$")
    private val Separator = regex("\\s*(?:,|\\bund\\b|\\bsowie\\b|\\bplus\\b)\\s*")

    /** Vor einem Artikel: Artikel, Pronomen, Füllwörter. */
    private val Leading = setOf(
        "der", "die", "das", "den", "dem", "des", "ein", "eine", "einen", "einer", "eines", "etwas", "noch", "bitte", "mal",
        "auch", "doch", "gleich", "neue", "neuen", "neues", "neuer", "unsere", "unseren", "unser", "meine", "mein", "meinen",
        "unsere", "wieder", "dringend", "du", "ihr", "mir", "uns",
    )
    private val Trailing = setOf("bitte", "noch", "auch", "mal", "drauf", "dazu", "hinzu", "ein", "rauf", "auf")

    /** Fragesätze („Was steht auf der Liste?“) sind nie Artikel. */
    private val Questions = setOf("was", "wer", "wie", "wo", "wann", "welche", "welcher", "welches", "warum", "ob", "steht", "stehen", "ist", "sind",
        "haben", "habe", "hab", "gibt", "fehlt")

    /** Normalisierte Wörter, die in „Wir brauchen …“ kein Einkauf sind: Geräte, Timer, Zeit. */
    private val NeverItems = setOf("licht", "timer", "wecker", "minute", "minuten", "stunde", "stunden", "sekunde", "sekunden", "prozent", "musik", "szene")

    /** Zusätzlich für „Wir brauchen …“ ohne Liste. */
    private val NotGroceries = setOf(
        "mehr", "weniger", "heller", "dunkler", "waermer", "kaelter", "hilfe", "zeit", "ruhe", "pause", "heizung", "rezept", "rezepte",
        "idee", "ideen", "termin", "essen", "abendessen", "mittagessen", "fruehstueck", "urlaub", "es", "das", "dich", "hier",
        "jemanden", "jemand", "nichts", "alles", "an", "aus",
    )
}
