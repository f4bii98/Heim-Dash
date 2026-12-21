package de.heimdash

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Sprache der App: Automatisch (folgt dem Tablet), Deutsch oder English. Die Wahl liegt in den SharedPreferences
 * „language“ und gilt für die ganze App, nicht nur für die Oberfläche.
 *
 * Benutzung:
 * - [locale] / [current] sagen, welche Sprache gerade gilt (`"de"` oder `"en"`). Für Sprachausgabe (TTS), Spracherkennung (STT),
 *   Intent-Muster und KI-Prompts hier nachsehen, nicht in `Locale.getDefault()` und nicht im Systemwert.
 * - [wrap] in `attachBaseContext` jeder Activity und jedes Services, der Texte erzeugt (z. B. Benachrichtigungen).
 *   Die Application-Klasse ([HeimDashApplication]) tut es für alle Aufrufer von [string] und [plural].
 * - [string] / [plural] holen Texte außerhalb von Compose (Daten, Dienste), in Compose `stringResource`.
 * - [setChoice] speichert die Wahl, stellt Locale und App-Kontext um. Der Aufrufer startet danach die Activity mit `recreate()` neu.
 *
 * Texte liegen in `res/values/` (English, Standard) und `res/values-de/` (Deutsch) unter denselben Namen.
 */
object AppLanguage {
    enum class Choice(val tag: String?) { Auto(null), German("de"), English("en") }

    private const val Prefs = "language"
    private const val Key = "choice"

    @Volatile private var appContext: Context? = null
    @Volatile private var resolved: Locale = Locale.GERMAN

    /** Die gerade geltende Sprache; kann sich nach [setChoice] ändern. Nicht zwischenspeichern. */
    val locale: Locale get() = resolved

    /** Sprachcode der geltenden Sprache: `"de"` oder `"en"`. */
    fun current(): String = resolved.language

    val isGerman: Boolean get() = resolved.language == "de"

    fun choice(context: Context): Choice {
        val saved = context.getSharedPreferences(Prefs, Context.MODE_PRIVATE).getString(Key, null)
        return Choice.entries.firstOrNull { it.name == saved } ?: Choice.Auto
    }

    /** Speichert die Wahl und stellt die App-weite Sprache um. Danach die Activity mit `recreate()` neu aufbauen. */
    fun setChoice(context: Context, choice: Choice) {
        context.getSharedPreferences(Prefs, Context.MODE_PRIVATE).edit().putString(Key, choice.name).apply()
        apply(context.applicationContext ?: context)
    }

    private fun resolve(base: Context): Locale {
        val tag = choice(base).tag
        if (tag != null) return Locale.forLanguageTag(tag)
        val system = android.content.res.Resources.getSystem().configuration.locales.get(0)
        return if (system.language == "de") Locale.GERMAN else Locale.ENGLISH
    }

    private fun apply(base: Context) {
        resolved = resolve(base)
        Locale.setDefault(resolved)
        appContext = localized(base.applicationContext ?: base)
    }

    private fun localized(base: Context): Context {
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(resolved))
        return base.createConfigurationContext(config)
    }

    /** Kontext mit der gewählten Sprache für `attachBaseContext`. */
    fun wrap(base: Context): Context {
        resolved = resolve(base)
        Locale.setDefault(resolved)
        return localized(base)
    }

    /** Einmal früh beim Start (Application). */
    fun init(app: Context) {
        apply(app)
    }

    /**
     * Datumsformat in der gewählten Sprache. Deutsche Muster („d. MMMM“) passen nicht zum Englischen, daher je ein Muster.
     * Nicht in einem `val` ablegen, das über einen Sprachwechsel hinweg lebt: als `get()` schreiben.
     */
    fun formatter(patternDe: String, patternEn: String = patternDe): DateTimeFormatter =
        DateTimeFormatter.ofPattern(if (isGerman) patternDe else patternEn, resolved)

    /** Ein Text außerhalb von Compose, in der gewählten Sprache. */
    fun string(@StringRes id: Int, vararg args: Any?): String {
        val ctx = appContext ?: return unitTestString(id, args)
        return if (args.isEmpty()) ctx.getString(id) else ctx.getString(id, *args)
    }

    /**
     * Reine JVM-Tests haben keine Application. Dort liefert die Testklasse `de.heimdash.TestStrings` (nur im
     * Test-Quellsatz vorhanden) die deutschen Texte aus `res/values-de`. In der App gibt es sie nicht.
     */
    private fun unitTestString(id: Int, args: Array<out Any?>): String = try {
        val helper = Class.forName("de.heimdash.TestStrings").getField("INSTANCE").get(null)
        helper.javaClass.getMethod("get", Int::class.javaPrimitiveType, Array<Any?>::class.java)
            .invoke(helper, id, args.toList().toTypedArray()) as String
    } catch (e: ReflectiveOperationException) {
        throw IllegalStateException("AppLanguage.init fehlt", e)
    }

    /** Ein Plural außerhalb von Compose. */
    fun plural(@PluralsRes id: Int, count: Int, vararg args: Any?): String {
        val ctx = checkNotNull(appContext) { "AppLanguage.init fehlt" }
        return ctx.resources.getQuantityString(id, count, *args)
    }
}

/** Kurzform für [AppLanguage.string] in Daten- und Dienstcode ohne Context. */
fun tr(@StringRes id: Int, vararg args: Any?): String = AppLanguage.string(id, *args)
