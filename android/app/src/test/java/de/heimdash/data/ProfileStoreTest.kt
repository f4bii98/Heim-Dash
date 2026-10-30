package de.heimdash.data

import androidx.compose.ui.graphics.Color
import de.heimdash.identity.FaceTemplateCodec
import de.heimdash.identity.FaceTemplateStore
import de.heimdash.identity.SealedStorage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileStoreTest {
    private class MemoryStorage : ProfileStorage {
        val values = mutableMapOf<String, String>()
        override fun load(key: String) = values[key]
        override fun save(key: String, value: String?) {
            if (value == null) values.remove(key) else values[key] = value
        }
    }

    private class MemorySealed : SealedStorage {
        var text: String? = null
        override fun load() = text
        override fun save(plain: String) { text = plain }
        override fun clear() { text = null }
    }

    /** Gesichts- und Stimmvorlagen wie auf dem Gerät, nur im RAM; dazu die Profilbilder als Namensliste. */
    private class Household {
        val face = MemorySealed()
        val voice = MemorySealed()
        val photos = mutableSetOf<String>()
        val faces get() = FaceTemplateStore(face, "face-1")
        val voices get() = FaceTemplateStore(voice, "voice-1")
        val data = object : PersonData {
            override fun enrolledIds() = listOfNotNull(face.text, voice.text).flatMap(FaceTemplateCodec::profileIds).toSet()
            override fun forget(profileId: String) {
                faces.remove(profileId)
                voices.remove(profileId)
            }
            override fun deletePhoto(name: String) { photos.remove(name) }
        }
    }

    private fun store(storage: ProfileStorage, household: Household = Household()) = ProfileStore(storage, household.data)

    @Test fun codecKeepsAllFields() {
        val people = listOf(
            Profile("p1", "Felix Beispiel", Color(0xFF3D8BE0), nickname = "Flix", photo = "abc", admin = true, calendars = setOf("ha:calendar.arbeit", "device:12")),
            Profile("p2", "Opa Karl", Color(0xFF3FA39A), fromDemo = true),
        )
        assertEquals(people, ProfileCodec.decode(ProfileCodec.encode(people)))
    }

    @Test fun codecRejectsGarbage() {
        assertNull(ProfileCodec.decode("anna,jonas"))
        assertNull(ProfileCodec.decode("""{"format":99,"people":[]}"""))
    }

    @Test fun displayNamePrefersNickname() {
        assertEquals("Flix", Profile("p", "Felix", Color.Red, nickname = " Flix ").displayName)
        assertEquals("Opa Karl", Profile("p", "Opa Karl", Color.Red).displayName)
        assertEquals("OK", Profile("p", "Opa Karl", Color.Red).initials)
    }

    @Test fun firstStartDropsDemoProfilesWithoutTemplates() {
        val storage = MemoryStorage().apply { values[ProfileStore.KEY_ACTIVE] = "jonas" }
        val s = store(storage)
        assertTrue(s.profiles.isEmpty())
        assertEquals(HouseholdProfile.id, s.active.id)
        // Die leere Liste ist gespeichert: Beim nächsten Start wird nicht erneut übernommen.
        assertEquals(emptyList<Profile>(), ProfileCodec.decode(storage.values.getValue(ProfileStore.KEY_PEOPLE)))
    }

    @Test fun firstStartKeepsDemoProfilesWithFaceOrVoice() {
        val household = Household()
        household.faces.put("anna", listOf(floatArrayOf(1f, 0f)))
        // Stimme eines älteren Modells zählt auch: Die Person gibt es wirklich.
        FaceTemplateStore(household.voice, "voice-0").put("karl", listOf(floatArrayOf(0f, 1f)))
        val storage = MemoryStorage().apply { values[ProfileStore.KEY_ACTIVE] = "karl" }
        val s = store(storage, household)
        assertEquals(listOf("anna", "karl"), s.profiles.map { it.id })
        assertTrue(s.profiles.all { it.fromDemo })
        assertEquals(listOf(true, false), s.profiles.map { it.admin })
        assertEquals("karl", s.active.id)
    }

    @Test fun migrationRunsOnlyOnce() {
        val household = Household()
        val storage = MemoryStorage()
        store(storage, household)
        household.faces.put("anna", listOf(floatArrayOf(1f, 0f)))
        assertTrue(store(storage, household).profiles.isEmpty())
    }

    @Test fun addPersistsAndSignsInFirstPerson() {
        val storage = MemoryStorage()
        val s = store(storage)
        val felix = s.add(" Felix ", "Flix")
        val lena = s.add("Lena")
        assertEquals("Felix", felix.name)
        assertTrue(felix.admin)
        assertFalse(lena.admin)
        assertNotEquals(felix.color, lena.color)
        assertNotEquals(felix.id, lena.id)
        assertEquals(felix.id, s.active.id)

        val reloaded = store(storage)
        assertEquals(listOf(felix, lena), reloaded.profiles)
        assertEquals(felix.id, reloaded.active.id)
    }

    @Test fun updateRefreshesActiveProfileAndConfirmsDemoName() {
        val household = Household().apply { faces.put("anna", listOf(floatArrayOf(1f))) }
        val s = store(MemoryStorage(), household)
        s.signIn(s.byId("anna")!!)
        s.update(s.byId("anna")!!.copy(name = "Felix", nickname = "Flix"))
        assertEquals("Flix", s.active.displayName)
        assertFalse(s.byId("anna")!!.fromDemo)
    }

    @Test fun replacingPhotoDeletesOldOne() {
        val household = Household()
        val s = store(MemoryStorage(), household)
        val p = s.add("Felix")
        household.photos += setOf("alt", "neu")
        s.update(p.copy(photo = "alt"))
        s.update(s.byId(p.id)!!.copy(photo = "neu"))
        assertEquals(setOf("neu"), household.photos)
    }

    @Test fun removeDeletesTemplatesAndPhoto() {
        val household = Household()
        val storage = MemoryStorage()
        val s = store(storage, household)
        val felix = s.add("Felix")
        val lena = s.add("Lena")
        household.faces.put(felix.id, listOf(floatArrayOf(1f, 0f)))
        household.faces.put(lena.id, listOf(floatArrayOf(0f, 1f)))
        household.voices.put(felix.id, listOf(floatArrayOf(1f, 1f)))
        household.photos += "bild"
        s.update(s.byId(felix.id)!!.copy(photo = "bild"))

        s.remove(felix.id)

        assertEquals(setOf(lena.id), household.faces.templates.keys)
        assertNull(household.voice.text)
        assertTrue(household.photos.isEmpty())
        assertEquals(HouseholdProfile.id, s.active.id)
        // Die Hauptperson geht an Lena über.
        assertTrue(s.byId(lena.id)!!.admin)
        assertEquals(listOf(lena.id), store(storage, household).profiles.map { it.id })
        assertNull(storage.values[ProfileStore.KEY_ACTIVE])
    }

    @Test fun removeWithOutdatedTemplatesDropsThem() {
        val household = Household()
        val s = store(MemoryStorage(), household)
        val felix = s.add("Felix")
        FaceTemplateStore(household.face, "face-0").put(felix.id, listOf(floatArrayOf(1f)))
        s.remove(felix.id)
        assertNull(household.face.text)
    }

    @Test fun moveAndAdmin() {
        val s = store(MemoryStorage())
        val a = s.add("A")
        val b = s.add("B")
        val c = s.add("C")
        s.move(c.id, -2)
        assertEquals(listOf(c.id, a.id, b.id), s.profiles.map { it.id })
        s.move(c.id, -1)
        assertEquals(listOf(c.id, a.id, b.id), s.profiles.map { it.id })
        s.makeAdmin(b.id)
        assertEquals(listOf(b.id), s.profiles.filter { it.admin }.map { it.id })
    }

    @Test fun calendarBelongsToOnePerson() {
        val s = store(MemoryStorage())
        val a = s.add("A")
        val b = s.add("B")
        s.assignCalendar("ha:calendar.arbeit", a.id)
        s.assignCalendar("ha:calendar.arbeit", b.id)
        assertEquals(emptySet<String>(), s.byId(a.id)!!.calendars)
        assertEquals(setOf("ha:calendar.arbeit"), s.byId(b.id)!!.calendars)
        s.assignCalendar("ha:calendar.arbeit", null)
        assertTrue(s.profiles.all { it.calendars.isEmpty() })
    }

    @Test fun onChangedSeesEveryChange() {
        var calls = 0
        val s = ProfileStore(MemoryStorage(), Household().data) { calls++ }
        val p = s.add("A")
        s.signIn(p)
        s.showHousehold()
        assertTrue(calls >= 4)
    }

    @Test fun templateIdsReadAcrossModelVersions() {
        val sealed = MemorySealed()
        FaceTemplateStore(sealed, "alt").put("anna", listOf(floatArrayOf(1f)))
        FaceTemplateStore(sealed, "alt").put("jonas", listOf(floatArrayOf(2f)))
        assertEquals(setOf("anna", "jonas"), FaceTemplateCodec.profileIds(sealed.text!!))
        assertEquals(emptySet<String>(), FaceTemplateCodec.profileIds("Unsinn"))
    }
}
