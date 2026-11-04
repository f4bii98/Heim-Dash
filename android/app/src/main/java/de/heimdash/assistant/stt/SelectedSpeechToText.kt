package de.heimdash.assistant.stt

import de.heimdash.assistant.Hearing
import de.heimdash.assistant.SpeechAvailability
import de.heimdash.assistant.SpeechToText
import de.heimdash.assistant.wake.WakeAudioFeed
import kotlinx.coroutines.flow.Flow

/**
 * Die in den Einstellungen gewählte Erkennung, bei jeder Anfrage neu gelesen. Fehlt der gewählten etwas, meldet sie
 * das selbst; gewechselt wird nie von allein.
 */
class SelectedSpeechToText(
    private val android: SpeechToText,
    private val sherpa: SpeechToText,
    private val cloud: SpeechToText = object : SpeechToText {
        override suspend fun availability() = de.heimdash.assistant.SpeechAvailability.MissingCloudKey
        override fun listen(): Flow<Hearing> = kotlinx.coroutines.flow.flowOf(Hearing.Error(de.heimdash.assistant.HearingError.CloudKeyMissing))
    },
    private val homeAssistant: SpeechToText = object : SpeechToText {
        override suspend fun availability() = de.heimdash.assistant.SpeechAvailability.HomeAssistantOffline
        override fun listen(): Flow<Hearing> = kotlinx.coroutines.flow.flowOf(Hearing.Error(de.heimdash.assistant.HearingError.HomeAssistantFailed))
    },
    private val engine: () -> SpeechEngine,
) : SpeechToText {
    private fun current() = when (engine()) {
        SpeechEngine.Android -> android
        SpeechEngine.HeimDash -> sherpa
        SpeechEngine.OpenAi -> cloud
        SpeechEngine.HomeAssistant -> homeAssistant
    }

    override suspend fun availability(): SpeechAvailability = current().availability()
    override fun listen(): Flow<Hearing> = current().listen()
    override fun listen(feed: WakeAudioFeed?): Flow<Hearing> = current().listen(feed)
    override fun download() = current().download()
}
