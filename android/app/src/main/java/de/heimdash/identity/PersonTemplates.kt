package de.heimdash.identity

import android.content.Context
import de.heimdash.data.SecretStore
import de.heimdash.identity.voice.SpeakerIdentity

/** Gesichts- und Stimmvorlagen einer Person, gemeinsam für Übernahme und Löschen. */
object PersonTemplates {
    fun faceSecrets(context: Context) = SecretStore(context, "face_templates", "heimdash_face_templates")
    fun voiceSecrets(context: Context) = SecretStore(context, "voice_templates", "heimdash_voice_templates")

    /** Liest die Vorlagen direkt, ohne Kamera oder Mikrofon anzufassen; zählt auch Vorlagen älterer Modelle. */
    fun enrolledIds(context: Context): Set<String> =
        listOf(faceSecrets(context), voiceSecrets(context)).flatMap { secrets ->
            secrets.load()?.let(FaceTemplateCodec::profileIds).orEmpty()
        }.toSet()

    fun forget(context: Context, profileId: String) {
        FaceIdentity.of(context).forget(profileId)
        SpeakerIdentity.of(context).forget(profileId)
    }
}
