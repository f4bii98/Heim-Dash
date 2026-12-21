package de.heimdash.assistant.intent

import de.heimdash.assistant.AssistantLanguage
import de.heimdash.assistant.Lang

/**
 * Alles, was an der Sprache eines Befehls hängt: Wörter aufbereiten, Sätze verstehen, Wortlisten für die Zielsuche.
 * Jede Sprache hat ihre eigene Regelklasse ([GermanCommands], [EnglishCommands]); die gemeinsamen [Intent]s und der
 * [EntityResolver] bleiben sprachfrei. Gewählt wird nach der App-Sprache ([CommandLanguages.current]).
 */
interface CommandLanguage {
    val lang: Lang

    /** Für Namen von Räumen, Geräten und Szenen: vereinheitlichen, nichts weglassen. */
    fun name(text: String): List<String>

    /** Für gesprochene Befehle: zusätzlich Füllwörter entfernen. */
    fun command(text: String): List<String>

    /** Lokal verstandener Satz (Wörter aus [command]) oder `null`. */
    fun parse(words: List<String>): Intent?

    /** „Stopp“, „danke“, „nothing“: Blase schließen. Erwartet Wörter aus [name]. */
    fun dismissal(words: List<String>): Intent?

    /** Wörter, die nach mehr klingen, als der lokale Parser sicher kann (mehrere Ziele, mehrere Schritte). */
    val complexWords: Set<String>

    /** Klingt nach Wecker, Musik, Kalender, Rezepten oder Einkaufsliste: das gehört den erweiterten Werkzeugen der KI. */
    fun needsExtendedTools(text: String): Boolean

    fun shoppingItems(text: String): List<String>?
    fun shoppingQuery(text: String): ShoppingCommands.Query?
    fun intercom(transcript: String, rooms: List<Catalog.Room>): IntercomCommand.Request?

    // Wortlisten für den EntityResolver (Wörter wie aus [name]).
    /** Wort für „Licht“ nach der Aufbereitung. */
    val lightWord: String
    /** „hier“: im Raum des Tablets. */
    val hereWord: String
    val everywhere: Set<String>
    val ignored: Set<String>
    val coverTypeWords: Set<String>
    val vacuumNameWords: Set<String>
    val vacuumNicknames: Set<String>
    val wholeHome: Set<String>
    /** Anfang des Wortes „Markise“ bzw. „awning“ für die Beschattungsart. */
    val awningStem: String
    val roomSynonyms: Map<String, List<String>>
    fun isCoverWord(word: String): Boolean
}

object CommandLanguages {
    fun of(lang: Lang): CommandLanguage = when (lang) {
        Lang.De -> GermanCommands
        Lang.En -> EnglishCommands
    }

    fun current(): CommandLanguage = of(AssistantLanguage.current())
}

/** Die deutschen Regeln: [Normalizer], [IntentParser], [QuickParser], [ShoppingCommands], [IntercomCommand]. */
object GermanCommands : CommandLanguage {
    override val lang = Lang.De
    override fun name(text: String) = Normalizer.name(text)
    override fun command(text: String) = Normalizer.command(text)
    override fun parse(words: List<String>) = IntentParser.parse(words)
    override fun dismissal(words: List<String>) = QuickParser.dismissal(words)
    override val complexWords = setOf(
        "und", "sowie", "sowohl", "beide", "beiden", "beides", "ausser", "ausserdem", "dann", "danach", "anschliessend",
        "farben", "bunt",
    )
    override fun needsExtendedTools(text: String): Boolean = Normalizer.name(text).any { word ->
        word in setOf("wecker", "weck", "wecke", "wecken", "musik", "lautstaerke", "lauter", "leiser", "kalender", "termin", "termine", "heizung", "heizen", "thermostat") ||
            word.startsWith("erinner") || word.startsWith("rolllad") || word.startsWith("rolla") || word.startsWith("jalous") ||
            // Rezepte: „Koch was in 20 Minuten“ ist kein Timer.
            word.startsWith("rezept") || word.startsWith("koch") || word in setOf("essen", "gericht", "gerichte", "abendessen", "mittagessen", "vorrat", "zutaten", "moodboard") ||
            // Einkaufsliste lesen, abhaken, streichen: nicht als Licht- oder Szenenbefehl deuten.
            word.startsWith("einkauf") || word in setOf("liste", "abhaken", "hak", "hake", "streich", "streiche")
    }

    override fun shoppingItems(text: String) = ShoppingCommands.parse(text)
    override fun shoppingQuery(text: String) = ShoppingCommands.query(text)
    override fun intercom(transcript: String, rooms: List<Catalog.Room>) = IntercomCommand.parse(transcript, rooms)

