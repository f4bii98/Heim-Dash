package de.heimdash.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.edit
import de.heimdash.identity.PersonTemplates
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Eine Person im Haushalt. Wie bei HomeView bekommt jede ihren eigenen Startbildschirm mit Begrüßung.
 * [photo] verweist auf das verschlüsselte Profilbild in [ProfilePhotos]; ohne Bild zeigt der Kreis die Initialen auf [color].
 */
data class Profile(
    val id: String,
    val name: String,
    val color: Color,
    /** Wie HeimDash die Person anspricht, etwa „Guten Abend, Anni“. Leer heißt: der Name. */
    val nickname: String = "",
    val photo: String? = null,
    /** Hauptperson des Haushalts; höchstens eine. */
    val admin: Boolean = false,
    /** Kalender, die nur diese Person sieht ([CalendarSource.id]). */
    val calendars: Set<String> = emptySet(),
    /** Aus einem früheren Demo-Profil übernommen, weil schon Gesicht oder Stimme eingelernt war; Name noch prüfen. */
    val fromDemo: Boolean = false,
) {
    val displayName: String get() = nickname.trim().ifEmpty { name }
    val initials: String get() = name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1) }.uppercase()
}

/**
 * Neutrale Haushaltsansicht ohne persönliches Profil: niemand, eine unbekannte oder mehrere Personen vor dem Tablet.
 * Gehört nicht zu den wählbaren Profilen, damit die Profilwahl alle Personen als Chips zeigt.
 */
val HouseholdProfile = Profile("haushalt", "Zusammen", Color(0xFF8E8E93))

/** Wie das aktive Profil angemeldet wurde. */
enum class SignInSource { Manual, Face }

/** Farben für neue Personen, der Reihe nach vergeben. */
val ProfileColors = listOf(
    Color(0xFFA77BFF), Color(0xFFF2A93B), Color(0xFFE5604D), Color(0xFF3D8BE0),
    Color(0xFF7DB55A), Color(0xFF3FA39A), Color(0xFFE56BA6), Color(0xFF8E7CC3),
)

/** Wo Personenliste und aktives Profil liegen; auf dem Gerät SharedPreferences, im Test eine Map. */
interface ProfileStorage {
    fun load(key: String): String?
    fun save(key: String, value: String?)
}

/** Was außer der Liste noch zu einer Person gehört und beim Löschen mit weg muss. */
interface PersonData {
    /** Profile-IDs mit eingelernter Gesichts- oder Stimmvorlage, auch von älteren Modellen. */
    fun enrolledIds(): Set<String>
    fun forget(profileId: String)
    fun deletePhoto(name: String)
}

/**
 * Personen des Haushalts und wer gerade angemeldet ist. Liste, Reihenfolge und Spitznamen liegen lokal; die
 * Gesichtserkennung meldet über [signIn] mit [SignInSource.Face] an. Alle Methoden auf dem Hauptthread aufrufen.
 */
