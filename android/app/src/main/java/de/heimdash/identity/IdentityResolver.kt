package de.heimdash.identity

import de.heimdash.tr
import de.heimdash.R

/** Was die Kamera gerade stabil sieht. */
sealed interface FacePresence {
    /** Gesichtserkennung aus, pausiert oder seit Kurzem kein Bild. */
    data object Off : FacePresence
    data object Nobody : FacePresence
    /** Jemand ist da, aber noch nicht stabil zugeordnet (unscharf, gedreht, wechselnde Treffer). */
    data object Unclear : FacePresence
    data object Unknown : FacePresence
    data object Several : FacePresence
    data class Known(val profileId: String) : FacePresence
}

enum class IdentitySource { Face, Voice, Manual }

/** Wer in einem Gespräch spricht; einmal pro Gespräch festgehalten und an den Sprachablauf gegeben. */
sealed interface ConversationIdentity {
    data class Identified(val profileId: String, val via: IdentitySource) : ConversationIdentity
    /** Unsicher: keine persönlichen Daten, sondern kurz nachfragen oder Profil wählen lassen. */
    data class Uncertain(val reason: String) : ConversationIdentity
}

/**
 * Kombiniert Gesicht, Stimme und manuelle Wahl:
 * 1. Ein stabil erkanntes bekanntes Gesicht hat Vorrang, auch vor einer abweichenden Stimme.
 * 2. Sonst gilt ein von Hand gewähltes Profil.
 * 3. Mehrere oder eine unbekannte Person vor der Kamera: unsicher, auch wenn die Stimme passt. Gesicht ist keine
 *    Sprechererkennung, die Stimme eines Gasts könnte sonst ein Profil öffnen.
 * 4. Ohne verwertbares Gesicht entscheidet die Stimme, aber nur, wenn ihr Vergleich sicher war ([voice] mit Profil,
 *    siehe [VoiceThresholds]).
 * 5. Sonst unsicher.
 */
object IdentityResolver {
    fun resolve(face: FacePresence, manualProfileId: String?, voice: FaceMatch?): ConversationIdentity = when {
        face is FacePresence.Known -> ConversationIdentity.Identified(face.profileId, IdentitySource.Face)
        manualProfileId != null -> ConversationIdentity.Identified(manualProfileId, IdentitySource.Manual)
        face == FacePresence.Several -> ConversationIdentity.Uncertain(tr(R.string.idr_several))
        face == FacePresence.Unknown -> ConversationIdentity.Uncertain(tr(R.string.idr_unknown))
        voice?.profileId != null -> ConversationIdentity.Identified(voice.profileId, IdentitySource.Voice)
        voice != null -> ConversationIdentity.Uncertain(tr(R.string.idr_voice_unsure))
        else -> ConversationIdentity.Uncertain(tr(R.string.idr_nobody))
    }
}

/**
 * Schwellen für die Stimme. Die Äußerung beim Wakeword ist nur etwa 2 s lang; mit 3D-Speaker ERes2Net lagen in einer
 * kleinen Stichprobe (sherpa-onnx-Testaufnahmen) gleiche Sprecher bei 2 s im Median bei 0,66, fremde höchstens bei
 * 0,38. Daher bewusst hoch und mit deutlichem Abstand zum zweitbesten Profil; am Gerät nachzustellen.
 */
object VoiceThresholds {
    const val Threshold = 0.60f
    const val Margin = 0.10f
    val matcher = FaceMatcher(Threshold, Margin)
}
