package de.heimdash.data.music

import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Dienstunabhängige Werte für die Musik-Oberfläche. Keine Konto-Cookies oder signierten Stream-URLs in den Modellen. */
data class MusicEntry(val id: String, val title: String, val subtitle: String = "", val artwork: String? = null, val video: Boolean = false, val params: String? = null)
data class MusicPage(val entries: List<MusicEntry>, val continuation: String? = null)

/** Works on Android 12 as well; InputStream.readNBytes requires API 33. */
fun InputStream.readBounded(limit: Int): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        require(count <= limit - output.size()) { "Response exceeds size limit" }
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}