    override val lightWord = "licht"
    override val hereWord = "hier"
    override val everywhere = setOf("alle", "allen", "alles", "ueberall", "saemtliche", "haus", "wohnung")
    override val ignored = setOf(
        "im", "in", "ins", "auf", "am", "von", "vom", "zu", "zum", "zur", "fuer", "bei", "beim", "mit",
        "ein", "eine", "einen", "einer", "einem", "alle", "allen", "alles", "saemtliche", "ueberall", "hier",
        "ganz", "ganze", "ganzen", "ganzes", "etwas", "bisschen", "wenig", "noch", "wieder", "komplett", "haus", "wohnung",
        "helligkeit", "dimmen", "prozent", "es", "farbe",
    )
    override val coverTypeWords = setOf(
        "rollladen", "rolladen", "rolllaeden", "rollaeden", "rollo", "rollos", "jalousie", "jalousien", "markise", "markisen",
        "beschattung", "raffstore",
    )
    override val vacuumNameWords = setOf("saugroboter", "staubsauger", "sauger", "roboter", "robot", "vacuum")
    override val vacuumNicknames get() = IntentParser.VacuumNicknames
    override val wholeHome = setOf("ganze", "ganzen", "wohnung", "haus", "ueberall", "alles", "alle", "raeume", "komplett", "einmal", "durch")
    override val awningStem = "markise"
    override val roomSynonyms: Map<String, List<String>> = synonyms(
        listOf("bad", "badezimmer", "badzimmer"),
        listOf("klo", "toilette", "wc", "gaesteklo", "gaeste wc"),
        listOf("waschkammer", "waschraum", "waschkueche", "hauswirtschaftsraum"),
        listOf("buero", "arbeitszimmer"),
        listOf("wohnzimmer", "stube"),
        listOf("flur", "diele", "gang"),
        listOf("eingang", "eingangsbereich", "windfang"),
        listOf("esszimmer", "essbereich"),
        listOf("schlafzimmer", "schlafraum"),
        listOf("kinderzimmer", "kinder zimmer"),
    )
    override fun isCoverWord(word: String) = QuickParser.isCoverWord(word)
}

/** Die englischen Regeln: [EnNormalizer], [EnIntentParser], [EnQuickParser], [EnShoppingCommands], [EnIntercomCommand]. */
object EnglishCommands : CommandLanguage {
    override val lang = Lang.En
    override fun name(text: String) = EnNormalizer.name(text)
    override fun command(text: String) = EnNormalizer.command(text)
    override fun parse(words: List<String>) = EnIntentParser.parse(words)
    override fun dismissal(words: List<String>) = EnQuickParser.dismissal(words)
    override val complexWords = setOf("and", "both", "also", "except", "then", "afterwards", "after", "colors", "colours", "colorful", "rainbow")
    override fun needsExtendedTools(text: String): Boolean = EnNormalizer.name(text).any { word ->
        word in setOf(
            "alarm", "alarms", "wake", "music", "volume", "louder", "quieter", "calendar", "appointment", "appointments", "meeting",
            "meetings", "event", "events", "remind", "reminder", "reminders", "heating", "thermostat", "radiator", "recipe", "recipes",
            "cook", "cooking", "dinner", "lunch", "breakfast", "pantry", "ingredients", "moodboard", "shopping", "grocery", "groceries",
            "list", "tick", "strike", "checkoff",
        ) || word.startsWith("remind")
    }

    override fun shoppingItems(text: String) = EnShoppingCommands.parse(text)
    override fun shoppingQuery(text: String) = EnShoppingCommands.query(text)
    override fun intercom(transcript: String, rooms: List<Catalog.Room>) = EnIntercomCommand.parse(transcript, rooms)

    override val lightWord = "light"
    override val hereWord = "here"
    override val everywhere = setOf("all", "every", "everywhere", "house", "home", "whole", "entire", "everything")
    override val ignored = setOf(
        "in", "on", "at", "to", "of", "the", "a", "an", "with", "for", "from", "by", "all", "every", "everywhere", "here", "whole", "entire",
        "house", "home", "some", "bit", "little", "again", "completely", "fully", "brightness", "dim", "percent", "it", "color", "colour",
        "up", "down", "room",
    )
    override val coverTypeWords = setOf("blinds", "shutters", "curtains", "awning", "awnings", "roller", "jalousie", "jalousies")
    override val vacuumNameWords = setOf("vacuum", "robot", "cleaner", "robovac", "roomba")
    override val vacuumNicknames get() = EnIntentParser.VacuumNicknames
    override val wholeHome = setOf("whole", "entire", "house", "home", "apartment", "flat", "everywhere", "all", "everything", "rooms", "complete")
    override val awningStem = "awning"
    override val roomSynonyms: Map<String, List<String>> = synonyms(
        listOf("bathroom", "bath", "restroom"),
        listOf("toilet", "wc", "loo", "washroom", "guesttoilet", "guestwc"),
        listOf("laundry", "laundryroom", "utilityroom", "utility"),
        listOf("office", "study", "workroom"),
        listOf("livingroom", "lounge", "sittingroom", "livingspace"),
        listOf("hallway", "hall", "corridor"),
        listOf("entrance", "entryway", "foyer", "entry"),
        listOf("diningroom", "diningarea"),
        listOf("bedroom", "masterbedroom"),
        listOf("kidsroom", "childrensroom", "nursery", "kidroom"),
    )
    override fun isCoverWord(word: String) = EnQuickParser.isCoverWord(word)
}

/** Gleichnamige Räume in beide Richtungen; Schlüssel ohne Leerzeichen, wie [EntityResolver] sie vergleicht. */
private fun synonyms(vararg groups: List<String>): Map<String, List<String>> =
    groups.toList().flatMap { group -> group.map { it.replace(" ", "") }.let { g -> g.map { k -> k to (g - k) } } }.toMap()
