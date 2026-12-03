package de.heimdash.assistant.ai

import android.content.Context
import androidx.core.content.edit
import de.heimdash.data.SecretStore
import java.time.YearMonth

/**
 * Modelle, die HeimDash anbietet; feste Liste statt beliebiger IDs. Preise in US-Dollar pro
 * 1 Mio. Tokens laut Anbieter am 31.10.2026, nur für die Verbrauchsschätzung.
 */
enum class AiModel(val id: String, val label: String, val input: Double, val output: Double, val cacheRead: Double) {
    Haiku("claude-haiku-5-5", "Haiku 5.5 · schnell", 0.10, 0.50, 0.01),
    Sonnet("claude-sonnet-5-5", "Sonnet 5.5 · gründlicher", 2.00, 10.00, 0.20),
    Opus("claude-opus-5-5", "Opus 5.5 · am stärksten", 4.00, 20.00, 0.20),
    OpenAi("gpt-5.6-terra", "OpenAI · GPT-5.6 Terra", 2.00, 12.00, 0.20),
    /** Eigenes Modell über Ollama im Heimnetz; welches, steht in [AiPrefs.ollamaModel]. Kostet nichts. */
    Ollama("ollama", "Ollama · im Heimnetz", 0.0, 0.0, 0.0),
    ;

    val isOpenAi get() = id.startsWith("gpt-")
    val isLocal get() = this == Ollama

    /** Geschätzte Kosten; neu in den Cache geschriebene Tokens kosten 1,25 × Eingabe. */
    fun cost(usage: AiUsage): Double =
        (usage.input * input + usage.cacheWrite * input * 1.25 + usage.cacheRead * cacheRead + usage.output * output) / 1_000_000
}

/** Verbrauch im laufenden Monat, aus den echten Nutzungswerten der Antworten. */
data class AiMonth(val requests: Int, val cost: Double)

/** Einstellungen der KI. Der Schlüssel liegt verschlüsselt im [SecretStore], alles andere offen. */
object AiPrefs {
    private fun prefs(context: Context) = context.getSharedPreferences("ai", Context.MODE_PRIVATE)
    private fun secrets(context: Context) = SecretStore(context, "ai_secret", "heimdash_ai_key")

    /** Zugang vollständig: Schlüssel für die Cloud, Adresse und Modell für Ollama. */
    fun hasKey(context: Context) = when {
        model(context).isLocal -> !ollamaUrl(context).isNullOrBlank() && !ollamaModel(context).isNullOrBlank()
        model(context).isOpenAi -> !openAiKey(context).isNullOrBlank()
        else -> !key(context).isNullOrBlank()
    }

    /** Ollama im Heimnetz, etwa `http://192.168.1.20:11434`. */
    fun ollamaUrl(context: Context): String? = prefs(context).getString(KEY_OLLAMA_URL, null)
    fun ollamaModel(context: Context): String? = prefs(context).getString(KEY_OLLAMA_MODEL, null)
    fun setOllama(context: Context, url: String?, model: String?) = prefs(context).edit {
        putString(KEY_OLLAMA_URL, url)
        putString(KEY_OLLAMA_MODEL, model)
    }
    fun key(context: Context): String? = secrets(context).load(KEY_ANTHROPIC)
    fun setKey(context: Context, key: String?) {
        if (key == null) secrets(context).remove(KEY_ANTHROPIC) else secrets(context).save(key, KEY_ANTHROPIC)
    }

    /** OpenAI-Schlüssel für KI, Cloud-Erkennung und Stimme. */
    fun openAiKey(context: Context): String? = secrets(context).load(KEY_OPENAI)
    fun setOpenAiKey(context: Context, key: String?) {
        if (key == null) secrets(context).remove(KEY_OPENAI) else secrets(context).save(key, KEY_OPENAI)
    }

    /** Fragen an die KI; ohne Schlüssel ohnehin aus. */
    fun enabled(context: Context) = prefs(context).getBoolean(KEY_ENABLED, true)
    fun setEnabled(context: Context, on: Boolean) = prefs(context).edit { putBoolean(KEY_ENABLED, on) }

    fun model(context: Context): AiModel =
        prefs(context).getString(KEY_MODEL, null)?.let { id -> AiModel.entries.firstOrNull { it.id == id } } ?: AiModel.Haiku
    fun setModel(context: Context, model: AiModel) = prefs(context).edit { putString(KEY_MODEL, model.id) }

    fun webSearch(context: Context) = prefs(context).getBoolean("web_search", true)
    fun setWebSearch(context: Context, on: Boolean) = prefs(context).edit { putBoolean("web_search", on) }

    /** Eine Antwort zählen; beim Monatswechsel beginnt die Zählung neu. */
    fun record(context: Context, model: AiModel, usage: AiUsage) {
        val now = month(context)
        prefs(context).edit {
            putString(KEY_MONTH, YearMonth.now().toString())
            putInt(KEY_REQUESTS, now.requests + 1)
            putString(KEY_COST, (now.cost + model.cost(usage)).toString())
        }
    }

    fun month(context: Context): AiMonth {
        val p = prefs(context)
        if (p.getString(KEY_MONTH, null) != YearMonth.now().toString()) return AiMonth(0, 0.0)
        return AiMonth(p.getInt(KEY_REQUESTS, 0), p.getString(KEY_COST, null)?.toDoubleOrNull() ?: 0.0)
    }

    /** Anbieter nach den Einstellungen, oder `null`, wenn die KI aus ist oder der Schlüssel fehlt. */
    fun provider(context: Context): AiProvider? = if (enabled(context)) providerFor(context, model(context)) else null

    /** Anbieter für [model], auch wenn die KI im Alltag aus ist; `null` ohne Schlüssel. Für das Testlabor. */
    fun providerFor(context: Context, model: AiModel): AiProvider? {
        if (model.isLocal) {
            val url = ollamaUrl(context)?.takeIf { it.isNotBlank() } ?: return null
            val name = ollamaModel(context)?.takeIf { it.isNotBlank() } ?: return null
            val id = "ollama|$url|$name"
            cached?.let { (cachedId, provider) -> if (cachedId == id) return provider }
            return OllamaProvider(url, name).also(replace(id))
        }
        val key = (if (model.isOpenAi) openAiKey(context) else key(context))?.takeIf { it.isNotBlank() } ?: return null
        val id = "${model.id}|${key.hashCode()}"
        // Ein Client pro Schlüssel und Modell, damit Verbindungen wiederverwendet werden.
        cached?.let { (cachedId, provider) -> if (cachedId == id) return provider }
        return (if (model.isOpenAi) OpenAiProvider(key, model.id) else AnthropicProvider(key, model.id)).also(replace(id))
    }

    /** Merkt sich den neuen Anbieter und schließt den alten Anthropic-Client (eigener Thread-Pool und Verbindungen). */
    private fun replace(id: String): (AiProvider) -> Unit = { next ->
        val old = synchronized(this) { cached.also { cached = id to next } }?.second
        if (old !== next) (old as? AnthropicProvider)?.let { runCatching { it.close() } }
    }

    @Volatile private var cached: Pair<String, AiProvider>? = null

    private const val KEY_ANTHROPIC = "anthropic"
    private const val KEY_OLLAMA_URL = "ollama_url"
    private const val KEY_OLLAMA_MODEL = "ollama_model"
    private const val KEY_OPENAI = "openai"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_MODEL = "model"
    private const val KEY_MONTH = "month"
    private const val KEY_REQUESTS = "requests"
    private const val KEY_COST = "cost"
}
