package de.heimdash.identity

/** Was ein ausgewertetes Kamerabild zeigt. */
sealed interface Sighting {
    /** Kein Gesicht im Bild. */
    data object Nobody : Sighting
    /** Ein Gesicht, aber zu klein, gedreht, unscharf oder zu dunkel: zählt als anwesend, wird aber nicht zugeordnet. */
    data object Unclear : Sighting
    /** Mehrere Gesichter: keine Entscheidung nach dem größten Gesicht. */
    data object Several : Sighting
    /** Ein Gesicht, das zu keinem Profil sicher passt. */
    data object Unknown : Sighting
    data class Known(val profileId: String) : Sighting
}

/** Was die Oberfläche tun soll. */
sealed interface IdentityDecision {
    data class SignIn(val profileId: String) : IdentityDecision
    /** Neutrale Haushaltsansicht: niemand, unbekannt oder mehrere Personen. */
    data object Household : IdentityDecision
}

/**
 * Zeitliche Stabilisierung, damit ein einzelnes Bild nichts umschaltet:
 * - Profilwechsel erst nach [stableHits] gleichen Treffern in Folge, ohne Lücke über [maxGapMs]. Eine andere bekannte
 *   Person übernimmt dann sofort.
 * - Zur Haushaltsansicht erst [cooldownMs] nach dem letzten Wechsel, gegen Flackern.
 * - Unbekannt oder mehrere Personen (ebenso stabil): Haushaltsansicht.
 * - Niemand für [absentMs]: Haushaltsansicht; die Sperre nach manueller Wahl endet damit.
 * - Nach manueller Profilwahl schaltet die Kamera nicht um, bis die Person gegangen ist.
 *
 * Reine Logik ohne Android; Zeiten in Millisekunden einer monotonen Uhr.
 */
class IdentityTracker(
    private val stableHits: Int = 3,
    private val maxGapMs: Long = 1_500,
    private val cooldownMs: Long = 8_000,
    private val absentMs: Long = 15_000,
) {
    /** Was zuletzt entschieden oder manuell gewählt wurde; `null` nach dem Start. */
    var current: IdentityDecision? = null
        private set

    /** Manuell gewählt und die Person ist noch nicht gegangen. */
    var locked = false
        private set

    /** Was gerade stabil (mindestens `stableHits` gleiche Treffer in Folge) zu sehen ist, sonst `null`. */
    val stable: Sighting? get() = candidate.takeIf { hits >= stableHits }

    private var candidate: Sighting? = null
    private var hits = 0
    private var lastSightingAt = Long.MIN_VALUE
    private var lastFaceAt = Long.MIN_VALUE
    private var lastSwitchAt = Long.MIN_VALUE
    private var startedAt = Long.MIN_VALUE

    /** Profil von Hand gewählt: bis zur Abwesenheit keine automatischen Wechsel. */
    fun manual(profileId: String, nowMs: Long) {
        current = IdentityDecision.SignIn(profileId)
        locked = true
        lastFaceAt = nowMs
        lastSwitchAt = nowMs
        resetCandidate()
    }

    /** Neu anfangen, etwa wenn die Kamera nach einer Pause wieder läuft. Die Abwesenheitsfrist beginnt neu. */
    fun restart(nowMs: Long) {
        resetCandidate()
        startedAt = nowMs
        lastSightingAt = Long.MIN_VALUE
    }

    /** Ein ausgewertetes Bild. Gibt eine Entscheidung zurück, wenn sich die Ansicht ändern soll. */
    fun offer(sighting: Sighting, nowMs: Long): IdentityDecision? {
        if (startedAt == Long.MIN_VALUE) startedAt = nowMs
        if (lastSightingAt != Long.MIN_VALUE && nowMs - lastSightingAt > maxGapMs) resetCandidate()
        lastSightingAt = nowMs

        if (sighting == Sighting.Nobody) {
            resetCandidate()
            val since = if (lastFaceAt == Long.MIN_VALUE) startedAt else maxOf(lastFaceAt, startedAt)
            if (nowMs - since < absentMs) return null
            locked = false
            return decide(IdentityDecision.Household, nowMs, ignoreCooldown = true)
        }

        lastFaceAt = nowMs
        if (sighting == Sighting.Unclear) return null

        if (sighting == candidate) hits++ else {
            candidate = sighting
            hits = 1
        }
        if (hits < stableHits || locked) return null
        return when (sighting) {
            // Die stabilen Treffer schützen schon vor Fehlgriffen; wer neu vor dem Tablet steht, sieht sofort sein Profil.
            is Sighting.Known -> decide(IdentityDecision.SignIn(sighting.profileId), nowMs, ignoreCooldown = true)
            Sighting.Unknown, Sighting.Several -> decide(IdentityDecision.Household, nowMs)
            else -> null
        }
    }

    private fun decide(decision: IdentityDecision, nowMs: Long, ignoreCooldown: Boolean = false): IdentityDecision? {
        if (decision == current) return null
        if (!ignoreCooldown && sinceSwitch(nowMs) < cooldownMs) return null
        current = decision
        lastSwitchAt = nowMs
        return decision
    }

    private fun sinceSwitch(nowMs: Long) = if (lastSwitchAt == Long.MIN_VALUE) Long.MAX_VALUE else nowMs - lastSwitchAt

    private fun resetCandidate() {
        candidate = null
        hits = 0
    }
}
