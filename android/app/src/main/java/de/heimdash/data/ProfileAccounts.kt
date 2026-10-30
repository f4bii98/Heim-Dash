package de.heimdash.data

/** Einzelne verschlüsselte Einträge eines Kontospeichers; auf dem Gerät [SecretStore], im Test eine Map. */
interface AccountSlots {
    fun load(entry: String): String?
    fun save(entry: String, value: String)
    fun remove(entry: String)
}

/**
 * Musikkonten pro Person: Jede Person hat ihren eigenen Eintrag „account.<Profil-ID>“, das angemeldete Profil bestimmt,
 * welches Konto Musik-App, Kacheln und Sprache nutzen. Bis v0.4 gab es ein Konto für alle unter [Legacy].
 */
object ProfileAccounts {
    const val Legacy = "session"

    fun entry(profileId: String) = "account.$profileId"

    /**
     * Wessen Konto gilt. Die Haushaltsansicht (niemand oder mehrere vor dem Tablet) behält das bisherige Konto, damit die
     * Musik nicht abbricht, wenn jemand kurz aus dem Bild geht; ohne bisheriges Konto gilt die Hauptperson.
     */
    fun ownerFor(active: Profile, profiles: List<Profile>, current: String?): String? = when {
        active.id != HouseholdProfile.id -> active.id
        current != null && profiles.any { it.id == current } -> current
        else -> (profiles.firstOrNull { it.admin } ?: profiles.firstOrNull())?.id
    }

    /**
     * Das alte gemeinsame Konto geht an [owner] über, sofern diese Person noch keins hat; danach ist [Legacy] leer.
     * Ohne Person bleibt es liegen, bis es eine gibt.
     */
    fun migrate(slots: AccountSlots, owner: String?) {
        if (owner == null) return
        val old = slots.load(Legacy) ?: return
        if (slots.load(entry(owner)) == null) slots.save(entry(owner), old)
        slots.remove(Legacy)
    }
}

/** [SecretStore] als [AccountSlots]. */
fun SecretStore.slots() = object : AccountSlots {
    override fun load(entry: String) = this@slots.load(entry)
    override fun save(entry: String, value: String) = this@slots.save(value, entry)
    override fun remove(entry: String) = this@slots.remove(entry)
}
