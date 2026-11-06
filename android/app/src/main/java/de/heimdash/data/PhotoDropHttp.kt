package de.heimdash.data

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URLDecoder

/**
 * Kleines HTTP/1.1 für [PhotoDrop], ohne Android-Abhängigkeiten, damit es sich in Unit-Tests prüfen lässt.
 * Kann genau das, was die Upload-Seite und ein iOS-Kurzbefehl schicken: Kopf lesen, Körper mit Content-Length oder
 * chunked, mit Obergrenze.
 */
internal class DropRequest(
    val method: String,
    val path: String,
    val query: Map<String, String>,
    /** Kopfzeilen mit kleingeschriebenen Namen. */
    val headers: Map<String, String>,
)

internal class TooLarge : IOException("Zu groß")

internal object DropHttp {
    private const val MaxHead = 16 * 1024

    /** Liest Anfragezeile und Kopf bis zur Leerzeile; `null`, wenn die Verbindung vorher endet. */
    fun readHead(input: InputStream): DropRequest? {
        val head = ByteArrayOutputStream()
        var matched = 0
        val end = byteArrayOf('\r'.code.toByte(), '\n'.code.toByte(), '\r'.code.toByte(), '\n'.code.toByte())
        while (matched < 4) {
            val b = input.read()
            if (b < 0) return null
            head.write(b)
            if (head.size() > MaxHead) throw TooLarge()
            matched = when {
                b.toByte() == end[matched] -> matched + 1
                b.toByte() == end[0] -> 1
                else -> 0
            }
        }
        val lines = head.toString(Charsets.ISO_8859_1.name()).split("\r\n").filter { it.isNotEmpty() }
        val parts = lines.firstOrNull()?.split(' ') ?: return null
        if (parts.size < 2) return null
        val target = parts[1]
        val headers = lines.drop(1).mapNotNull { line ->
            val colon = line.indexOf(':')
            if (colon <= 0) null else line.substring(0, colon).trim().lowercase() to line.substring(colon + 1).trim()
        }.toMap()
        return DropRequest(parts[0].uppercase(), decode(target.substringBefore('?')), parseQuery(target.substringAfter('?', "")), headers)
    }

    fun parseQuery(query: String): Map<String, String> = query.split('&').filter { it.isNotEmpty() }.associate {
        decode(it.substringBefore('=')) to decode(it.substringAfter('=', ""))
    }

    private fun decode(s: String) = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

    /**
     * Kopiert den Körper nach [out] und liefert die Zahl der Bytes. Mehr als [limit] Bytes werfen [TooLarge], damit kein
     * Handy das Tablet vollschreibt.
     */
    fun copyBody(request: DropRequest, input: InputStream, out: OutputStream, limit: Long): Long {
        val buffer = ByteArray(64 * 1024)
        if (request.headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true) {
            var total = 0L
            while (true) {
                val size = readLine(input)?.substringBefore(';')?.trim()?.toLongOrNull(16) ?: throw IOException("Chunk ohne Größe")
                if (size == 0L) {
                    // Abschließende Kopfzeilen überspringen.
                    while (!readLine(input).isNullOrEmpty()) Unit
                    return total
                }
                if (total + size > limit) throw TooLarge()
                copyExactly(input, out, size, buffer)
                total += size
                readLine(input)
            }
        }
        val length = request.headers["content-length"]?.toLongOrNull() ?: throw IOException("Ohne Länge")
        if (length > limit) throw TooLarge()
        copyExactly(input, out, length, buffer)
        return length
    }

    private fun copyExactly(input: InputStream, out: OutputStream, count: Long, buffer: ByteArray) {
        var left = count
        while (left > 0) {
            val n = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
            if (n < 0) throw IOException("Verbindung vorzeitig beendet")
            out.write(buffer, 0, n)
            left -= n
        }
    }

    private fun readLine(input: InputStream): String? {
        val line = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) return if (line.isEmpty()) null else line.toString()
            if (b == '\n'.code) return line.toString().trimEnd('\r')
            line.append(b.toChar())
            if (line.length > 1024) throw IOException("Zeile zu lang")
        }
    }

    /** Dateiendung nach den ersten Bytes; `null`, wenn es kein Foto in einem unterstützten Format ist. */
    fun sniffExtension(head: ByteArray): String? {
        fun at(i: Int) = if (i < head.size) head[i].toInt() and 0xFF else -1
        fun ascii(from: Int, text: String) = text.indices.all { at(from + it) == text[it].code }
        return when {
            at(0) == 0xFF && at(1) == 0xD8 && at(2) == 0xFF -> "jpg"
            at(0) == 0x89 && ascii(1, "PNG") -> "png"
            ascii(0, "RIFF") && ascii(8, "WEBP") -> "webp"
            ascii(4, "ftyp") && listOf("heic", "heix", "heim", "heis", "hevc", "hevx", "mif1", "msf1", "heif").any { ascii(8, it) } -> "heic"
            else -> null
        }
    }

    fun respond(out: OutputStream, status: String, type: String, body: ByteArray) {
        out.write(
            ("HTTP/1.1 $status\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\nConnection: close\r\n" +
                "Cache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\n\r\n").toByteArray(),
        )
        out.write(body)
        out.flush()
    }

    fun json(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""
}
