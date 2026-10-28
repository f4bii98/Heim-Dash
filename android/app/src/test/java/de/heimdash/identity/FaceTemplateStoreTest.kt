package de.heimdash.identity

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceTemplateStoreTest {
    private class MemoryStorage : SealedStorage {
        var text: String? = null
        override fun load() = text
        override fun save(plain: String) { text = plain }
        override fun clear() { text = null }
    }

    @Test
    fun savesAveragedTemplateAndLoadsItAgain() {
        val storage = MemoryStorage()
        val store = FaceTemplateStore(storage, "m1")
        store.put("anna", listOf(floatArrayOf(2f, 0f, 0f), floatArrayOf(0f, 3f, 0f)))
        store.put("jonas", listOf(floatArrayOf(0f, 0f, 1f)))

        val reloaded = FaceTemplateStore(storage, "m1")
        assertFalse(reloaded.outdated)
        assertEquals(setOf("anna", "jonas"), reloaded.templates.keys)
        val anna = reloaded.templates.getValue("anna")
        assertEquals(2, anna.samples)
        assertArrayEquals(FaceVectors.mean(listOf(floatArrayOf(2f, 0f, 0f), floatArrayOf(0f, 3f, 0f))), anna.vector, 1e-6f)
    }

    @Test
    fun noImagesOrRawSamplesAreStored() {
        val storage = MemoryStorage()
        FaceTemplateStore(storage, "m1").put("anna", List(8) { i -> FloatArray(128) { (it + i).toFloat() } })
        // Kopfzeile plus genau eine Zeile mit dem Mittelwert.
        assertEquals(2, storage.text!!.lines().size)
    }

    @Test
    fun reenrollReplacesTemplate() {
        val storage = MemoryStorage()
        val store = FaceTemplateStore(storage, "m1")
        store.put("anna", listOf(floatArrayOf(1f, 0f)))
        store.put("anna", listOf(floatArrayOf(0f, 1f), floatArrayOf(0f, 2f)))
        val anna = FaceTemplateStore(storage, "m1").templates.getValue("anna")
        assertEquals(2, anna.samples)
        assertArrayEquals(floatArrayOf(0f, 1f), anna.vector, 1e-6f)
    }

    @Test
    fun removingLastTemplateClearsStorage() {
        val storage = MemoryStorage()
        val store = FaceTemplateStore(storage, "m1")
        store.put("anna", listOf(floatArrayOf(1f, 0f)))
        store.remove("anna")
        assertNull(storage.text)
        assertTrue(FaceTemplateStore(storage, "m1").templates.isEmpty())
        store.remove("niemand")
    }

    @Test
    fun otherModelVersionIsDiscardedAndMarkedOutdated() {
        val storage = MemoryStorage()
        FaceTemplateStore(storage, "m1").put("anna", listOf(floatArrayOf(1f, 0f)))
        val newer = FaceTemplateStore(storage, "m2")
        assertTrue(newer.outdated)
        assertTrue(newer.templates.isEmpty())
        // Neu einlernen schreibt nur noch Vektoren des neuen Modells.
        newer.put("anna", listOf(floatArrayOf(0f, 1f)))
        assertFalse(newer.outdated)
        assertTrue(FaceTemplateStore(storage, "m1").outdated)
    }

    @Test
    fun corruptDataIsTreatedAsOutdated() {
        val storage = MemoryStorage().apply { text = "heimdash-faces\t1\tm1\nanna\t3\t%%%" }
        val store = FaceTemplateStore(storage, "m1")
        assertTrue(store.outdated)
        assertTrue(store.templates.isEmpty())
        assertNull(FaceTemplateCodec.decode("Unsinn", "m1"))
    }

    @Test
    fun codecRoundTripKeepsFloatsExactly() {
        val v = floatArrayOf(-0.123456f, 1e-7f, 0.999f, Float.MIN_VALUE)
        val text = FaceTemplateCodec.encode("m1", listOf(FaceTemplate("p", v, 7)))
        val back = FaceTemplateCodec.decode(text, "m1")!!.single()
        assertEquals("p", back.profileId)
        assertEquals(7, back.samples)
        assertArrayEquals(v, back.vector, 0f)
    }
}
