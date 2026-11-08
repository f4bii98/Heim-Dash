package de.heimdash.satellite

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

/**
 * Das Nötigste von Protocol Buffers für die ESPHome-API, ohne Bibliothek: Varints, Zeichenketten, Bytes, Bool, Float,
 * Fixed32 und eingebettete Nachrichten. Felder mit Standardwert werden wie in proto3 weggelassen.
 */
class ProtoWriter {
    private val out = ByteArrayOutputStream()

    fun varint(field: Int, value: Long): ProtoWriter {
        if (value == 0L) return this
        tag(field, 0)
        rawVarint(value)
        return this
    }

    fun uint(field: Int, value: Int) = varint(field, value.toLong() and 0xFFFFFFFFL)
    fun bool(field: Int, value: Boolean) = varint(field, if (value) 1 else 0)

    fun string(field: Int, value: String?): ProtoWriter = bytes(field, value?.toByteArray(Charsets.UTF_8))

    fun bytes(field: Int, value: ByteArray?, offset: Int = 0, length: Int = value?.size ?: 0): ProtoWriter {
        if (value == null || length == 0) return this
        tag(field, 2)
        rawVarint(length.toLong())
        out.write(value, offset, length)
        return this
    }

    /** Eingebettete Nachricht; auch leer geschrieben, wenn [always]. */
    fun message(field: Int, value: ProtoWriter, always: Boolean = false): ProtoWriter {
        val b = value.toByteArray()
        if (b.isEmpty() && !always) return this
        tag(field, 2)
        rawVarint(b.size.toLong())
        out.write(b)
        return this
    }

    fun float(field: Int, value: Float): ProtoWriter {
        if (value == 0f) return this
        tag(field, 5)
        rawFixed32(java.lang.Float.floatToIntBits(value))
        return this
    }

    fun fixed32(field: Int, value: Int): ProtoWriter {
        if (value == 0) return this
        tag(field, 5)
        rawFixed32(value)
        return this
    }

    fun toByteArray(): ByteArray = out.toByteArray()

    private fun tag(field: Int, wire: Int) = rawVarint(((field shl 3) or wire).toLong())

    private fun rawVarint(v: Long) {
        var value = v
        while (true) {
            if (value and 0x7FL.inv() == 0L) {
                out.write(value.toInt())
                return
            }
            out.write(((value and 0x7F) or 0x80).toInt())
            value = value ushr 7
        }
    }

    private fun rawFixed32(v: Int) {
        out.write(v and 0xFF)
        out.write(v shr 8 and 0xFF)
        out.write(v shr 16 and 0xFF)
        out.write(v shr 24 and 0xFF)
    }
}

/** Ein gelesenes Feld; je nach Typ ist [number] oder [data] gesetzt. */
class ProtoField(val number: Int, val wire: Int, val number64: Long, val data: ByteArray?) {
    val int get() = number64.toInt()
    val bool get() = number64 != 0L
    val string get() = data?.toString(Charsets.UTF_8).orEmpty()
    val float get() = java.lang.Float.intBitsToFloat(number64.toInt())
}

/** Liest alle Felder einer Nachricht; unbekannte Typen (64 Bit) werden übersprungen. */
fun protoFields(bytes: ByteArray): List<ProtoField> {
    val fields = ArrayList<ProtoField>()
    var i = 0
    fun varint(): Long {
        var result = 0L
        var shift = 0
        while (true) {
            if (i >= bytes.size) throw ProtoException("Varint endet zu früh")
            val b = bytes[i++].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return result
            shift += 7
            if (shift > 63) throw ProtoException("Varint zu lang")
        }
    }
    while (i < bytes.size) {
        val tag = varint()
        val number = (tag ushr 3).toInt()
        when (val wire = (tag and 7).toInt()) {
            0 -> fields += ProtoField(number, wire, varint(), null)
            1 -> {
                if (i + 8 > bytes.size) throw ProtoException("Fixed64 endet zu früh")
                i += 8
            }
            2 -> {
                val len = varint().toInt()
                if (len < 0 || i + len > bytes.size) throw ProtoException("Länge außerhalb der Nachricht")
                fields += ProtoField(number, wire, 0, bytes.copyOfRange(i, i + len))
                i += len
            }
            5 -> {
                if (i + 4 > bytes.size) throw ProtoException("Fixed32 endet zu früh")
                val v = (bytes[i].toInt() and 0xFF) or (bytes[i + 1].toInt() and 0xFF shl 8) or
                    (bytes[i + 2].toInt() and 0xFF shl 16) or (bytes[i + 3].toInt() and 0xFF shl 24)
                i += 4
                fields += ProtoField(number, wire, v.toLong() and 0xFFFFFFFFL, null)
            }
            else -> throw ProtoException("Unbekannter Feldtyp $wire")
        }
    }
    return fields
}

class ProtoException(message: String) : Exception(message)

/** Ein Rahmen der ESPHome-API im Klartext: 0x00, Länge der Nutzdaten, Nachrichtentyp, Nutzdaten (alles Varints). */
class EspHomeFrame(val type: Int, val payload: ByteArray)

object EspHomeFraming {
    /** Größer schickt Home Assistant nichts; schützt vor kaputten Längen. */
    private const val MaxPayload = 1 shl 20

    fun write(out: OutputStream, type: Int, payload: ByteArray) {
        val header = ByteArrayOutputStream(8)
        header.write(0)
        writeVarint(header, payload.size)
        writeVarint(header, type)
        out.write(header.toByteArray())
        out.write(payload)
    }

    /** Liest einen Rahmen; `null` am Ende des Stroms. Ein verschlüsselter Rahmen (0x01) wirft. */
    fun read(input: InputStream): EspHomeFrame? {
        val first = input.read()
        if (first < 0) return null
        if (first != 0) throw ProtoException(if (first == 1) "Verschlüsselte Verbindung, nicht unterstützt" else "Ungültiger Rahmen")
        val length = readVarint(input)
        val type = readVarint(input)
        if (length !in 0..MaxPayload) throw ProtoException("Rahmen zu groß: $length")
        val payload = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(payload, read, length - read)
            if (n < 0) throw EOFException()
            read += n
        }
        return EspHomeFrame(type, payload)
    }

    private fun writeVarint(out: OutputStream, v: Int) {
        var value = v
        while (value and 0x7F.inv() != 0) {
            out.write((value and 0x7F) or 0x80)
            value = value ushr 7
        }
        out.write(value)
    }

    private fun readVarint(input: InputStream): Int {
        var result = 0
        var shift = 0
        while (true) {
            val b = input.read()
            if (b < 0) throw EOFException()
            result = result or ((b and 0x7F) shl shift)
            if (b and 0x80 == 0) return result
            shift += 7
            if (shift > 28) throw ProtoException("Varint zu lang")
        }
    }
}
