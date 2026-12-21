package de.heimdash.assistant

import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Stellt die Sprache der Sprachsteuerung für einen Test ein und löst Texte aus den echten
 * `strings_assistant.xml` auf (ohne Android). Standard ist Deutsch, damit die bestehenden Tests
 * unverändert dieselben Sätze prüfen wie vorher.
 */
class AssistantLanguageRule(private val lang: Lang = Lang.De) : TestWatcher() {
    private var oldProvider: (() -> Lang)? = null
    private var oldResolver: ((Int, Array<out Any>) -> String)? = null

    override fun starting(description: Description) {
        oldProvider = AssistantLanguage.provider
        oldResolver = AssistantText.resolver
        AssistantLanguage.provider = { lang }
        AssistantText.resolver = { id, args -> Strings.of(lang, id, args) }
    }

    override fun finished(description: Description) {
        oldProvider?.let { AssistantLanguage.provider = it }
        oldResolver?.let { AssistantText.resolver = it }
    }

    private object Strings {
        private val names: Map<Int, String> by lazy {
            Class.forName("de.heimdash.R\$string").fields
                .filter { it.type == Int::class.javaPrimitiveType }
                .associate { it.getInt(null) to it.name }
        }
        private val tables = HashMap<Lang, Map<String, String>>()

        private fun table(lang: Lang): Map<String, String> = tables.getOrPut(lang) {
            val base = res("values")
            if (lang == Lang.De) base + res("values-de") else base
        }

        private fun res(dir: String): Map<String, String> {
            val file = listOf("../src/main/res", "src/main/res", "app/src/main/res")
                .map { File(it, "$dir/strings_assistant.xml") }
                .firstOrNull { it.exists() } ?: error("strings_assistant.xml nicht gefunden ($dir)")
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            val nodes = doc.getElementsByTagName("string")
            return (0 until nodes.length).associate { i ->
                val node = nodes.item(i)
                node.attributes.getNamedItem("name").nodeValue to unescape(node.textContent)
            }
        }

        private fun unescape(raw: String): String {
            var text = raw.trim()
            if (text.length >= 2 && text.startsWith("\"") && text.endsWith("\"")) text = text.substring(1, text.length - 1)
            return text.replace("\\'", "'").replace("\\\"", "\"").replace("\\n", "\n").replace("\\@", "@").replace("\\?", "?")
        }

        fun of(lang: Lang, id: Int, args: Array<out Any>): String {
            val name = names[id] ?: error("Unbekannte Ressource $id")
            val text = table(lang)[name] ?: error("Text $name fehlt in strings_assistant.xml ($lang)")
            return if (args.isEmpty()) text else String.format(java.util.Locale.ROOT, text, *args)
        }
    }
}
