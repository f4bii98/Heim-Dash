package de.heimdash.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LockPinTest {
    @After
    fun cleanUp() {
        SecureActions.cancel()
        SecureActions.clock = { System.nanoTime() / 1_000_000 }
    }

    // region Hash

    @Test
    fun hashVerifiesOnlyTheRightPin() {
        val stored = PinHash.create("4711", iterations = 1_000)
        assertTrue(PinHash.verify("4711", stored))
        assertFalse(PinHash.verify("4712", stored))
        assertFalse(PinHash.verify("1174", stored))
        assertFalse(PinHash.verify("", stored))
    }

    @Test
    fun defaultIterationsRoundTrip() {
        val stored = PinHash.create("0000")
        assertTrue(stored.startsWith("v1:${PinHash.Iterations}:"))
        assertTrue(PinHash.verify("0000", stored))
        assertFalse(PinHash.verify("0001", stored))
    }

    @Test
    fun storesNoPlainPinAndSaltsEveryTime() {
        val a = PinHash.create("1234", iterations = 1_000)
        val b = PinHash.create("1234", iterations = 1_000)
        assertFalse(a.contains("1234"))
        // Gleiche PIN, anderes Salz: anderer gespeicherter Wert.
        assertNotEquals(a, b)
        assertTrue(PinHash.verify("1234", a))
        assertTrue(PinHash.verify("1234", b))
    }

    @Test
    fun onlyFourDigitsAreValid() {
        assertTrue(PinHash.valid("0815"))
        assertFalse(PinHash.valid("123"))
        assertFalse(PinHash.valid("12345"))
        assertFalse(PinHash.valid("12a4"))
        assertFalse(PinHash.valid("１２３４"))
        assertTrue(runCatching { PinHash.create("12") }.isFailure)
    }

    @Test
    fun brokenOrTamperedValuesNeverMatch() {
        val stored = PinHash.create("2580", iterations = 1_000)
        val parts = stored.split(':')
        assertFalse(PinHash.verify("2580", ""))
        assertFalse(PinHash.verify("2580", "2580"))
        assertFalse(PinHash.verify("2580", "v2:" + stored.removePrefix("v1:")))
        assertFalse(PinHash.verify("2580", "v1:x:${parts[2]}:${parts[3]}"))
        assertFalse(PinHash.verify("2580", "v1:0:${parts[2]}:${parts[3]}"))
        assertFalse(PinHash.verify("2580", "v1:${parts[1]}:${parts[2]}:AAAA"))
        assertFalse(PinHash.verify("2580", "v1:${parts[1]}:%%%:${parts[3]}"))
        // Andere Rundenzahl ergibt einen anderen Hash.
        assertFalse(PinHash.verify("2580", "v1:999:${parts[2]}:${parts[3]}"))
    }

    // endregion

    // region Sperre

    @Test
    fun locksForAMinuteAfterFiveFailures() {
        val attempts = PinAttempts()
        var now = 1_000_000L
        repeat(4) { i ->
            assertFalse(attempts.fail(now))
            assertEquals(4 - i, attempts.remaining)
        }
        assertEquals(0L, attempts.lockedFor(now))
        assertTrue(attempts.fail(now))
        assertEquals(60_000L, attempts.lockedFor(now))
        now += 59_000
        assertEquals(1_000L, attempts.lockedFor(now))
        // Während der Sperre zählt nichts weiter, die Sperre verlängert sich nicht.
        assertTrue(attempts.fail(now))
        assertEquals(1_000L, attempts.lockedFor(now))
        now += 1_000
        assertEquals(0L, attempts.lockedFor(now))
        // Danach wieder fünf Versuche.
        assertEquals(5, attempts.remaining)
        assertFalse(attempts.fail(now))
    }

    @Test
    fun rightPinResetsTheCounter() {
        val attempts = PinAttempts()
        repeat(4) { attempts.fail(0L) }
        attempts.succeed()
        assertEquals(5, attempts.remaining)
        repeat(4) { assertFalse(attempts.fail(0L)) }
    }

    @Test
    fun restoredLockoutStillHolds() {
        val attempts = PinAttempts(failures = 0, lockedUntil = 30_000L)
        assertEquals(20_000L, attempts.lockedFor(10_000L))
        assertTrue(attempts.fail(10_000L))
    }

    // endregion

    // region Was gesichert ist

    private val door = Device("lock.haustuer", "Haustür", "hall", DeviceKind.Lock, isOn = true)
    private val garage = Device("cover.garage", "Garagentor", "outside", DeviceKind.Blinds, isOn = false, level = 0, gate = true)
    private val blind = Device("cover.wohnzimmer", "Rollladen", "living", DeviceKind.Blinds, isOn = false, level = 0)

    @Test
    fun onlyUnlockingAndOpeningGatesAreSecured() {
        assertTrue(door.toggleOpensSecured())
        assertFalse(door.copy(isOn = false).toggleOpensSecured()) // absperren
        assertTrue(garage.toggleOpensSecured())
        assertFalse(garage.copy(isOn = true, level = 100).toggleOpensSecured()) // schließen
        assertFalse(blind.toggleOpensSecured())
        assertFalse(Device("light.x", "Licht", "living", DeviceKind.Light, isOn = false).toggleOpensSecured())

        assertTrue(garage.levelOpensSecured(30))
        assertFalse(garage.levelOpensSecured(0))
        val half = garage.copy(isOn = true, level = 50)
        assertTrue(half.levelOpensSecured(80))
        assertFalse(half.levelOpensSecured(20))
        assertFalse(blind.levelOpensSecured(100))
        assertEquals("Haustür aufschließen?", door.secureQuestion())
        assertEquals("Garagentor öffnen?", garage.secureQuestion())
    }

    @Test
    fun grantIsSingleUseAndExpires() {
        var now = 0L
        SecureActions.clock = { now }
        assertFalse(SecureActions.take("lock.haustuer"))
        SecureActions.grant("lock.haustuer")
        assertTrue(SecureActions.take("lock.haustuer"))
        assertFalse(SecureActions.take("lock.haustuer"))
        SecureActions.grant("lock.haustuer")
        now += 10_001
        assertFalse(SecureActions.take("lock.haustuer"))
    }

    private class Recorder : HomeRemote {
        val toggled = mutableListOf<String>()
        val levels = mutableListOf<Pair<String, Int>>()
        override fun toggle(device: Device) {
            // Wie HomeAssistant: Öffnen nur mit frischer Freigabe.
            if (device.toggleOpensSecured() && !SecureActions.take(device.id)) return
            toggled += device.id
        }
        override fun setLevel(device: Device, level: Int) {
            if (device.levelOpensSecured(level) && !SecureActions.take(device.id)) return
            levels += device.id to level
        }
        override fun setTarget(device: Device, target: Float) = Unit
        override fun activate(scene: Scene) = Unit
        override suspend fun setLights(ids: List<String>, on: Boolean, level: Int?) = Unit
        override suspend fun activateAndWait(scene: Scene) = Unit
    }

    private fun home(remote: Recorder) = HomeState().apply {
        replaceWith(remote, listOf(Room("hall", "Flur"), Room("outside", "Außen"), Room("living", "Wohnzimmer")), listOf(door, garage, blind), emptyList())
    }

    @Test
    fun unlockWaitsForApproval() {
        val remote = Recorder()
        val home = home(remote)
        home.toggle(door.id)
        assertTrue(remote.toggled.isEmpty())
        assertTrue(home.device(door.id)!!.isOn) // Kachel bleibt verriegelt
        assertEquals(door.id, SecureActions.request?.device?.id)
        SecureActions.approve()
        assertNull(SecureActions.request)
        assertEquals(listOf(door.id), remote.toggled)
        assertFalse(home.device(door.id)!!.isOn)
    }

    @Test
    fun cancelSendsNothingAndLockingNeedsNoApproval() {
        val remote = Recorder()
        val home = home(remote)
        home.toggle(garage.id)
        SecureActions.cancel()
        assertTrue(remote.toggled.isEmpty())
        assertFalse(home.device(garage.id)!!.isOn)

        home.updateDevice(door.copy(isOn = false))
        home.toggle(door.id) // absperren
        assertNull(SecureActions.request)
        assertEquals(listOf(door.id), remote.toggled)
    }

    @Test
    fun gateSliderAsksBeforeOpening() {
        val remote = Recorder()
        val home = home(remote)
        home.showLevel(listOf(garage.id, blind.id), 60)
        // Das Tor zeigt bis zur Freigabe keinen neuen Stand, der Rollladen sofort.
        assertEquals(0, home.device(garage.id)!!.level)
        assertEquals(60, home.device(blind.id)!!.level)
        home.sendLevel(listOf(garage.id, blind.id), 60)
        assertEquals(listOf(blind.id to 60), remote.levels)
        home.sendLevel(listOf(garage.id), 80) // ersetzt die offene Anfrage
        SecureActions.approve()
        assertEquals(listOf(blind.id to 60, garage.id to 80), remote.levels)
        assertNull(SecureActions.request)

        home.setLevel(garage.id, 90)
        assertEquals(garage.id, SecureActions.request?.device?.id)
    }

    @Test
    fun voiceNeverOpensGates() = kotlinx.coroutines.runBlocking {
        val home = home(Recorder())
        val refused = runCatching { home.controlCovers(listOf(garage.id), "open", null) }
        assertTrue(refused.isFailure)
        assertEquals(SecureActions.voiceRefusal(), refused.exceptionOrNull()?.message)
    }

    // endregion
}
