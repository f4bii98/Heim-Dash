package de.heimdash.assistant

import de.heimdash.assistant.intent.Command
import org.json.JSONObject

/**
 * Apps, die zum Thema einer Antwort dezent hinter der Sprachblase aufgehen: Wetter bei „Wie wird das Wetter?“,
 * Timer bei „Timer 5 Minuten“. Schließt sich die Blase, sieht man die App; die Karte in der Blase holt sie nach vorn.
 * [key] ist der Schlüssel, unter dem die Oberfläche die App kennt.
 */
enum class AnswerApp(val key: String, val label: String) {
    Weather("weather", "Wetter"),
    Calendar("calendar", "Kalender"),
    Timer("timer", "Timer"),
    Music("music", "Musik"),
    Recipes("recipes", "Rezepte"),
    Shopping("shopping", "Einkaufsliste");

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key }
    }
}

/**
 * Welche App zu einem Befehl oder Werkzeug passt. Reine Schaltbefehle (Licht, Rollläden, Heizung, Saugen, Pause,
 * lauter) öffnen nichts: Das Gerät zeigt selbst, dass es geklappt hat, und die Blase geht schnell zu.
 */
object AnswerApps {
    /** Lokal ausgeführter Befehl aus dem Schnellpfad. */
    fun forCommand(command: Command): AnswerApp? = when (command) {
        is Command.StartTimer, is Command.QueryTimer -> AnswerApp.Timer
        is Command.QueryWeather -> AnswerApp.Weather
        else -> null
    }

    /**
     * Werkzeug der KI nach erfolgreicher Ausführung. Rezepte regeln das selbst (`recipe_show` legt das Rezept hinter
     * die Antwort, Moodboard und Kochmodus kommen nach vorn) und stehen deshalb nicht hier.
     */
    fun forTool(name: String, input: JSONObject): AnswerApp? = when (name) {
        // Auch für einen anderen Ort: Die Wetter-App zeigt dann diesen Ort.
        "get_weather" -> AnswerApp.Weather
        "timer" -> if (input.optString("action") in setOf("start", "status")) AnswerApp.Timer else null
        // Wecker und Erinnerungen stehen in der Timer-App.
        "schedule" -> if (input.optString("action") in setOf("create", "list")) AnswerApp.Timer else null
        "music" -> if (input.optString("action") in setOf("play", "status")) AnswerApp.Music else null
        "calendar" -> if (input.optString("action") in setOf("read", "create")) AnswerApp.Calendar else null
        "shopping_list" -> AnswerApp.Shopping
        else -> null
    }
}
