package de.heimdash.assistant.intent

import java.util.Locale
import java.util.regex.Pattern

/**
 * Englischer Schnellpfad ohne KI für „add milk to the shopping list“; Gegenstück zu [ShoppingCommands]. Arbeitet auf
 * dem rohen Text und liefert die Artikel, so wie sie auf der Liste stehen sollen („Put eggs and butter on the list“ →
 * `Eggs`, `Butter`). Was nicht sicher passt, ist `null` und geht an die anderen Parser oder die KI.
 */
object EnShoppingCommands {

    fun parse(text: String): List<String>? {
        val t = clean(text)
        if (t.isEmpty()) return null
        explicit(t)?.let { return it }
        return implicit(t)
    }

    /** Nennt die Liste: „Add milk to the shopping list“, „Put eggs on my list“, „Milk on the shopping list“. */
    private fun explicit(t: String): List<String>? {
        val m = Explicit.matchEntire(t) ?: return null
        val verb = m.groups["verb"]?.value
        val list = m.groups["list"]!!.value.lowercase(Locale.ENGLISH)
        val tail = m.groups["tail"]?.value.orEmpty().lowercase(Locale.ENGLISH).split(' ').filter { it.isNotEmpty() }
        if (tail.any { it !in Trailing }) return null
        // „on the list“ allein ist zu vage; dann muss ein Verb dabei sein.
        if (list == "list" && verb == null) return null
        return items(m.groups["items"]!!.value, strict = false)
    }

    /** Ohne Liste: „We need toilet paper“, „We're out of milk“. Strenger, damit „We need more light“ nicht passt. */
    private fun implicit(t: String): List<String>? {
        val m = Need.matchEntire(t) ?: OutOf.matchEntire(t) ?: Empty.matchEntire(t) ?: return null
        return items(m.groups["items"]!!.value, strict = true)
    }

    private fun items(raw: String, strict: Boolean): List<String>? {
        val parts = raw.split(Separator).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        val items = parts.map { part ->
            val words = part.split(' ').filter { it.isNotEmpty() }.toMutableList()
            while (words.isNotEmpty() && words.first().lowercase(Locale.ENGLISH) in Leading) words.removeAt(0)
            while (words.isNotEmpty() && words.last().lowercase(Locale.ENGLISH) in Trailing) words.removeAt(words.lastIndex)
            words
        }
        if (items.any { it.isEmpty() || it.size > MaxWords }) return null
        if (items.any { words -> words.any { it.lowercase(Locale.ENGLISH) in Questions } }) return null
        if (strict && items.flatten().flatMap { EnNormalizer.name(it) }.any { it in NotGroceries || it in NeverItems }) return null
        return items.map { capitalize(it.joinToString(" ")) }.distinctBy { it.lowercase(Locale.ENGLISH) }
    }

    private fun capitalize(item: String) = item.replaceFirstChar { it.titlecase(Locale.ENGLISH) }

