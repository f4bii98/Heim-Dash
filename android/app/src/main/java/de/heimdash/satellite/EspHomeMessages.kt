package de.heimdash.satellite

/**
 * Die Nachrichten der ESPHome-API, die ein Sprachsatellit braucht (aus `api.proto` von aioesphomeapi). Das Tablet
 * ist dabei der „Server“ wie ein ESP32, Home Assistant der „Client“. Alles andere ignoriert der Satellit.
 */
object EspMsg {
    const val HelloRequest = 1
    const val HelloResponse = 2
    const val DisconnectRequest = 5
    const val DisconnectResponse = 6
    const val PingRequest = 7
    const val PingResponse = 8
    const val DeviceInfoRequest = 9
    const val DeviceInfoResponse = 10
    const val ListEntitiesRequest = 11
    const val ListEntitiesDoneResponse = 19
    const val SubscribeStatesRequest = 20
    const val HomeassistantActionRequest = 35
    const val ListEntitiesSelectResponse = 52
    const val SelectStateResponse = 53
    const val SelectCommandRequest = 54
    const val HomeassistantActionResponse = 130
    const val SubscribeVoiceAssistantRequest = 89
    const val VoiceAssistantRequest = 90
    const val VoiceAssistantResponse = 91
    const val VoiceAssistantEventResponse = 92
    const val VoiceAssistantAudio = 106
    const val VoiceAssistantAnnounceRequest = 119
    const val VoiceAssistantAnnounceFinished = 120
    const val VoiceAssistantConfigurationRequest = 121
    const val VoiceAssistantConfigurationResponse = 122
    const val VoiceAssistantSetConfiguration = 123
}

/**
 * API-Version, die der Satellit meldet. Ab 1.15 fragt Home Assistant die Fähigkeiten mit einer eigenen Nachricht ab;
 * mit 1.14 liest es sie aus [EspMsg.DeviceInfoResponse], das genügt hier.
 */
const val EspApiMajor = 1
const val EspApiMinor = 14

/** `VoiceAssistantFeature` aus aioesphomeapi. */
object VoiceFeature {
    const val VoiceAssistant = 1
    const val Speaker = 2
    const val ApiAudio = 4
    const val Timers = 8
    const val Announce = 16
    const val StartConversation = 32
}

/** `VoiceAssistantEvent`, so wie Home Assistant die Stufen der Pipeline meldet. */
object VoiceEvent {
    const val Error = 0
    const val RunStart = 1
    const val RunEnd = 2
    const val SttStart = 3
    const val SttEnd = 4
    const val IntentStart = 5
    const val IntentEnd = 6
    const val TtsStart = 7
    const val TtsEnd = 8
    const val WakeWordStart = 9
    const val WakeWordEnd = 10
    const val SttVadStart = 11
    const val SttVadEnd = 12
    const val IntentProgress = 100
}

/** So meldet sich das Tablet bei Home Assistant. */
data class SatelliteIdentity(
    /** Gerätename wie ein ESPHome-Hostname, etwa „heimdash-3fa2“; bleibt fest, sonst sieht HA ein neues Gerät. */
    val name: String,
    val friendlyName: String,
    /** Feste, zufällige MAC-Adresse („02:…“); Android verrät die echte nicht. HA erkennt das Gerät daran wieder. */
    val mac: String,
    val model: String,
    val manufacturer: String,
    val version: String,
)

/** Eine Meldung der Pipeline mit ihren Daten (Text, URL der Antwort, Fehlercode …). */
data class VoiceEventMessage(val type: Int, val data: Map<String, String>)

/** Durchsage aus Home Assistant (`assist_satellite.announce` oder `start_conversation`). */
data class AnnounceMessage(val mediaId: String, val text: String, val preannounceMediaId: String, val startConversation: Boolean)

/** Nachrichten bauen und lesen; reines Kotlin, damit es per Unit-Test prüfbar bleibt. */
object EspCodec {
    fun helloResponse(identity: SatelliteIdentity): ByteArray = ProtoWriter()
        .uint(1, EspApiMajor)
        .uint(2, EspApiMinor)
        .string(3, "HeimDash ${identity.version}")
        .string(4, identity.name)
        .toByteArray()

    fun deviceInfo(identity: SatelliteIdentity, features: Int): ByteArray = ProtoWriter()
        .string(2, identity.name)
        .string(3, identity.mac)
        // Eine aktuelle ESPHome-Version, damit Home Assistant keine Aktualisierung vorschlägt.
        .string(4, EsphomeVersion)
        .string(5, "HeimDash ${identity.version}")
        .string(6, identity.model)
        .string(8, "heimdash.tablet")
        .string(9, identity.version)
        .string(12, identity.manufacturer)
        .string(13, identity.friendlyName)
        .uint(17, features)
        .toByteArray()

