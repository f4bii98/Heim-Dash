package de.heimdash.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateTest {
    // Releases heißen nach dem Tag (0.4.63), die installierte Version trägt den Entwicklungsstand (0.4.62-alpha).
    @Test fun newerTagBeatsInstalledAlpha() = assertTrue(AppUpdate.isNewer("0.4.63", "0.4.62-alpha"))

    @Test fun sameTagIsNotNewerThanInstalledAlpha() = assertFalse(AppUpdate.isNewer("0.4.62", "0.4.62-alpha"))

    @Test fun olderTagIsNotNewer() = assertFalse(AppUpdate.isNewer("0.4.61", "0.4.62-alpha"))
}
