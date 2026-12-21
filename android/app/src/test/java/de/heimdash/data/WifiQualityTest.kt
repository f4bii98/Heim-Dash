package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Test

class WifiQualityTest {
    @Test fun keinNetzIstGetrennt() = assertEquals(WifiQuality.Disconnected, WifiQualityRules.of(false, false, null, false))

    @Test fun anderesNetzIstGut() = assertEquals(WifiQuality.Good, WifiQualityRules.of(true, false, null, true))

    @Test fun ohneInternetWirdGemeldet() = assertEquals(WifiQuality.NoInternet, WifiQualityRules.of(true, true, -50, false))

    @Test fun schwacherPegel() {
        assertEquals(WifiQuality.Weak, WifiQualityRules.of(true, true, -80, true))
        assertEquals(WifiQuality.Good, WifiQualityRules.of(true, true, -75, true))
        assertEquals(WifiQuality.Good, WifiQualityRules.of(true, true, null, true))
    }
}