    /** Welche Wakewords das Tablet kann und welches gerade aktiv ist; Home Assistant zeigt dafür eine Auswahl. */
    fun configuration(available: List<Pair<String, String>>, active: List<String>): ByteArray {
        val w = ProtoWriter()
        for ((id, label) in available) {
            w.message(1, ProtoWriter().string(1, id).string(2, label).string(3, "en"))
        }
        for (id in active) w.string(2, id)
        w.uint(3, 1)
        return w.toByteArray()
    }

    /** Pipeline starten (nach dem Wakeword) oder mit [start] = false abbrechen. */
    fun voiceRequest(start: Boolean, conversationId: String, wakeWordPhrase: String?): ByteArray = ProtoWriter()
        .bool(1, start)
        .string(2, conversationId)
        // Ohne Lautstärkefaktor würde Home Assistant mit 0 multiplizieren; ESPHome schickt 1.
        .message(4, ProtoWriter().float(3, 1f), always = true)
        .string(5, wakeWordPhrase)
        .toByteArray()

    fun audio(data: ByteArray, length: Int): ByteArray = ProtoWriter().bytes(1, data, 0, length).toByteArray()
    fun audioEnd(): ByteArray = ProtoWriter().bool(2, true).toByteArray()
    fun announceFinished(success: Boolean): ByteArray = ProtoWriter().bool(1, success).toByteArray()

    /** Antwort auf den Start: `true`, wenn Home Assistant die Pipeline angenommen hat. */
    fun parseVoiceResponse(payload: ByteArray): Boolean = protoFields(payload).none { it.number == 2 && it.bool }

    fun parseEvent(payload: ByteArray): VoiceEventMessage {
        var type = 0
        val data = LinkedHashMap<String, String>()
        for (f in protoFields(payload)) when (f.number) {
            1 -> type = f.int
            2 -> {
                val entry = protoFields(f.data ?: continue)
                val name = entry.firstOrNull { it.number == 1 }?.string ?: continue
                data[name] = entry.firstOrNull { it.number == 2 }?.string.orEmpty()
            }
        }
        return VoiceEventMessage(type, data)
    }

    fun parseAnnounce(payload: ByteArray): AnnounceMessage {
        val f = protoFields(payload)
        fun s(n: Int) = f.firstOrNull { it.number == n }?.string.orEmpty()
        return AnnounceMessage(s(1), s(2), s(3), f.any { it.number == 4 && it.bool })
    }

    /** Aus `VoiceAssistantSetConfiguration`: die gewählten Wakewords. */
    fun parseActiveWakeWords(payload: ByteArray): List<String> = protoFields(payload).filter { it.number == 1 }.map { it.string }

    /** Aus `SubscribeVoiceAssistantRequest`: ob Home Assistant zuhört. */
    fun parseSubscribe(payload: ByteArray): Boolean = protoFields(payload).any { it.number == 1 && it.bool }

    /** Select-Entität in Home Assistant, etwa „Ausgabe“; Kategorie „Konfiguration“ wie beim ReSpeaker. */
    fun listSelect(objectId: String, key: Int, name: String, icon: String, options: List<String>): ByteArray {
        val w = ProtoWriter()
            .string(1, objectId)
            .fixed32(2, key)
            .string(3, name)
            .string(5, icon)
        for (o in options) w.string(6, o)
        return w.uint(8, 1).toByteArray()
    }

    fun selectState(key: Int, state: String): ByteArray = ProtoWriter().fixed32(1, key).string(2, state).toByteArray()

    /** Aus `SelectCommandRequest`: Schlüssel der Entität und gewählte Option. */
    fun parseSelectCommand(payload: ByteArray): Pair<Int, String> {
        val f = protoFields(payload)
        return (f.firstOrNull { it.number == 1 }?.int ?: 0) to (f.firstOrNull { it.number == 2 }?.string.orEmpty())
    }

    /** Aktion in Home Assistant, etwa `media_player.play_media`; mit [callId] meldet HA Erfolg oder Fehler zurück. */
    fun action(service: String, data: Map<String, String>, callId: Int, templates: Map<String, String> = emptyMap()): ByteArray {
        val w = ProtoWriter().string(1, service)
        for ((k, v) in data) w.message(2, ProtoWriter().string(1, k).string(2, v))
        // Vorlagen rendert Home Assistant zu echten Werten, so lassen sich auch Wörterbücher übergeben („extra“).
        for ((k, v) in templates) w.message(3, ProtoWriter().string(1, k).string(2, v))
        return w.uint(6, callId).toByteArray()
    }

    /** Aus `HomeassistantActionResponse`: Aufruf-ID, Erfolg, Fehlermeldung. */
    fun parseActionResponse(payload: ByteArray): Triple<Int, Boolean, String> {
        val f = protoFields(payload)
        return Triple(
            f.firstOrNull { it.number == 1 }?.int ?: 0,
            f.any { it.number == 2 && it.bool },
            f.firstOrNull { it.number == 3 }?.string.orEmpty(),
        )
    }

    const val EsphomeVersion = "2026.10.0"
}
