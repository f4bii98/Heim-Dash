package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class ModularFaceTest {
    private val devices = listOf(
        Device("light.flur", "Flurlicht", "hall", DeviceKind.Light, isOn = false),
        Device("lock.tuer", "Haustür", "hall", DeviceKind.Lock, isOn = true, favorite = true),
        Device("climate.flur", "Thermostat", "hall", DeviceKind.Climate, isOn = true),
        Device("light.geheim", "Geheim", "hall", DeviceKind.Light, isOn = false),
    )
    private val scenes = listOf(Scene("scene.abend", "Abend", 0))

    @Test fun defaultsStartWithThermostatAndHomeAndEndWithCameras() {
        val tiles = defaultModularTiles(devices, scenes, listOf("camera.a", "camera.b", "camera.c"), { it != "light.geheim" }, ModularLayout.Grid4)
        assertEquals(ModularSlots, tiles.size)
        assertEquals("climate.flur", tiles[0])
        assertEquals(ModularKeys.Home, tiles[1])
        // Favoriten zuerst, nicht freigegebene Geräte fehlen
        assertEquals(listOf("lock.tuer", "light.flur", "scene.abend"), tiles.subList(2, 5))
        assertTrue("light.geheim" !in tiles)
        assertEquals(listOf(null, ModularKeys.camera("camera.a"), ModularKeys.camera("camera.b"), null), tiles.subList(9, 13))
    }

    @Test fun tilesAndBackgroundSurviveRoundTrip() {
        val tiles = List(ModularSlots) { listOf("climate.flur", ModularKeys.Home, null, ModularKeys.ClockTicks, ModularKeys.camera("camera.a"), null, null, null, "light.flur").getOrNull(it) }
        val faces = listOf(
            FaceConfig(1, FaceKind.HomeModular, style = 1, color = ColorAuto, tiles = tiles, background = ModularBackground.Black),
            FaceConfig(2, FaceKind.HomeModular),
        )
        var id = 1L
        assertEquals(faces, decodeFaces(encodeFaces(faces)) { id++ })
    }

    @Test fun missingTilesFieldMeansAutomatic() {
        assertNull(decodeModularTiles(listOf("custom=1")))
        assertEquals(ModularBackground.Wallpaper, decodeModularBackground(emptyList()))
    }

    @Test fun layoutsCoverTheirGridWithoutOverlap() {
        ModularLayout.entries.forEach { layout ->
            val covered = (layout.cells + listOfNotNull(layout.info)).flatMap { c -> (c.x until c.x + c.w).flatMap { x -> (c.y until c.y + c.h).map { y -> x to y } } }
            assertEquals(layout.name, layout.columns * layout.rows, covered.size)
            assertEquals(layout.name, covered.size, covered.toSet().size)
            assertTrue(layout.cells.size <= ModularSlots)
        }
        assertTrue(ModularLayout.Thermostat.cells[0].big)
        assertEquals(ModularLayout.Thermostat, ModularLayout.of(99))
    }

    @Test fun automaticTintFollowsTimeOfDay() {
        val day = LocalDateTime.of(2026, 11, 15, 12, 0)
        assertEquals(ModularTints[0], resolveModularTint(ColorAuto, day))
        assertEquals(ModularGlass, resolveModularTint(ColorAuto, day.withHour(23)))
        assertEquals(ModularGlass, resolveModularTint(ColorOriginal, day))
        assertEquals(ModularTints[3], resolveModularTint(3, day))
    }

    @Test fun everyFaceKindHasACategory() {
        FaceKind.entries.forEach { it.category }
        assertEquals(FaceCategory.Home, FaceKind.HomeModular.category)
    }
}
