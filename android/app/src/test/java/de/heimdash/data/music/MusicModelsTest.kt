package de.heimdash.data.music

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream

class MusicModelsTest {
    @Test fun readsAtLimitAndRejectsOversizedBodies() {
        assertArrayEquals(byteArrayOf(1, 2, 3), ByteArrayInputStream(byteArrayOf(1, 2, 3)).readBounded(3))
        assertArrayEquals(byteArrayOf(), ByteArrayInputStream(byteArrayOf()).readBounded(3))
        assertThrows(IllegalArgumentException::class.java) { ByteArrayInputStream(ByteArray(9000)).readBounded(8192) }
    }
}
