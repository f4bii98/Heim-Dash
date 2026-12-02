package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VacuumTest {
    private val all = VacuumFeature.Start or VacuumFeature.Pause or VacuumFeature.ReturnHome or VacuumFeature.Locate

    @Test
    fun mapsHomeAssistantStates() {
        assertEquals(VacuumActivity.Docked, VacuumActivity.of("docked"))
        assertEquals(VacuumActivity.Returning, VacuumActivity.of("returning"))
        assertEquals(VacuumActivity.Unavailable, VacuumActivity.of("unavailable"))
        assertEquals(VacuumActivity.Unavailable, VacuumActivity.of("unknown"))
    }

    @Test
    fun commandsFollowStateAndFeatures() {
        val docked = VacuumInfo(VacuumActivity.Docked, features = all)
        assertTrue(docked.canStart)
        assertFalse(docked.canPause)
        assertFalse(docked.canReturn)

        val cleaning = docked.copy(activity = VacuumActivity.Cleaning)
        assertFalse(cleaning.canStart)
        assertTrue(cleaning.canPause)
        assertTrue(cleaning.canReturn)

        assertFalse(VacuumInfo(VacuumActivity.Docked).canStart)
        assertFalse(VacuumInfo(VacuumActivity.Unavailable, features = all).canStart)
    }

    @Test
    fun summaryShowsRoomBatteryOrError() {
        assertEquals("An der Ladestation · 100 %", VacuumInfo(VacuumActivity.Docked, battery = 100).summary)
        assertEquals("Reinigt · Küche", VacuumInfo(VacuumActivity.Cleaning, battery = 80, currentRoom = "Küche").summary)
        assertEquals("Störung: Rad blockiert", VacuumInfo(VacuumActivity.Error, error = "Rad blockiert").summary)
        assertEquals("Nicht erreichbar", VacuumInfo(VacuumActivity.Unavailable, battery = 50).summary)
    }

    @Test
    fun segmentsFromSelectedMap() {
        val rooms = mapOf(
            "Erdgeschoss" to listOf("1" to "Küche", "2" to " Flur ", "3" to ""),
            "Keller" to listOf("9" to "Werkstatt"),
        )
        assertEquals(listOf(VacuumRoom("1", "Küche"), VacuumRoom("2", "Flur")), vacuumSegments(rooms, "Erdgeschoss"))
        assertEquals(listOf(VacuumRoom("9", "Werkstatt")), vacuumSegments(rooms, "Keller"))
        assertEquals(3 - 1, vacuumSegments(rooms, "unbekannt").size)
        assertEquals(emptyList<VacuumRoom>(), vacuumSegments(emptyMap(), null))
    }

    @Test
    fun fanSpeedsInGerman() {
        assertEquals("Leise", fanSpeedLabel("silent"))
        assertEquals("Turbo", fanSpeedLabel("turbo"))
        assertEquals("Max", fanSpeedLabel("max"))
        assertEquals("Eco mode", fanSpeedLabel("eco_mode"))
    }

    @Test
    fun automaticFaceShowsVacuums() {
        val vacuum = Device("vacuum.robertus", "Robertus", "bad", DeviceKind.Vacuum, isOn = false, vacuum = VacuumInfo(VacuumActivity.Docked))
        val auto = faceLayout(listOf(vacuum), emptyList(), emptyList(), custom = false, selection = emptyList(), allowed = { true })
        assertEquals(listOf<FaceItem>(FaceItem.Single("vacuum.robertus")), auto.items)
        val blocked = faceLayout(listOf(vacuum), emptyList(), emptyList(), custom = false, selection = emptyList(), allowed = { false })
        assertEquals(emptyList<FaceItem>(), blocked.items)
    }

    @Test
    fun demoVacuumCanBeControlled() = kotlinx.coroutines.runBlocking {
        val home = HomeState()
        val id = home.devices.first { it.kind == DeviceKind.Vacuum }.id
        home.vacuumCommand(id, VacuumCommand.Start)
        assertEquals(VacuumActivity.Cleaning, home.device(id)!!.vacuum!!.activity)
        assertTrue(home.device(id)!!.isOn)
        // Antippen schaltet den Sauger nie; das geht nur über sein Vollbild oder per Sprache.
        home.toggle(id)
        assertEquals(VacuumActivity.Cleaning, home.device(id)!!.vacuum!!.activity)
        assertTrue(DeviceKind.Vacuum.tapOpensDetail)
        home.vacuumCommand(id, VacuumCommand.Pause)
        assertEquals(VacuumActivity.Paused, home.device(id)!!.vacuum!!.activity)
        home.vacuumCleanRooms(id, listOf("2"))
        assertEquals("Küche", home.device(id)!!.vacuum!!.currentRoom)
        home.vacuumCommand(id, VacuumCommand.Return)
        assertFalse(home.device(id)!!.isOn)
    }

    @Test
    fun choosesSweepOrMopMode() {
        val dreame = listOf("sweeping", "mopping", "sweeping_and_mopping", "mopping_after_sweeping")
        assertEquals("sweeping", cleaningModeFor(false, dreame))
        assertEquals("sweeping_and_mopping", cleaningModeFor(true, dreame))
        assertEquals("mopping", cleaningModeFor(true, listOf("sweeping", "mopping")))
        assertNull(cleaningModeFor(true, listOf("sweeping")))
        assertNull(cleaningModeFor(false, emptyList()))
        assertEquals("sweeping_and_mopping", cleaningModeKey("Sweeping and mopping"))
        assertTrue(isMopMode("Mopping after sweeping"))
        assertFalse(isMopMode("Sweeping"))
    }

    @Test
    fun displayNameDropsRepeats() {
        assertEquals("Robertus", vacuumDisplayName("Robertus   Robertus "))
        assertEquals("Saugroboter Oben", vacuumDisplayName("Saugroboter Oben"))
        assertEquals("Küche und Flur", roomList(listOf("Küche", "Flur")))
        assertEquals("Bad, Küche und Flur", roomList(listOf("Bad", "Küche", "Flur")))
    }

    private val rooms = listOf(VacuumRoom("3", "Badezimmer"), VacuumRoom("4", "Flur"), VacuumRoom("10", "Küche"))
    private fun robertus(info: VacuumInfo) = Device("vacuum.robertus", "Robertus   Robertus", "bad", DeviceKind.Vacuum, isOn = info.busy, vacuum = info)

    @Test
    fun liveActivityOnlyWhileBusy() {
        assertNull(VacuumLive.activity(robertus(VacuumInfo(VacuumActivity.Docked, battery = 100))))
        assertNull(VacuumLive.activity(robertus(VacuumInfo(VacuumActivity.Idle))))
        val returning = VacuumLive.activity(robertus(VacuumInfo(VacuumActivity.Returning, battery = 40)))!!
        assertEquals("Robertus fährt heim", returning.title)
        assertEquals(VacuumLive.Returning, returning.state)
    }

    @Test
    fun liveActivityShowsRoomsDurationAndBattery() {
        val info = VacuumInfo(
            VacuumActivity.Cleaning, battery = 80, rooms = rooms, activeRooms = listOf("10", "4", "3"), currentRoom = "Flur",
            cleaningMinutes = 12, cleanedArea = 9, cleaningMode = "sweeping",
        )
        val a = VacuumLive.activity(robertus(info))!!
        assertEquals("heimdash.vacuum.vacuum.robertus", a.id)
        assertEquals("vacuum.robertus", VacuumLive.entityId(a.id))
        assertEquals("Robertus saugt", a.title)
        assertEquals("Flur · 2 von 3", a.subtitle)
        assertEquals(listOf("Küche", "Flur", "Badezimmer"), a.steps)
        assertEquals(1, a.step)
        assertEquals(listOf("Seit 12 Min", "9 m²", "Akku 80 %"), a.details)
        assertEquals("12 Min", VacuumLive.trailing(a))
        assertTrue(a.isVisible(java.time.Instant.now()))

        val mop = VacuumLive.activity(robertus(info.copy(cleaningMode = "sweeping_and_mopping", activeRooms = listOf("10"), progress = 40)))!!
        assertEquals("Robertus wischt", mop.title)
        assertEquals("Küche", mop.subtitle)
        assertEquals("40 %", VacuumLive.trailing(mop))
        assertEquals(VacuumLive.MopAccent, mop.accent)

        val paused = VacuumLive.activity(robertus(info.copy(activity = VacuumActivity.Paused)))!!
        assertEquals("Robertus pausiert", paused.title)
        assertEquals(VacuumLive.Paused, paused.state)
        assertTrue(paused.isVisible(java.time.Instant.now()))
    }
}
