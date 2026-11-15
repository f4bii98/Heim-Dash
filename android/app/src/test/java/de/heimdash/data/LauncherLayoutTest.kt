package de.heimdash.data

import de.heimdash.data.LauncherKeys.Add
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LauncherLayoutTest {
    private class MemoryStorage : ProfileStorage {
        val values = mutableMapOf<String, String>()
        override fun load(key: String) = values[key]
        override fun save(key: String, value: String?) {
            if (value == null) values.remove(key) else values[key] = value
        }
    }

    @Test
    fun mergeKeepsStoredOrderAndAppendsNewItemsBeforePlus() {
        val stored = listOf("app:B", "w:music", "app:A", Add)
        val merged = GridPacking.merge(stored, defaults = emptyList(), auto = listOf("app:A", "app:B", "app:C", Add))
        assertEquals(listOf("app:B", "w:music", "app:A", "app:C", Add), merged)
    }

    @Test
    fun mergeDropsVanishedAppsButNotBuiltInWidgets() {
        val stored = listOf("native:gone", "w:weather", "hosted:7", "app:A")
        val merged = GridPacking.merge(stored, defaults = emptyList(), auto = listOf("app:A", Add))
        assertEquals(listOf("w:weather", "app:A", Add), merged)
    }

    @Test
    fun removedBuiltInWidgetStaysRemoved() {
        val merged = GridPacking.merge(listOf("app:A"), defaults = listOf("w:music", "app:A"), auto = listOf("app:A"))
        assertEquals(listOf("app:A"), merged)
    }

    @Test
    fun withoutStoredOrderDefaultsApply() {
        val merged = GridPacking.merge(null, defaults = listOf("w:music", "app:A"), auto = listOf("app:A", "app:B"))
        assertEquals(listOf("w:music", "app:A", "app:B"), merged)
    }

    @Test
    fun packFillsCellsBesideWidgets() {
        // 4 Spalten: A B [W W] / C D [W W] / E
        val placed = GridPacking.pack(listOf("app:A", "app:B", "w:music", "app:C", "app:D", "app:E"), columns = 4)
        assertEquals(Placed("app:A", 0, 0, 1), placed[0])
        assertEquals(Placed("app:B", 1, 0, 1), placed[1])
        assertEquals(Placed("w:music", 2, 0, 2), placed[2])
        assertEquals(Placed("app:C", 0, 1, 1), placed[3])
        assertEquals(Placed("app:D", 1, 1, 1), placed[4])
        assertEquals(Placed("app:E", 0, 2, 1), placed[5])
    }

    @Test
    fun widgetThatDoesNotFitStartsNextRowAndIconsFillTheGap() {
        // 3 Spalten: A B C / D [W W] ... das Widget passt erst ab Spalte 1 in Zeile 1.
        val placed = GridPacking.pack(listOf("app:A", "app:B", "app:C", "app:D", "w:home", "app:E"), columns = 3)
        assertEquals(Placed("w:home", 1, 1, 2), placed[4])
        assertEquals(Placed("app:E", 0, 2, 1), placed[5])
    }

    @Test
    fun draggingForwardOntoAnItemPutsItBehindIt() {
        val order = listOf("app:A", "app:B", "app:C", "app:D", Add)
        val placed = GridPacking.pack(order, columns = 4)
        assertEquals(listOf("app:B", "app:C", "app:A", "app:D", Add), GridPacking.reorder(order, placed, "app:A", col = 2, row = 0))
    }

    @Test
    fun draggingBackwardOntoAnItemPutsItBeforeIt() {
        val order = listOf("app:A", "app:B", "app:C", "app:D", Add)
        val placed = GridPacking.pack(order, columns = 4)
        assertEquals(listOf("app:A", "app:D", "app:B", "app:C", Add), GridPacking.reorder(order, placed, "app:D", col = 1, row = 0))
    }

    @Test
    fun draggingIntoEmptySpaceMovesToTheEndButNeverBehindPlus() {
        val order = listOf("app:A", "app:B", Add)
        val placed = GridPacking.pack(order, columns = 4)
        assertEquals(listOf("app:B", "app:A", Add), GridPacking.reorder(order, placed, "app:A", col = 3, row = 2))
        assertEquals(listOf("app:B", "app:A", Add), GridPacking.reorder(order, placed, "app:A", col = 2, row = 0))
    }

    @Test
    fun plusCannotBeDragged() {
        val order = listOf("app:A", Add)
        assertEquals(order, GridPacking.reorder(order, GridPacking.pack(order, 4), Add, 0, 0))
    }

    @Test
    fun layoutsAreStoredPerProfile() {
        val storage = MemoryStorage()
        val layouts = LauncherLayouts(storage)
        assertNull(layouts.stored("anna"))
        layouts.save("anna", listOf("w:music", "app:A"))
        assertEquals(listOf("w:music", "app:A"), LauncherLayouts(storage).stored("anna"))
        assertNull(LauncherLayouts(storage).stored("jonas"))
    }

    @Test
    fun iconLookRoundTripsAndAutoOnlyAppliesAtNight() {
        val storage = MemoryStorage()
        LauncherLayouts(storage).setLook("anna", IconLook(IconStyle.Dark, auto = true))
        val look = LauncherLayouts(storage).look("anna")
        assertEquals(IconLook(IconStyle.Dark, auto = true), look)
        assertEquals(IconStyle.Standard, look.effective(hour = 14))
        assertEquals(IconStyle.Dark, look.effective(hour = 22))
        assertEquals(IconStyle.Dark, look.effective(hour = 5))
        assertEquals(IconStyle.Tinted, IconLook(IconStyle.Tinted).effective(hour = 14))
        assertEquals(IconLook(), IconLook.decode("Unsinn"))
    }

    @Test
    fun hostedKeysRoundTrip() {
        assertEquals(42, LauncherKeys.hostedId(LauncherKeys.hosted(42)))
        assertNull(LauncherKeys.hostedId("app:A"))
    }
}
