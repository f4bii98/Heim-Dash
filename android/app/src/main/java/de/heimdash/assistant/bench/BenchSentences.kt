package de.heimdash.assistant.bench

/**
 * Ein Testsatz zum Vorlesen. [text] ist zugleich der erwartete Text für die Wortfehler; [tools] sind die Werkzeuge,
 * von denen mindestens eines aufgerufen werden sollte (leer: keines). Lokal ausgeführte Befehle zählen mit ihrem
 * Werkzeugnamen ([toolName]), eine Rückfrage als [Clarify].
 */
data class BenchSentence(val id: String, val text: String, val tools: Set<String>, val hint: String)

/**
 * Feste Testsätze aus dem Alltag in dieser Wohnung: Räume und Lampen wie in Home Assistant, dazu Timer, Wecker,
 * Wetter, Musik, Kalender, eine Rückfrage, schwierige Namen und Zahlen. Die IDs bleiben stabil, damit sich
 * Logs verschiedener Tage vergleichen lassen; neue Sätze bekommen neue IDs.
 */
object BenchSentences {
    const val Clarify = "rückfrage"

    val All = listOf(
        BenchSentence("licht-kueche", "Mach das Licht in der Küche an.", setOf("set_lights"), "Einfacher Befehl, lokal"),
        BenchSentence("pilzlampe-aus", "Schalte die Pilzlampe im Wohnzimmer aus.", setOf("set_lights"), "Gerätename"),
        BenchSentence("schlafzimmer-30", "Dimm das Schlafzimmer auf dreißig Prozent.", setOf("set_lights"), "Zahl"),
        BenchSentence("zwei-lampen", "Mach die Mondlampe und die Stehlampe Papier an.", setOf("set_lights"), "Zwei Ziele, geht an die KI"),
        BenchSentence("led-orange", "Stell den LED-Strip am Fernseher auf ein warmes Orange.", setOf("set_lights"), "Farbe, englisches Wort"),
        BenchSentence("esszimmer-gemuetlich", "Mach es im Esszimmer gemütlich.", setOf("set_lights", "activate_scene"), "Freier Wunsch"),
        BenchSentence("treppenhaus-aus", "Schalte im Flur Übergang Treppenhaus das Licht aus.", setOf("set_lights"), "Langer Raumname"),
        BenchSentence("vicky-lampe", "Ist Vickys Schreibtischlampe noch an?", setOf("get_home"), "Name mit Genitiv, Zustand"),
        BenchSentence("licht-hier", "Mach das Licht an.", setOf("set_lights", Clarify), "Ohne Raum: Raum des Tablets oder Rückfrage"),
        BenchSentence("timer-nudeln", "Stell einen Timer auf zwölf Minuten für die Nudeln.", setOf("timer"), "Timer mit Namen"),
        BenchSentence("timer-rest", "Wie lange läuft der Nudeltimer noch?", setOf("timer"), "Nach dem Timer-Satz vorlesen"),
        BenchSentence("wecker", "Weck mich morgen um sechs Uhr fünfundvierzig.", setOf("schedule"), "Uhrzeit"),
        BenchSentence("erinnerung", "Erinnere mich in einer Viertelstunde an die Wäsche.", setOf("schedule"), "Relative Zeit"),
        BenchSentence("wetter-morgen", "Wie wird das Wetter morgen Nachmittag?", setOf("get_weather"), "Wetter hier"),
        BenchSentence("regen-hamburg", "Brauche ich heute in Hamburg einen Regenschirm?", setOf("get_weather"), "Ort genannt"),
        BenchSentence("musik-groenemeyer", "Spiel Musik von Herbert Grönemeyer.", setOf("music"), "Künstlername mit Umlaut"),
        BenchSentence("musik-leiser", "Mach die Musik ein bisschen leiser.", setOf("music"), "Lautstärke relativ"),
        BenchSentence("kalender-heute", "Was steht heute in meinem Kalender?", setOf("calendar"), "Kalender lesen"),
        BenchSentence("zahnarzt", "Trag mir für Donnerstag um achtzehn Uhr dreißig einen Zahnarzttermin ein.", setOf("calendar"), "Termin anlegen, langes Kompositum"),
        BenchSentence("rechnen", "Wie viel sind siebzehn Prozent von zweihundertvierzig Euro?", emptySet(), "Reine Wissensfrage, kein Werkzeug"),
    )
}
