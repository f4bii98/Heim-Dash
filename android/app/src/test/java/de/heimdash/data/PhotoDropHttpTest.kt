package de.heimdash.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class PhotoDropHttpTest {
    private fun request(head: String, body: ByteArray = ByteArray(0)) =
        ByteArrayInputStream(head.replace("\n", "\r\n").toByteArray() + body)

    @Test
    fun readsPathQueryAndHeaders() {
        val r = DropHttp.readHead(request("POST /upload?k=abc&t=hintergrund&n=a%20b HTTP/1.1\nHost: x\nContent-Length: 3\n\n"))!!
        assertEquals("POST", r.method)
        assertEquals("/upload", r.path)
        assertEquals(mapOf("k" to "abc", "t" to "hintergrund", "n" to "a b"), r.query)
        assertEquals("3", r.headers["content-length"])
    }

    @Test
    fun endOfStreamBeforeHeadGivesNull() {
        assertNull(DropHttp.readHead(request("GET / HTTP/1.1\nHost: x\n")))
    }

    @Test
    fun copiesBodyWithContentLength() {
        val input = request("POST /upload HTTP/1.1\nContent-Length: 5\n\n", "hallo-rest".toByteArray())
        val r = DropHttp.readHead(input)!!
        val out = ByteArrayOutputStream()
        assertEquals(5L, DropHttp.copyBody(r, input, out, 100))
        assertEquals("hallo", out.toString())
    }

    @Test
    fun decodesChunkedBody() {
        val input = request("POST /upload HTTP/1.1\nTransfer-Encoding: chunked\n\n", "4\r\nWiki\r\n6;x=y\r\npedia \r\n0\r\n\r\n".toByteArray())
        val r = DropHttp.readHead(input)!!
        val out = ByteArrayOutputStream()
        assertEquals(10L, DropHttp.copyBody(r, input, out, 100))
        assertEquals("Wikipedia ", out.toString())
    }

    @Test(expected = TooLarge::class)
    fun rejectsTooLargeBody() {
        val input = request("POST /upload HTTP/1.1\nContent-Length: 500\n\n", ByteArray(500))
        DropHttp.copyBody(DropHttp.readHead(input)!!, input, ByteArrayOutputStream(), 100)
    }

    @Test(expected = TooLarge::class)
    fun rejectsTooLargeChunkedBody() {
        val input = request("POST /upload HTTP/1.1\nTransfer-Encoding: chunked\n\n", "64\r\n".toByteArray() + ByteArray(100) + "\r\n64\r\n".toByteArray())
        DropHttp.copyBody(DropHttp.readHead(input)!!, input, ByteArrayOutputStream(), 150)
    }

    @Test
    fun recognisesPhotoFormats() {
        fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
        assertEquals("jpg", DropHttp.sniffExtension(b(0xFF, 0xD8, 0xFF, 0xE0)))
        assertEquals("png", DropHttp.sniffExtension(b(0x89, 'P'.code, 'N'.code, 'G'.code, 0x0D, 0x0A)))
        assertEquals("webp", DropHttp.sniffExtension("RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".toByteArray()))
        assertEquals("heic", DropHttp.sniffExtension("\u0000\u0000\u0000\u0018ftypheic\u0000\u0000".toByteArray()))
        assertNull(DropHttp.sniffExtension("<html>".toByteArray()))
        assertNull(DropHttp.sniffExtension(ByteArray(0)))
    }

    @Test
    fun escapesJson() {
        assertEquals("\"a\\\"b\\\\c\\n\"", DropHttp.json("a\"b\\c\n"))
        assertArrayEquals("\"x\"".toByteArray(), DropHttp.json("x").toByteArray())
    }
}
