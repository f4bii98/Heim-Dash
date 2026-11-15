package de.heimdash.data

/**
 * Passendes Emoji zu einem Timernamen, nur für die Anzeige (nie für Sprachausgabe).
 * Gesucht wird nach Wortanfängen im kleingeschriebenen Namen, die erste passende Regel gewinnt.
 * Spezifische Begriffe stehen deshalb vor allgemeinen („Pizza“ vor „Ofen“, „Eier“ vor „Kochen“).
 */
object TimerEmoji {

    private val Rules: List<Pair<String, List<String>>> = listOf(
        "🍕" to listOf("pizza"),
        "🍝" to listOf("nudel", "spaghetti", "pasta", "lasagne", "gnocchi", "tortellini", "ravioli"),
        "🥚" to listOf("ei", "eier", "frühstücksei"),
        "🍚" to listOf("reis", "risotto"),
        "🥔" to listOf("kartoffel", "pommes", "fritten", "gratin"),
        "🍲" to listOf("suppe", "eintopf", "brühe", "curry", "chili", "linsen"),
        "🥩" to listOf("steak", "fleisch", "braten", "schnitzel"),
        "🍗" to listOf("hähnchen", "huhn", "chicken", "hühnchen"),
        "🐟" to listOf("fisch", "lachs"),
        "🍔" to listOf("burger"),
        "🥦" to listOf("gemüse", "brokkoli", "blumenkohl"),
        "🧅" to listOf("zwiebel"),
        "🎂" to listOf("kuchen", "torte"),
        "🧁" to listOf("muffin", "cupcake"),
        "🍪" to listOf("keks", "plätzchen", "cookie"),
        "🍞" to listOf("brot", "brötchen", "toast", "teig"),
        "🥞" to listOf("pfannkuchen", "pancake", "crêpe", "crepe"),
        "🧇" to listOf("waffel"),
        "🍳" to listOf("pfanne", "anbrat", "spiegelei", "rührei"),
        "🍵" to listOf("tee"),
        "☕" to listOf("kaffee", "espresso"),
        "🧊" to listOf("gefrier", "tiefkühl", "eis", "frost"),
        "❄️" to listOf("kühl", "kalt"),
        "🔥" to listOf("ofen", "back", "grill", "vorheiz", "auflauf", "herd"),
        "💧" to listOf("wasser", "gießen", "blumen"),
        "🧺" to listOf("wäsche", "waschmaschine", "trockner"),
        "🍽️" to listOf("spülmaschine", "geschirr", "abendessen", "mittagessen"),
        "🧹" to listOf("putzen", "staubsaug", "aufräumen"),
        "😴" to listOf("schlaf", "nickerchen", "mittagsschlaf", "power nap"),
        "🧘" to listOf("meditation", "meditier", "yoga", "atem"),
        "🏋️" to listOf("training", "workout", "sport", "plank", "liegestütz"),
        "🏃" to listOf("laufen", "joggen"),
        "📚" to listOf("lernen", "hausaufgabe", "lesen", "schule"),
        "🦷" to listOf("zähne", "zahn"),
        "💊" to listOf("tablette", "medikament"),
        "🎮" to listOf("zocken", "spielen", "konsole", "fernsehen", "tv", "medienzeit", "bildschirm"),
        "🚗" to listOf("auto", "park", "parkuhr"),
        "📞" to listOf("anruf", "anrufen", "telefon", "meeting"),
        "🍅" to listOf("pomodoro", "fokus", "arbeit"),
        "🐶" to listOf("hund", "gassi"),
        "🐱" to listOf("katze"),
        "👶" to listOf("baby", "fläschchen", "stillen"),
        "🛁" to listOf("bad", "baden", "dusche", "duschen"),
    )

    private val StartsWithEmoji = Regex("^[\\p{So}\\p{Cs}]")

    /** Emoji für den Namen oder `null`, wenn nichts passt oder der Name selbst schon mit einem Emoji beginnt. */
    fun of(name: String?): String? {
        val n = name?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        if (StartsWithEmoji.containsMatchIn(n)) return null
        val words = n.split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
        return Rules.firstOrNull { (_, keys) -> keys.any { key -> matches(key, n, words) } }?.first
    }

    /** „🍝 Nudeln“, sonst der Name unverändert. */
    fun label(name: String): String = of(name)?.let { "$it $name" } ?: name

    // Kurze Schlüssel (≤ 3 Zeichen wie „ei“, „tee“, „tv“) nur als ganzes Wort, sonst trifft „ei“ jedes „Reis“.
    // Längere als Wortanfang oder Wortteil in Komposita („Nudelwasser“, „Pizzaofen“).
    private fun matches(key: String, n: String, words: List<String>): Boolean = when {
        ' ' in key -> key in n
        key.length <= 3 -> words.any { it == key || (key == "ei" && it == "eier") }
        else -> words.any { it.startsWith(key) } || (key.length >= 5 && key in n)
    }
}
