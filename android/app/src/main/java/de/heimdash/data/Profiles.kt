package de.heimdash.data

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.content.edit

/**
 * Eine Person im Haushalt. Wie bei HomeView bekommt jede ihren eigenen Startbildschirm mit Begrüßung.
 * [avatar] ist ein Bild aus den Ressourcen; ohne Bild zeigt der Kreis die Initialen auf [color].
 */
data class Profile(
    val id: String,
    val name: String,
    val color: Color,
    @DrawableRes val avatar: Int? = null,
    /**
     * Verweis auf den lokal gespeicherten Gesichtsabdruck für die Anmeldung per Kamera; `null`, solange
     * keiner eingelernt ist. Der Abdruck selbst verlässt das Gerät nie.
     */
    val faceSignature: String? = null,
) {
    val initials: String get() = name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1) }.uppercase()
}

/**
 * Neutrale Haushaltsansicht ohne persönliches Profil: niemand, eine unbekannte oder mehrere Personen vor dem Tablet.
 * Gehört nicht zu den wählbaren Profilen, damit die Profilwahl alle Personen als Chips zeigt.
 */
val HouseholdProfile = Profile("haushalt", "Zusammen", Color(0xFF8E8E93))

/** Wie das aktive Profil angemeldet wurde. */
enum class SignInSource { Manual, Face }

/**
 * Profile des Haushalts und wer gerade angemeldet ist. Fürs Erste lokale Demo-Profile; später meldet die
 * Gesichtserkennung über [signIn] mit [SignInSource.Face] an, ohne dass sich die Oberfläche ändert.
 */
class ProfileStore private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("profiles", Context.MODE_PRIVATE)

    val profiles: List<Profile> = demoProfiles

    var active by mutableStateOf(profiles.firstOrNull { it.id == prefs.getString(KEY_ACTIVE, null) } ?: profiles.first())
        private set

    var source by mutableStateOf(SignInSource.Manual)
        private set

    fun signIn(profile: Profile, via: SignInSource = SignInSource.Manual) {
        active = profile
        source = via
        prefs.edit { putString(KEY_ACTIVE, profile.id) }
    }

    /** Haushaltsansicht zeigen (Gesichtserkennung); wird nicht gespeichert, nach dem Neustart gilt das letzte Profil. */
    fun showHousehold() {
        active = HouseholdProfile
        source = SignInSource.Face
    }

    companion object {
        private const val KEY_ACTIVE = "active"
        private var instance: ProfileStore? = null

        /** Ein Speicher für die ganze App, damit alle Stellen dasselbe aktive Profil sehen. */
        fun of(context: Context): ProfileStore =
            instance ?: ProfileStore(context.applicationContext).also { instance = it }
    }
}

private val demoProfiles = listOf(
    Profile("anna", "Anna", Color(0xFFA77BFF)),
    Profile("jonas", "Jonas", Color(0xFFF2A93B)),
    Profile("lena", "Lena", Color(0xFFE5604D)),
    Profile("paul", "Paul", Color(0xFF3D8BE0)),
    Profile("mia", "Mia", Color(0xFF7DB55A)),
    Profile("karl", "Opa Karl", Color(0xFF3FA39A)),
)
