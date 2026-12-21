package de.heimdash.assistant

import androidx.annotation.StringRes
import de.heimdash.AppLanguage

/** Sprachen der Sprachsteuerung. Alles andere als Deutsch läuft auf Englisch, wie die Ressourcen auch. */
enum class Lang(val code: String) {
    De("de"),
    En("en"),
    ;

    companion object {
        fun of(code: String?): Lang = if (code == "de") De else En
    }
}

/**
 * Sprache für Erkennung, Befehle, KI und Antworten. Folgt der App-Sprache ([AppLanguage]); der Austausch geschieht
 * an dieser einen Stelle, [provider] ist die Naht für Tests.
 */
object AssistantLanguage {
    @Volatile var provider: () -> Lang = { Lang.of(AppLanguage.current()) }

    fun current(): Lang = provider()
}

/**
 * Antworttexte und Beschreibungen aus `strings_assistant.xml` (`values/` Englisch, `values-de/` Deutsch). Die
 * Auflösung ist austauschbar, damit Unit-Tests ohne Android dieselben XML-Dateien lesen können.
 */
object AssistantText {
    @Volatile var resolver: (Int, Array<out Any>) -> String = { id, args -> AppLanguage.string(id, *args) }

    fun get(@StringRes id: Int, vararg args: Any): String = resolver(id, args)
}

/** Kurzform für [AssistantText.get]. */
fun tx(@StringRes id: Int, vararg args: Any): String = AssistantText.get(id, *args)

/** Text je nach Sprache; für Beschreibungen, die nur die KI liest (Werkzeuge) und für kurze Wortpaare im Code. */
fun pick(de: String, en: String): String = if (AssistantLanguage.current() == Lang.De) de else en
