package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmTest {
    @Test
    fun modesFollowSupportedFeatures() {
        val a = AlarmInfo.of("armed_away", supportedFeatures = 1 or 2 or 32, codeFormat = null, codeArmRequired = true)
        assertEquals(listOf(AlarmMode.Home, AlarmMode.Away, AlarmMode.Vacation), a.modes)
        assertEquals(AlarmMode.Away, a.mode)
        assertEquals(AlarmTone.Armed, a.tone)
        assertEquals("Abwesend", a.label)
        assertTrue(a.armed)
    }

    @Test
    fun statesMapToToneAndLabel() {
        fun of(state: String) = AlarmInfo.of(state, 3, null, false)
        assertEquals(AlarmTone.Off, of("disarmed").tone)
        assertEquals("Aus", of("disarmed").label)
        assertEquals(AlarmTone.Triggered, of("triggered").tone)
        assertTrue(of("triggered").armed)
        assertEquals(AlarmTone.Busy, of("arming").tone)
        assertEquals(AlarmTone.Unknown, of("unavailable").tone)
        assertNull(of("pending").mode)
        assertFalse(of("disarmed").armed)
    }

    @Test
    fun codeOnlyWhenHomeAssistantAsksForIt() {
        val none = AlarmInfo.of("disarmed", 3, codeFormat = null, codeArmRequired = true)
        assertFalse(none.needsCode(null))
        assertFalse(none.needsCode(AlarmMode.Away))

        val disarmOnly = AlarmInfo.of("armed_home", 3, codeFormat = "number", codeArmRequired = false)
        assertTrue(disarmOnly.needsCode(null))
        assertFalse(disarmOnly.needsCode(AlarmMode.Away))

        val both = disarmOnly.copy(codeArmRequired = true)
        assertTrue(both.needsCode(AlarmMode.Away))
        assertNull(AlarmInfo.of("disarmed", 3, codeFormat = "", codeArmRequired = true).codeFormat)
    }
}
