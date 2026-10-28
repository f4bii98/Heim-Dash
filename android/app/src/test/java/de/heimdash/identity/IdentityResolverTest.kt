package de.heimdash.identity

import de.heimdash.identity.ConversationIdentity.Identified
import de.heimdash.identity.ConversationIdentity.Uncertain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IdentityResolverTest {
    private val annaVoice = FaceMatch("anna", 0.7f, 0.2f)
    private val unsureVoice = FaceMatch(null, 0.5f, 0.3f)

    @Test
    fun knownFaceWinsEvenAgainstOtherVoice() {
        assertEquals(Identified("jonas", IdentitySource.Face), IdentityResolver.resolve(FacePresence.Known("jonas"), null, annaVoice))
        assertEquals(Identified("jonas", IdentitySource.Face), IdentityResolver.resolve(FacePresence.Known("jonas"), "anna", null))
    }

    @Test
    fun withoutFaceSureVoiceDecides() {
        for (face in listOf(FacePresence.Off, FacePresence.Nobody, FacePresence.Unclear)) {
            assertEquals(Identified("anna", IdentitySource.Voice), IdentityResolver.resolve(face, null, annaVoice))
        }
    }

    @Test
    fun unsureOrMissingVoiceWithoutFaceIsUncertain() {
        assertTrue(IdentityResolver.resolve(FacePresence.Nobody, null, unsureVoice) is Uncertain)
        assertTrue(IdentityResolver.resolve(FacePresence.Off, null, null) is Uncertain)
    }

    @Test
    fun severalOrUnknownFacesBlockVoice() {
        assertTrue(IdentityResolver.resolve(FacePresence.Several, null, annaVoice) is Uncertain)
        assertTrue(IdentityResolver.resolve(FacePresence.Unknown, null, annaVoice) is Uncertain)
    }

    @Test
    fun manualChoiceCountsWithoutKnownFace() {
        assertEquals(Identified("anna", IdentitySource.Manual), IdentityResolver.resolve(FacePresence.Several, "anna", null))
        assertEquals(Identified("anna", IdentitySource.Manual), IdentityResolver.resolve(FacePresence.Nobody, "anna", FaceMatch("jonas", 0.8f, 0f)))
    }

    @Test
    fun voiceThresholdNeedsScoreAndMargin() {
        val templates = listOf(
            FaceTemplate("anna", FaceVectors.normalize(floatArrayOf(1f, 0f, 0f)), 8),
            FaceTemplate("jonas", FaceVectors.normalize(floatArrayOf(0f, 1f, 0f)), 8),
        )
        val m = VoiceThresholds.matcher
        // Klar Anna: ~0,8
        assertEquals("anna", m.match(floatArrayOf(0.8f, 0.1f, 0.59f), templates).profileId)
        // Ähnlich genug für das Gesicht (0,5), für die kurze Stimme aber zu unsicher.
        assertNull(m.match(floatArrayOf(0.5f, 0.0f, 0.866f), templates).profileId)
        // Hoch, aber zu nah am zweitbesten Profil.
        assertNull(m.match(floatArrayOf(0.66f, 0.6f, 0.45f), templates).profileId)
        assertTrue(VoiceThresholds.Threshold > FaceStrictness.Normal.threshold)
    }
}
