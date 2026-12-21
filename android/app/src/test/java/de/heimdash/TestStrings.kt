package de.heimdash

import java.io.File
import java.util.Locale

/** Deutsche Texte für reine JVM-Tests: liest `res/values-de` und löst `R.string`-IDs per Reflection auf. */
object TestStrings {
    private val byId: Map<Int, String> by lazy {
        val names = R.string::class.java.fields.associate { it.getInt(null) to it.name }
        val dir = listOf(File("src/main/res/values-de"), File("app/src/main/res/values-de")).first { it.isDirectory }
        val texts = HashMap<String, String>()
        val entry = Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
        dir.listFiles { f -> f.name.endsWith(".xml") }!!.forEach { f ->
            entry.findAll(f.readText()).forEach { m -> texts[m.groupValues[1]] = unescape(m.groupValues[2]) }
        }
        names.mapNotNull { (id, name) -> texts[name]?.let { id to it } }.toMap()
    }

    private fun unescape(raw: String): String {
        var s = raw.trim()
        if (s.length >= 2 && s.startsWith("\"") && s.endsWith("\"")) s = s.substring(1, s.length - 1)
        return s.replace("\\'", "'").replace("\\\"", "\"").replace("\\n", "\n").replace("\\@", "@").replace("\\?", "?")
            .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
    }

    @JvmStatic
    fun get(id: Int, args: Array<Any?>): String {
        val text = byId[id] ?: error("Kein deutscher Text für Ressource $id")
        return if (args.isEmpty()) text else String.format(Locale.GERMAN, text, *args)
    }
}
