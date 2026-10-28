package de.heimdash.identity

import android.content.Context
import de.heimdash.data.HouseholdProfile
import de.heimdash.data.ProfileStore
import de.heimdash.data.SignInSource
import de.heimdash.identity.voice.SpeakerIdentity

/** Bindeglied für den Sprachablauf: liest Gesicht, manuelle Wahl und Stimme und entscheidet mit [IdentityResolver]. */
object PersonIdentity {
    /** Einmal pro Gespräch aufrufen; die Stimme zur Wakeword-Äußerung wird dabei verbraucht. Hauptthread. */
    fun resolve(context: Context): ConversationIdentity {
        val profiles = ProfileStore.of(context)
        val manual = profiles.active.takeIf { profiles.source == SignInSource.Manual && it.id != HouseholdProfile.id }?.id
        return IdentityResolver.resolve(FaceIdentity.of(context).presence(), manual, SpeakerIdentity.of(context).takeVoice())
    }
}