class ProfileStore internal constructor(
    private val storage: ProfileStorage,
    private val data: PersonData,
    /** Nach jeder Änderung an Liste oder aktivem Profil, etwa für persönliche Kalender. */
    private val onChanged: (ProfileStore) -> Unit = {},
) {
    var profiles: List<Profile> by mutableStateOf(load())
        private set

    var active by mutableStateOf(profiles.firstOrNull { it.id == storage.load(KEY_ACTIVE) } ?: profiles.firstOrNull() ?: HouseholdProfile)
        private set

    var source by mutableStateOf(SignInSource.Manual)
        private set

    init {
        onChanged(this)
    }

    /** Erster Start nach dem Update: Demo-Profile ohne Vorlagen fallen weg, siehe [migrateDemoProfiles]. */
    private fun load(): List<Profile> {
        storage.load(KEY_PEOPLE)?.let { text -> ProfileCodec.decode(text)?.let { return it } }
        return migrateDemoProfiles(data.enrolledIds()).also { storage.save(KEY_PEOPLE, ProfileCodec.encode(it)) }
    }

    fun byId(id: String): Profile? = profiles.firstOrNull { it.id == id }

    fun signIn(profile: Profile, via: SignInSource = SignInSource.Manual) {
        active = profile
        source = via
        storage.save(KEY_ACTIVE, profile.id)
        onChanged(this)
    }

    /** Haushaltsansicht zeigen (Gesichtserkennung); wird nicht gespeichert, nach dem Neustart gilt das letzte Profil. */
    fun showHousehold() {
        active = HouseholdProfile
        source = SignInSource.Face
        onChanged(this)
    }

    /** Neue Person am Ende der Liste; die erste wird Hauptperson. */
    fun add(name: String, nickname: String = ""): Profile {
        val used = profiles.map { it.color }.toSet()
        val profile = Profile(
            id = "p" + UUID.randomUUID().toString().replace("-", "").take(10),
            name = name.trim(),
            nickname = nickname.trim(),
            color = ProfileColors.firstOrNull { it !in used } ?: ProfileColors[profiles.size % ProfileColors.size],
            admin = profiles.none { it.admin },
        )
        persist(profiles + profile)
        // Bisher niemand da: die erste Person ist gleich angemeldet.
        if (active.id == HouseholdProfile.id && profiles.size == 1) signIn(profile)
        return profile
    }

    /** Ersetzt die Person mit derselben ID; ein Bearbeiten bestätigt übernommene Demo-Namen. */
    fun update(profile: Profile) {
        val old = byId(profile.id) ?: return
        val updated = profile.copy(name = profile.name.trim(), nickname = profile.nickname.trim(), fromDemo = false)
        if (old.photo != null && old.photo != updated.photo) data.deletePhoto(old.photo)
        persist(profiles.map { if (it.id == profile.id) updated else it })
    }

    /** Macht [id] zur einzigen Hauptperson. */
    fun makeAdmin(id: String) {
        if (byId(id) == null) return
        persist(profiles.map { it.copy(admin = it.id == id) })
    }

    /** Kalender [calendarId] gehört nur noch [profileId]; `null` gibt ihn wieder für alle frei. */
    fun assignCalendar(calendarId: String, profileId: String?) {
        persist(profiles.map { p -> p.copy(calendars = if (p.id == profileId) p.calendars + calendarId else p.calendars - calendarId) })
    }

    /** Verschiebt die Person um [by] Plätze. */
    fun move(id: String, by: Int) {
        val from = profiles.indexOfFirst { it.id == id }
        if (from < 0) return
        val to = (from + by).coerceIn(0, profiles.lastIndex)
        if (to == from) return
        persist(profiles.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** Person löschen samt Profilbild, Gesichts- und Stimmvorlage. */
    fun remove(id: String) {
        val profile = byId(id) ?: return
        data.forget(id)
        profile.photo?.let(data::deletePhoto)
        var rest = profiles - profile
        // Die Hauptperson geht an die nächste über, damit es immer eine gibt.
        if (profile.admin && rest.isNotEmpty()) rest = listOf(rest.first().copy(admin = true)) + rest.drop(1)
        persist(rest)
        if (active.id == id) {
            active = HouseholdProfile
            source = SignInSource.Manual
            storage.save(KEY_ACTIVE, null)
            onChanged(this)
        }
    }

    private fun persist(list: List<Profile>) {
        profiles = list
        storage.save(KEY_PEOPLE, ProfileCodec.encode(list))
        // Das angemeldete Profil mit aktualisieren, damit Avatar und Begrüßung neue Namen und Bilder zeigen.
        list.firstOrNull { it.id == active.id }?.let { active = it }
        onChanged(this)
    }

    companion object {
        internal const val KEY_ACTIVE = "active"
        internal const val KEY_PEOPLE = "people"
        private var instance: ProfileStore? = null

        /** Ein Speicher für die ganze App, damit alle Stellen dasselbe aktive Profil sehen. */
        fun of(context: Context): ProfileStore = instance ?: create(context.applicationContext).also { instance = it }

        private fun create(context: Context): ProfileStore {
            val prefs = context.getSharedPreferences("profiles", Context.MODE_PRIVATE)
            val main = Handler(Looper.getMainLooper())
            return ProfileStore(
                object : ProfileStorage {
                    override fun load(key: String) = prefs.getString(key, null)
                    override fun save(key: String, value: String?) = prefs.edit { if (value == null) remove(key) else putString(key, value) }
                },
                object : PersonData {
                    override fun enrolledIds() = PersonTemplates.enrolledIds(context)
                    override fun forget(profileId: String) = PersonTemplates.forget(context, profileId)
                    override fun deletePhoto(name: String) = ProfilePhotos.of(context).delete(name)
                },
                onChanged = { store ->
                    val owners = store.profiles.flatMap { p -> p.calendars.map { it to p.id } }.toMap()
                    val viewer = store.active.id
                    // Nachgereicht: Der Speicher entsteht oft beim Komponieren, dort keine fremden Zustände schreiben.
                    main.post { Calendars.setPersonal(owners, viewer) }
                },
            )
        }
    }
}

/**
 * Bis zu diesem Update gab es nur fest eingebaute Demo-Profile. Wer davon schon Gesicht oder Stimme eingelernt hat,
 * bleibt als Person erhalten und wird zum Umbenennen markiert; die übrigen verschwinden. Echte Vorlagen gehen so nie verloren.
 */
internal fun migrateDemoProfiles(enrolled: Set<String>): List<Profile> {
    val kept = DemoProfiles.filter { it.id in enrolled }.map { it.copy(fromDemo = true) }
    return kept.mapIndexed { i, p -> p.copy(admin = i == 0) }
}

/** Die früheren Demo-Profile; nur noch für die Übernahme beim ersten Start. */
internal val DemoProfiles = listOf(
    Profile("anna", "Anna", Color(0xFFA77BFF)),
    Profile("jonas", "Jonas", Color(0xFFF2A93B)),
    Profile("lena", "Lena", Color(0xFFE5604D)),
    Profile("paul", "Paul", Color(0xFF3D8BE0)),
    Profile("mia", "Mia", Color(0xFF7DB55A)),
    Profile("karl", "Opa Karl", Color(0xFF3FA39A)),
)

/** Personenliste als JSON; unabhängig von Android-Klassen außer org.json, damit es im Unit-Test läuft. */
internal object ProfileCodec {
    private const val Format = 1

    fun encode(profiles: List<Profile>): String = JSONObject()
        .put("format", Format)
        .put("people", JSONArray(profiles.map { p ->
            JSONObject()
                .put("id", p.id)
                .put("name", p.name)
                .put("nickname", p.nickname)
                .put("color", p.color.toArgb())
                .put("photo", p.photo ?: JSONObject.NULL)
                .put("admin", p.admin)
                .put("calendars", JSONArray(p.calendars.toList()))
                .put("fromDemo", p.fromDemo)
        }))
        .toString()

    /** `null`, wenn der Text beschädigt ist oder aus einem unbekannten Format stammt. */
    fun decode(text: String): List<Profile>? = runCatching {
        val root = JSONObject(text)
        if (root.getInt("format") != Format) return null
        val people = root.getJSONArray("people")
        List(people.length()) { i ->
            val o = people.getJSONObject(i)
            val calendars = o.optJSONArray("calendars")
            Profile(
                id = o.getString("id"),
                name = o.getString("name"),
                nickname = o.optString("nickname"),
                color = Color(o.getInt("color")),
                photo = if (o.isNull("photo")) null else o.getString("photo"),
                admin = o.optBoolean("admin"),
                calendars = calendars?.let { a -> List(a.length()) { a.getString(it) }.toSet() }.orEmpty(),
                fromDemo = o.optBoolean("fromDemo"),
            )
        }
    }.getOrNull()
}
