package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceGridTest {
    private fun ids(): () -> Long {
        var next = 1L
        return { next++ }
    }

    private fun GridPlacement.at(key: String) = placed.first { it.key == key }.let { it.x to it.y }

    private fun assertNoCollisions(p: GridPlacement) {
        p.placed.forEachIndexed { i, a -> p.placed.drop(i + 1).forEach { b -> assertFalse("${a.key} ↔ ${b.key}", a.overlaps(b)) } }
    }

    @Test fun placesPositionedFirstAndFlowsTheRest() {
        val p = placeGrid(listOf(GridSlot("a"), GridSlot("big", 0, 0, 2, 2), GridSlot("b"), GridSlot("c", 1, 0)), columns = 3)
        assertEquals(0 to 0, p.at("big"))
        // „c“ wollte in eine belegte Zelle und rückt in die erste freie Lücke, nach „a“.
        assertEquals(2 to 0, p.at("a"))
        assertEquals(2 to 1, p.at("b"))
        assertEquals(0 to 2, p.at("c"))
        assertNoCollisions(p)
    }

    @Test fun overflowIsReportedNotDropped() {
        // Ganz voll: auch als 1×1 ist kein Platz mehr.
        val slots = List(9) { GridSlot("k$it") } + GridSlot("cam", w = 3, h = 2)
        val p = placeGrid(slots, columns = 3)
        assertEquals(9, p.placed.size)
        assertEquals(listOf("cam"), p.overflow.map { it.key })
        // Positionen außerhalb des Rasters (weniger Spalten) zählen als frei wählbar.
        assertEquals(0 to 0, placeGrid(listOf(GridSlot("x", 5, 0)), columns = 3).at("x"))
    }

    @Test fun movingPushesOnlyTheTileInTheWay() {
        val slots = listOf(GridSlot("a", 0, 0), GridSlot("b", 1, 0), GridSlot("c", 2, 0), GridSlot("d", 0, 1))
        val moved = moveSlot(slots, "a", 2, 0, columns = 3)
        val p = placeGrid(moved, 3)
        assertEquals(2 to 0, p.at("a"))
        assertEquals(1 to 0, p.at("b"))
        assertEquals(0 to 1, p.at("d"))
        // „c“ weicht in die erste freie Lücke aus (die frei gewordene von „a“).
        assertEquals(0 to 0, p.at("c"))
        assertNoCollisions(p)
        // Begrenzt aufs Raster.
        assertEquals(2 to 2, placeGrid(moveSlot(slots, "a", 9, 9, columns = 3), 3).at("a"))
    }

    @Test fun resizingGrowsInPlaceAndShiftsAtTheEdge() {
        val slots = listOf(GridSlot("a", 0, 0), GridSlot("b", 1, 0), GridSlot("c", 2, 0))
        val wide = placeGrid(resizeSlot(slots, "a", GridSize(2, 1), columns = 3), 3)
        assertEquals(0 to 0, wide.at("a"))
        assertEquals(2, wide.placed.first { it.key == "a" }.w)
        assertEquals(2 to 0, wide.at("c"))
        assertEquals(0 to 1, wide.at("b"))
        assertNoCollisions(wide)
        // Am rechten Rand rückt die Kachel nach links, statt übers Raster zu ragen.
        val edge = placeGrid(resizeSlot(slots, "c", GridSize(2, 2), columns = 3), 3)
        assertEquals(1 to 0, edge.at("c"))
        assertNoCollisions(edge)
    }

    @Test fun shrinkAllMakesRoom() {
        val slots = listOf(GridSlot("cam", 0, 0, 3, 2), GridSlot("w", w = 2), GridSlot("x"), GridSlot("y"), GridSlot("z"))
        assertEquals(listOf("y", "z"), placeGrid(slots, 3).overflow.map { it.key })
        val types = mapOf("cam" to SlotType.Camera, "w" to SlotType.Weather, "x" to SlotType.Device, "y" to SlotType.Device, "z" to SlotType.Device)
        assertTrue(placeGrid(shrinkAll(slots, types, 3), 3).overflow.isEmpty())
    }

    private val content = listOf(
        SlotSpec("climate.wz", SlotType.Thermostat, GridSize(2, 2)),
        SlotSpec(SlotKeys.Clock, SlotType.Clock),
        SlotSpec(SlotKeys.Weather, SlotType.Weather),
        SlotSpec(SlotKeys.Date, SlotType.Date),
        SlotSpec("cam:a", SlotType.Camera, GridSize(1, 1)),
        SlotSpec("cam:b", SlotType.Camera, GridSize(1, 1)),
        SlotSpec("room:kueche", SlotType.Room),
        SlotSpec("light.x", SlotType.Device),
    )

    @Test fun automaticLayoutMatchesTheOldMosaic() {
        val p = placeGrid(automaticSlots(content, columns = 6), 6)
        assertEquals(0 to 0, p.at("climate.wz"))
        assertEquals(2 to 0, p.at(SlotKeys.Clock))
        assertEquals(2 to 1, p.at("cam:a"))
        assertEquals(3 to 0, p.at(SlotKeys.Weather))
        assertEquals(2, p.placed.first { it.key == SlotKeys.Weather }.w)
        assertEquals(5 to 0, p.at(SlotKeys.Date))
        // Weitere Kameras zuerst in der mittleren Reihe, dann die übrigen Kacheln zeilenweise.
        assertEquals(3 to 1, p.at("cam:b"))
        assertEquals(4 to 1, p.at("room:kueche"))
        assertEquals(5 to 1, p.at("light.x"))
        // Schmal: Wetter klein in der letzten Spalte, kein Datum.
        val narrow = placeGrid(automaticSlots(content, columns = 4), 4)
        assertEquals(3 to 0, narrow.at(SlotKeys.Weather))
        assertTrue(narrow.placed.none { it.key == SlotKeys.Date })
    }

    @Test fun compactGridUsesTheFourthRow() {
        val many = content + (1..12).map { SlotSpec("light.l$it", SlotType.Device) }
        val p = placeGrid(automaticSlots(many, columns = 7, rows = 4), 7, rows = 4)
        assertTrue(p.overflow.isEmpty())
        assertTrue(p.placed.any { it.y == 3 })
        assertEquals(3 to 1, p.at("cam:b"))
    }

    @Test fun wideTileShrinksIntoTheLastSingleGap() {
        val full = (0 until 3).map { GridSlot("light.$it", it, 0) } + GridSlot("light.x", 0, 1) + GridSlot("light.y", 1, 1) + GridSlot("@parcels", w = 2, h = 1)
        val p = placeGrid(full, columns = 3, rows = 2)
        assertTrue(p.overflow.isEmpty())
        assertEquals(GridSize(1, 1), p.placed.first { it.key == "@parcels" }.size)
    }

    @Test fun savedArrangementFollowsTheContent() {
        val saved = listOf(GridSlot("light.x", 0, 0), GridSlot("gone", 1, 0), GridSlot(SlotKeys.Clock, 2, 0, 3, 3))
        val slots = arrangedSlots(content.filter { it.key in setOf("light.x", SlotKeys.Clock, "room:kueche") }, saved)
        assertEquals(listOf("light.x", SlotKeys.Clock, "room:kueche"), slots.map { it.key })
        // Unzulässige Größe fällt zurück, Neues kommt ohne Position dazu.
        assertEquals(GridSize(1, 1), slots[1].size)
        assertFalse(slots[2].positioned)
    }

    @Test fun specsFromLayout() {
        val layout = FaceLayout("climate.wz", listOf(FaceItem.RoomLights("kueche"), FaceItem.Single("climate.bad"), FaceItem.SceneItem("scene.film")))
        val specs = faceSlotSpecs(layout, listOf("camera.a"), hidden = setOf(FaceTile.Date, FaceTile.Calendar, FaceTile.Parcels, FaceTile.Car, FaceTile.Fuel), climates = setOf("climate.wz", "climate.bad"))
        assertEquals(listOf("climate.wz", SlotKeys.Clock, SlotKeys.Weather, "cam:camera.a", "room:kueche", "climate.bad", "scene.film"), specs.map { it.key })
        assertEquals(SlotType.Thermostat, specs[5].type)
        assertEquals(GridSize(1, 1), specs[5].defaultSize)
    }

    @Test fun calendarTileIsOptInAndWideByDefault() {
        val layout = FaceLayout(null, emptyList())
        val plain = FaceConfig(1, FaceKind.Home)
        // Bestehende Faces bekommen den Kalender nicht ungefragt.
        assertFalse(SlotKeys.Calendar in faceSlotSpecs(layout, emptyList(), plain.absentTiles, emptySet()).map { it.key })
        val withCalendar = plain.withTile(FaceTile.Calendar, show = true)
        assertEquals(setOf(FaceTile.Calendar), withCalendar.shownTiles)
        assertEquals(emptySet<FaceTile>(), withCalendar.hiddenTiles)
        val spec = faceSlotSpecs(layout, emptyList(), withCalendar.absentTiles, emptySet()).single { it.key == SlotKeys.Calendar }
        assertEquals(GridSize(2, 1), spec.defaultSize)
        assertEquals(listOf(GridSize(1, 1), GridSize(2, 1)), spec.type.sizes)
        assertEquals(FaceTile.Calendar, SlotKeys.tile(SlotKeys.Calendar))
        // Ausblenden geht für beide Arten über denselben Weg.
        assertFalse(withCalendar.withTile(FaceTile.Calendar, show = false).shows(FaceTile.Calendar))
        assertFalse(plain.withTile(FaceTile.Weather, show = false).shows(FaceTile.Weather))
        assertEquals(setOf(FaceTile.Weather), plain.withTile(FaceTile.Weather, show = false).hiddenTiles)
    }

    @Test fun weatherOffersThreeSizes() {
        assertEquals(listOf(GridSize(1, 1), GridSize(2, 1), GridSize(2, 2)), SlotType.Weather.sizes)
        // Eine gespeicherte kleine Wetterkachel bleibt klein.
        val content = listOf(SlotSpec(SlotKeys.Weather, SlotType.Weather))
        assertEquals(GridSize(1, 1), arrangedSlots(content, listOf(GridSlot(SlotKeys.Weather, 0, 0, 1, 1))).single().size)
    }

    @Test fun gridRoundTripAndMigration() {
        val face = FaceConfig(
            1, FaceKind.Home, customDevices = true, devices = listOf("room:kueche"),
            arrangement = listOf(GridSlot("room:kueche", 0, 0, 2, 1), GridSlot(SlotKeys.Clock, 3, 1), GridSlot("cam:camera.a", -1, -1, 3, 2)),
        )
        assertEquals(face, decodeFaces(encodeFaces(listOf(face)), ids())!!.single())
        // Leere Anordnung bleibt leer, ältere Einträge ohne „grid=“ bleiben automatisch.
        val empty = face.copy(arrangement = emptyList())
        assertEquals(empty, decodeFaces(encodeFaces(listOf(empty)), ids())!!.single())
        assertNull(decodeFaces("Home|0|-1|Standard|-,-,-,-,-,-|light.a", ids())!!.single().arrangement)
        assertEquals(listOf(GridSlot("a", 0, 0)), decodeFaceGrid(listOf("grid=a@0.0.1.1~kaputt~b@x.0.1.1~c@0.0.9.1")))
    }

    @Test fun typesCycleThroughTheirSizes() {
        assertEquals(GridSize(2, 2), SlotType.Thermostat.next(GridSize(1, 1)))
        assertEquals(GridSize(1, 1), SlotType.Thermostat.next(GridSize(2, 2)))
        assertEquals(GridSize(3, 2), SlotType.Camera.next(GridSize(2, 2)))
    }
}