    /** Satzzeichen außer Komma weg, Füllwörter am Anfang weg; die Schreibweise bleibt („2 liters of milk“). */
    private fun clean(text: String): String {
        var t = text
            .replace(Regex("[’`]"), "'")
            .replace(Regex("[.!?;:\"“”«»()]"), " ")
            .replace(Regex("\\s*,\\s*"), " , ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimEnd(',').trim()
        while (true) {
            val next = t.replace(Opening, "").trim().trimStart(',').trim()
            if (next == t) break
            t = next
        }
        return t
    }

    /** „Show the shopping list“ ([ShoppingCommands.Query.Show]) oder „What's on the shopping list?“ ([ShoppingCommands.Query.Read]). */
    fun query(text: String): ShoppingCommands.Query? {
        val t = clean(text).replace(" , ", " ")
        return when {
            ShowList.matches(t) -> ShoppingCommands.Query.Show
            ReadList.matches(t) || ToBuy.matches(t) -> ShoppingCommands.Query.Read
            else -> null
        }
    }

    private const val MaxWords = 4

    private fun regex(pattern: String) = Pattern.compile(pattern, Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE).toRegex()

    private val Opening = regex("^(hey|hi|hello|ok|okay|please|so|and|can you|could you|would you|will you|can we|could we|you can|just)\\b")

    private const val Verbs = "add|put|write|place|include|note|stick|throw|pop|jot|list|get|pick up|buy"
    private const val Owner = "(?:(?:the|our|my|your)\\s+)?"
    private const val ListWord = "(?:shopping\\s+list|grocery\\s+list|groceries\\s+list|shopping\\s+cart|grocery\\s+store\\s+list|list)"
    private val Explicit = regex(
        "^(?:(?<verb>$Verbs)\\s+)?(?:(?:please|also|just|some more|more)\\s+)*(?<items>.+?)\\s+" +
            "(?:(?:to|on|onto|in|into|at)\\s+)$Owner(?<list>$ListWord)(?<tail>(?:\\s+[a-z]+)*)$",
    )
    private val ShowList = regex(
        "^(?:(?:show|open|display|pull up|bring up|see)\\s+)(?:(?:me|us|please)\\s+)*$Owner(?:shopping|grocery)\\s+list(?:\\s+(?:please|now))*$|" +
            "^$Owner(?:shopping|grocery)\\s+list(?:\\s+please)?$",
    )
    private val ReadList = regex(
        "^(?:what(?:'s| is| are)|which things are|what things are)\\s+(?:(?:all|still|currently|even|actually)\\s+)*(?:on|in)\\s+$Owner(?:shopping|grocery)?\\s*list(?:\\s+(?:right now|now|today))?$|" +
            "^(?:read|read out|say)\\s+(?:(?:me|us|please|out)\\s+)*$Owner(?:shopping|grocery)\\s+list(?:\\s+(?:out|aloud|please))*$",
    )
    private val ToBuy = regex(
        "^what\\s+(?:do|should|must|have|else do)\\s+(?:i|we)\\s+(?:(?:still|all|even|actually|need to|have to|got to|gotta|really)\\s+)*" +
            "(?:need|buy|get|pick up|have to buy|have to get)(?:\\s+(?:to buy|to get|to pick up|from the (?:store|shop|supermarket)|at the (?:store|shop|supermarket)|today|tomorrow|still))*$|" +
            "^what\\s+(?:am i|are we)\\s+(?:supposed to|going to)\\s+(?:buy|get|pick up)$",
    )
    private val Need = regex("^(?:we|i)\\s+(?:need|require|want)\\s+(?:(?:to buy|to get|some|more|another|still|badly|urgently|really|also|again)\\s+)*(?<items>.+)$")
    private val OutOf = regex("^(?:we(?:'re| are| have run| ran|'ve run| have| are running)?|i(?:'m| am| ran|'ve run)?)\\s+(?:out of|low on|running low on|short of|run out of|ran out of|running out of)\\s+(?<items>.+)$")
    private val Empty = regex("^(?:the\\s+|our\\s+)?(?<items>.+?)\\s+(?:is|are|has|have)\\s+(?:all\\s+)?(?:gone|finished|empty|used up|run out|used|out|all gone|almost gone)$")
    private val Separator = regex("\\s*(?:,|\\band\\b|\\bplus\\b|\\bas well as\\b)\\s*")

    private val Leading = setOf(
        "a", "an", "the", "some", "more", "another", "our", "my", "your", "new", "fresh", "any", "of", "to", "need", "still", "also", "again",
    )
    private val Trailing = setOf("please", "too", "also", "as", "well", "again", "now", "today", "for", "me", "us", "thanks", "there", "it", "them")

    private val Questions = setOf(
        "what", "who", "how", "where", "when", "which", "why", "whether", "is", "are", "do", "does", "did", "have", "has", "can", "could", "should",
    )

    private val NeverItems = setOf("light", "timer", "minutes", "hours", "seconds", "percent", "music", "scene", "volume", "degrees")

    private val NotGroceries = setOf(
        "more", "less", "brighter", "dimmer", "warmer", "cooler", "help", "time", "peace", "quiet", "break", "heating", "recipe", "recipes",
        "idea", "ideas", "appointment", "dinner", "lunch", "breakfast", "vacation", "holiday", "it", "that", "you", "this", "here",
        "somebody", "someone", "nothing", "everything", "on", "off", "sleep", "rest", "money", "work", "energy", "patience",
    )
}
