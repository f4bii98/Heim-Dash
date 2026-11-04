package de.heimdash.data.recipes

import android.graphics.Bitmap
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/**
 * Liest ein Foto mit einer KI, die Bilder versteht: Kassenbons für den Vorrat, Kochbuchseiten als Rezept. Nutzt den
 * OpenAI-Schlüssel, sonst den von Anthropic. Ollama im Heimnetz kann das hier nicht. Das Foto geht nur für diese
 * eine Anfrage an den Anbieter und wird dort nicht gespeichert (`store: false`).
 */
class VisionReader(
    private val openAiKey: () -> String?,
    private val anthropicKey: () -> String?,
    private val anthropicModel: () -> String,
    private val openAiModel: String,
) {
    class Unavailable(message: String) : Exception(message)

    val available: Boolean get() = !openAiKey().isNullOrBlank() || !anthropicKey().isNullOrBlank()

    suspend fun read(photo: Bitmap, instruction: String): JSONObject = withContext(Dispatchers.IO) {
        val jpeg = ByteArrayOutputStream().also { scaled(photo).compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
        val data = Base64.encodeToString(jpeg, Base64.NO_WRAP)
        val text = openAiKey()?.takeIf { it.isNotBlank() }?.let { openAi(it, data, instruction) }
            ?: anthropicKey()?.takeIf { it.isNotBlank() }?.let { anthropic(it, data, instruction) }
            ?: throw Unavailable("Zum Lesen von Fotos braucht HeimDash einen OpenAI- oder Anthropic-Schlüssel")
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) throw Unavailable("Auf dem Foto war nichts Lesbares")
        JSONObject(text.substring(start, end + 1))
    }

    private fun openAi(key: String, data: String, instruction: String): String {
        val body = JSONObject().put("model", openAiModel).put("store", false).put("max_output_tokens", 6000)
            .put("reasoning", JSONObject().put("effort", "low"))
            .put("input", JSONArray().put(JSONObject().put("role", "user").put("content", JSONArray()
                .put(JSONObject().put("type", "input_text").put("text", instruction))
                .put(JSONObject().put("type", "input_image").put("image_url", "data:image/jpeg;base64,$data")))))
        val json = post("https://api.openai.com/v1/responses", body, mapOf("Authorization" to "Bearer $key"))
        val output = json.optJSONArray("output") ?: JSONArray()
        return buildString {
            for (i in 0 until output.length()) {
                val content = output.getJSONObject(i).optJSONArray("content") ?: continue
                for (j in 0 until content.length()) content.getJSONObject(j).takeIf { it.optString("type") == "output_text" }?.let { append(it.optString("text")) }
            }
        }
    }

    private fun anthropic(key: String, data: String, instruction: String): String {
        val body = JSONObject().put("model", anthropicModel()).put("max_tokens", 6000)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", JSONArray()
                .put(JSONObject().put("type", "image").put("source", JSONObject().put("type", "base64").put("media_type", "image/jpeg").put("data", data)))
                .put(JSONObject().put("type", "text").put("text", instruction)))))
        val json = post("https://api.anthropic.com/v1/messages", body, mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01"))
        val content = json.optJSONArray("content") ?: JSONArray()
        return (0 until content.length()).map { content.getJSONObject(it) }.filter { it.optString("type") == "text" }.joinToString("") { it.optString("text") }
    }

    private fun post(url: String, body: JSONObject, headers: Map<String, String>): JSONObject {
        val request = Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        return client.newCall(request).execute().use { r ->
            if (r.code == 401 || r.code == 403) throw Unavailable("Der KI-Schlüssel wurde abgelehnt")
            if (!r.isSuccessful) throw Unavailable("Die KI konnte das Foto gerade nicht lesen")
            JSONObject(r.body.string())
        }
    }

    private fun scaled(bitmap: Bitmap): Bitmap {
        val side = maxOf(bitmap.width, bitmap.height)
        if (side <= 1600) return bitmap
        val f = 1600f / side
        return Bitmap.createScaledBitmap(bitmap, (bitmap.width * f).toInt(), (bitmap.height * f).toInt(), true)
    }

    companion object {
        private val client = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).callTimeout(120, TimeUnit.SECONDS).build()

        val ReceiptPrompt = """
            Das Foto zeigt einen Kassenbon oder einen digitalen Bon aus einer Supermarkt-App. Lies alle gekauften Lebensmittel aus.
            Antworte nur mit JSON in dieser Form:
            {"store": "Name des Markts oder null", "date": "YYYY-MM-DD oder null", "items": [{"name": "verständlicher Name, z. B. Speisekartoffeln statt SPEISEKART.FESTK", "quantity": "z. B. 500 g, 2 Stück oder null", "category": "salad|vegetables|fruit|meat|fish|dairy|cheese|eggs|bread|frozen|staples|other|non_food", "shelf_days": geschätzte Haltbarkeit ab Kauf in Tagen bei üblicher Lagerung}]}
            Pfand, Tüten, Rabatte, Summen und Zahlungszeilen weglassen. Drogerie- und Haushaltsartikel als non_food. Mehrfach gekaufte Artikel einmal mit Menge. Nichts erfinden, was nicht auf dem Bon steht.
        """.trimIndent()

        val RecipePrompt = """
            Das Foto zeigt ein Rezept (Kochbuch, Zeitschrift, handschriftlich oder Bildschirm). Übertrage es vollständig ins Deutsche.
            Antworte nur mit JSON in dieser Form:
            {"title": "...", "summary": "ein Satz", "servings": Zahl, "difficulty": 1-3, "tags": ["..."],
             "ingredients": [{"name": "...", "amount": Zahl oder null, "unit": "g|ml|EL|TL|Stück|... oder null", "group": "z. B. Für die Soße oder null"}],
             "steps": [{"text": "ein Arbeitsschritt", "minutes": Zahl, "active": true wenn Hände nötig, false wenn es allein läuft (backen, köcheln, ruhen), "resource": "stove|oven|fridge oder null", "after": [Nummern der Schritte (ab 1), die vorher fertig sein müssen], "ingredients": [Nummern der Zutaten (ab 1)], "timer_minutes": Zahl oder null}]}
            Lange Schritte in einzelne Handgriffe aufteilen. Fehlende Zeiten sinnvoll schätzen. Nichts erfinden, was dem Rezept widerspricht.
        """.trimIndent()
    }
}
