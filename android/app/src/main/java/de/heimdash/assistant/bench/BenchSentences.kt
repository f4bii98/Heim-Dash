package de.heimdash.assistant.bench

/**
 * Ein Testtext zum Vorlesen. [text] ist zugleich der erwartete Text für die Wortfehler; [tools] sind die Werkzeuge,
 * von denen mindestens eines aufgerufen werden sollte (leer: keines oder nicht geprüft). Lokal ausgeführte Befehle
 * zählen mit ihrem Werkzeugnamen ([toolName]), eine Rückfrage als [Clarify].
 */
data class BenchSentence(val id: String, val text: String, val tools: Set<String>, val hint: String)

/**
 * Feste Lesetexte für den Erkennungstest: je zwei, drei Sätze aus dem Alltag in dieser Wohnung, flüssig am Stück zu
 * lesen (unter einer Sekunde Pause, sonst endet die Aufnahme). Räume und Lampen wie in Home Assistant, dazu Timer,
 * Uhrzeiten, Wetter, Musik, Kalender, schwierige Namen und Zahlen. Die IDs bleiben stabil, damit sich Logs
 * verschiedener Tage vergleichen lassen; neue Texte bekommen neue IDs.
 */
object BenchSentences {
    const val Clarify = "rückfrage"

    val All = listOf(
        BenchSentence(
            "lang-kueche",
            "Mach bitte das Licht in der Küche an, dimm die Pilzlampe im Wohnzimmer auf dreißig Prozent und schalte die Stehlampe Papier aus.",
            emptySet(), "Licht, mehrere Räume",
        ),
        BenchSentence(
            "lang-abend",
            "Es ist schon spät, mach es im Esszimmer gemütlich, stell den LED-Strip am Fernseher auf ein warmes Orange und lass die Mondlampe noch eine Weile an.",
            emptySet(), "Stimmung und Farben",
        ),
        BenchSentence(
            "lang-flur",
            "Schalte im Flur Übergang Treppenhaus das Licht aus, aber lass das Licht im Flur Eingang an, und sag mir, ob Vickys Schreibtischlampe noch brennt.",
            emptySet(), "Lange Raumnamen",
        ),
        BenchSentence(
            "lang-timer",
            "Stell einen Timer auf zwölf Minuten für die Nudeln und einen zweiten auf fünfundvierzig Minuten für den Kuchen im Ofen, und erinnere mich in einer Viertelstunde an die Wäsche.",
            emptySet(), "Zahlen und Timer",
        ),
        BenchSentence(
            "lang-wecker",
            "Weck mich morgen um sechs Uhr fünfundvierzig, am Samstag erst um halb neun, und schalte dann im Schlafzimmer langsam das Deckenlicht ein.",
            emptySet(), "Uhrzeiten",
        ),
        BenchSentence(
            "lang-wetter",
            "Wie wird das Wetter morgen Nachmittag in Freiburg, brauche ich einen Regenschirm, und wird es am Wochenende wärmer als zwölf Grad?",
            emptySet(), "Ortsname, Temperaturen",
        ),
        BenchSentence(
            "lang-musik",
            "Spiel Musik von Herbert Grönemeyer in der Küche, mach sie ein bisschen leiser als vorhin, und danach bitte etwas von den Fäaschtbänklern.",
            emptySet(), "Künstlernamen",
        ),
        BenchSentence(
            "lang-kalender",
            "Was steht heute in meinem Kalender, habe ich am Donnerstag um achtzehn Uhr dreißig noch Zeit, und trag mir dann dort einen Zahnarzttermin ein.",
            emptySet(), "Kalender, Uhrzeit",
        ),
        BenchSentence(
            "lang-rechnen",
            "Wie viel sind siebzehn Prozent von zweihundertvierzig Euro, und wie lange brauche ich mit dem Fahrrad für dreiundzwanzig Kilometer?",
            emptySet(), "Große Zahlen",
        ),
        BenchSentence(
            "lang-frei",
            "Ich komme heute etwas später nach Hause, also lass die Heizung im Bad noch eine Stunde aus und mach das Licht im Büro erst an, wenn ich da bin.",
            emptySet(), "Freier, langer Satz",
        ),
    )
}
