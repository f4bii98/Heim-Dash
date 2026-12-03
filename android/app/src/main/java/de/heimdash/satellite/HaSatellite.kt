package de.heimdash.satellite

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.heimdash.assistant.AssistantState
import de.heimdash.assistant.ExternalTurn
import de.heimdash.assistant.wake.WakeAudioFeed
import de.heimdash.data.HomeAssistant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/** Zeigt ein Gespräch des Satelliten in der Sprachblase; HeimDash setzt das, solange die Oberfläche läuft. */
fun interface SatelliteHost {
    fun begin(feed: WakeAudioFeed?, block: suspend ExternalTurn.() -> Unit)
}

enum class SatelliteStatus { Off, Waiting, Connected }

/**
 * Das Tablet als Sprachsatellit von Home Assistant, wie ein ESP32 mit ESPHome (etwa ein ReSpeaker Lite): Es öffnet
 * Port 6053, meldet sich per mDNS als `_esphomelib._tcp`, und die ESPHome-Integration findet es von selbst.
 *
 * Das Wakeword erkennt weiter das Tablet. Nach einem Treffer geht das Audio ab dem Wort über dieselbe Verbindung an
 * die Pipeline des Satelliten in Home Assistant (Spracherkennung, Gesprächsagent, Sprachausgabe); die Antwort spielt
 * das Tablet von der URL ab, die Home Assistant schickt. Durchsagen (`assist_satellite.announce`) und
 * `start_conversation` kommen auf demselben Weg.
 *
 * Verbindung ohne Verschlüsselung, wie ein ESPHome-Gerät ohne `encryption:`; nur im Heimnetz. Ein Client zur Zeit.
 */
object HaSatellite {
    private const val Tag = "Satellite"
    const val Port = 6053
    private const val ServiceType = "_esphomelib._tcp"
    private const val Features = VoiceFeature.VoiceAssistant or VoiceFeature.ApiAudio or
        VoiceFeature.Announce or VoiceFeature.StartConversation
    /** 32 ms bei 16 kHz, 16 Bit: so groß wie die Blöcke eines ESPHome-Satelliten. */
    private const val ChunkBytes = 1024
    private const val ResponseTimeoutMs = 5_000L
    /** Höchstens so lange Audio schicken, falls Home Assistant das Satzende nicht meldet. */
    private const val ListenLimitMs = 15_000L
    private const val RunLimitMs = 90_000L
    private const val MaxRounds = 5
    /** So lange auf die Bestätigung von `media_player.play_media` warten, sonst spielt das Tablet. */
    private const val ActionTimeoutMs = 4_000L
    private const val OutputKey = 0x6F757470
    private const val TabletOutput = "Tablet"

    /** Grobe Sprechdauer einer Ansage auf dem Lautsprecher, bis wieder zugehört wird. */
    private fun speakingMs(text: String) = (text.length * 1_000L / 14 + 1_500L).coerceIn(2_500L, 60_000L)

    var status by mutableStateOf(SatelliteStatus.Off)
        private set
    /** Adresse von Home Assistant, solange verbunden. */
    var peer by mutableStateOf<String?>(null)
        private set
    var lastProblem by mutableStateOf<String?>(null)
        private set
    /** Warum der Raum nicht in Home Assistant ankam; `null`, wenn er stimmt oder es noch nicht versucht wurde. */
    var roomProblem by mutableStateOf<String?>(null)
        private set

    @Volatile var host: SatelliteHost? = null

    /** Solange ein Gespräch läuft; dann ruht das Wakeword, sonst hörte es die Antwort mit. */
    var busy by mutableStateOf(false)
        private set

    /** Wakewords für die Auswahl in Home Assistant: (ID, Name), und welches aktiv ist. */
    @Volatile var wakeWords: () -> Pair<List<Pair<String, String>>, String?> = { emptyList<Pair<String, String>>() to null }
    /** Home Assistant hat ein anderes Wakeword gewählt. */
    @Volatile var onSelectWakeWord: (String) -> Unit = {}

    private val background = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val main = Handler(Looper.getMainLooper())
    private lateinit var app: Context
    private var identity: SatelliteIdentity? = null
    private var server: ServerSocket? = null
    private var nsd: NsdManager.RegistrationListener? = null
    @Volatile private var connection: Connection? = null

    /** Schalter in den Spracheinstellungen. */
    var enabled by mutableStateOf(false)
        private set
    private var version = ""

    /** Lautsprecher in Home Assistant, die als Ausgabe zur Wahl stehen. */
    var speakers by mutableStateOf<List<SatelliteSpeaker>>(emptyList())
        private set
    /** Wo Antworten und Durchsagen laufen: Entität eines Lautsprechers, `null` = das Tablet. */
    var output by mutableStateOf<String?>(null)
        private set

    /** Lautstärke der Antworten auf dem Lautsprecher in Prozent, 0 = unverändert. */
    var volume by mutableStateOf(0)
        private set

    fun changeVolume(percent: Int) {
        volume = percent
        SatellitePrefs.setVolume(app, percent)
    }

    /** Beim Start von HeimDash: Schalter lesen und bei Bedarf den Server starten. */
    fun init(context: Context, appVersion: String) {
        version = appVersion
        app = context.applicationContext
        speakers = SatellitePrefs.speakers(app)
        volume = SatellitePrefs.volume(app)
        output = SatellitePrefs.output(app)?.takeIf { e -> speakers.any { it.entityId == e } }
        enabled = SatellitePrefs.enabled(context)
        if (enabled) start(context)
    }

    /** Ausgabe wählen, aus HeimDash oder aus Home Assistant (Select „Ausgabe“). */
    fun selectOutput(entityId: String?) {
        val e = entityId?.takeIf { id -> speakers.any { it.entityId == id } }
        output = e
        SatellitePrefs.setOutput(app, e)
        connection?.publishOutput()
    }

    /**
     * Lautsprecherliste ändern. Home Assistant liest die Optionen von „Ausgabe“ nur beim Verbinden; die Verbindung
     * wird deshalb neu aufgebaut, das geht in einer Sekunde.
     */
    fun updateSpeakers(list: List<SatelliteSpeaker>) {
        speakers = list
        SatellitePrefs.setSpeakers(app, list)
        if (output != null && list.none { it.entityId == output }) selectOutput(null)
        connection?.close()
    }

    /**
     * Den Raum aus HeimDash beim Gerät in Home Assistant eintragen, damit „Licht an“ auch als Satellit den richtigen
     * Raum trifft. Läuft beim Verbinden und wenn der Raum in HeimDash geändert wird.
     */
    fun syncRoom() {
        if (!enabled) return
        val id = identity ?: return
        background.launch {
            if (de.heimdash.data.HomeAssistant.status != de.heimdash.data.HaStatus.Connected) return@launch
            roomProblem = de.heimdash.data.HomeAssistant.assignDeviceArea(id.mac, de.heimdash.assistant.VoicePrefs.hereRoom(app))
        }
    }

    private fun outputName() = speakers.firstOrNull { it.entityId == output }?.name ?: TabletOutput

    fun setEnabled(context: Context, on: Boolean) {
        SatellitePrefs.setEnabled(context, on)
        enabled = on
        if (on) start(context) else stop()
    }

    /** Startet den Server; mehrfaches Aufrufen schadet nicht. */
    private fun start(context: Context) {
        if (server != null) return
        app = context.applicationContext
        val id = SatellitePrefs.identity(app, version)
        identity = id
        val socket = try {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(Port))
            }
        } catch (e: Exception) {
            Log.w(Tag, "Port $Port nicht frei", e)
            lastProblem = "Port $Port ist belegt"
            status = SatelliteStatus.Off
            return
        }
        server = socket
        status = SatelliteStatus.Waiting
        lastProblem = null
        Thread({ acceptLoop(socket) }, "HeimDash-Satellit").start()
        register(id)
        Log.i(Tag, "Satellit bereit auf Port $Port als ${id.name} (${id.mac})")
    }

    private fun stop() {
        unregister()
        runCatching { server?.close() }
        server = null
        connection?.close()
        connection = null
        status = SatelliteStatus.Off
        peer = null
    }

    /** IPv4 im WLAN, zum Hinzufügen von Hand („ESPHome“ → Host und Port 6053). */
    fun localAddress(): String? = runCatching {
        java.net.NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .sortedBy { if (it.name.startsWith("wlan")) 0 else 1 }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is java.net.Inet4Address && it.isSiteLocalAddress }
            ?.hostAddress
    }.getOrNull()

    /** Ob Home Assistant gerade verbunden ist und auf den Satelliten hört. */
    val ready get() = connection?.subscribed == true

    /**
     * Wakeword erkannt: Gespräch über Home Assistant führen. [feed] trägt das Audio ab dem Treffer; ohne öffnet der
     * Satellit das Mikrofon selbst, sobald der Wakeword-Recorder frei ist.
     */
    fun onWake(feed: WakeAudioFeed?, phrase: String) {
        val h = host ?: return run { feed?.close() }
        h.begin(feed) {
            val c = connection
            if (c == null || !c.subscribed) {
                show(AssistantState.Failed(null, "Home Assistant ist nicht mit dem Satelliten verbunden"))
                delay(3_000)
                return@begin
            }
            c.converse(this, feed, phrase, "")
        }
    }

    /** Ohne Wakeword zuhören, etwa nach dem Herunterziehen der Sprachblase. */
    fun listen() {
        val h = host ?: return
        h.begin(null) {
            val c = connection
            if (c == null || !c.subscribed) {
                show(AssistantState.Failed(null, "Home Assistant ist nicht mit dem Satelliten verbunden"))
                delay(3_000)
                return@begin
            }
            startTone()
            c.converse(this, null, null, "")
        }
    }

    // region Server

    private fun acceptLoop(socket: ServerSocket) {
        while (!socket.isClosed) {
            val client = try { socket.accept() } catch (e: Exception) { break }
            val id = identity ?: break
            // Ohne Schlüssel im Protokoll: nur Home Assistant selbst darf verbinden, sonst könnte jedes Gerät im WLAN
            // per Durchsage mit start_conversation das Mikrofon öffnen. Läuft auf diesem Thread, nicht auf Main.
            val from = client.inetAddress
            if (!SatellitePeers.allowed(from)) {
                Log.w(Tag, "Verbindung von ${from?.hostAddress} abgelehnt: nicht die Adresse von Home Assistant")
                runCatching { client.close() }
                main.post { lastProblem = "Verbindung von ${from?.hostAddress} abgelehnt (nicht Home Assistant)" }
                continue
            }
            // Ein neuer Client ersetzt den alten, etwa nach einem Neustart von Home Assistant.
            connection?.close()
            val c = Connection(client, id)
            connection = c
            Thread({ c.run() }, "HeimDash-Satellit-Verbindung").start()
        }
    }

    private fun register(id: SatelliteIdentity) {
        val manager = app.getSystemService(NsdManager::class.java) ?: return
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) { Log.d(Tag, "mDNS: ${info.serviceName}") }
            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) { Log.w(Tag, "mDNS fehlgeschlagen: $errorCode") }
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
        }
        val info = NsdServiceInfo().apply {
            serviceName = id.name
            serviceType = ServiceType
            port = Port
            // Wie ESPHome; Home Assistant braucht vor allem „mac“ (klein, ohne Doppelpunkte).
            setAttribute("mac", id.mac.replace(":", "").lowercase())
            setAttribute("version", EspCodec.EsphomeVersion)
            setAttribute("friendly_name", id.friendlyName)
            setAttribute("platform", "Android")
            setAttribute("board", id.model)
            setAttribute("network", "wifi")
            setAttribute("project_name", "heimdash.tablet")
            setAttribute("project_version", id.version)
        }
        runCatching { manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onSuccess { nsd = listener }
            .onFailure { Log.w(Tag, "mDNS nicht möglich", it) }
    }

    private fun unregister() {
        val listener = nsd ?: return
        nsd = null
        runCatching { app.getSystemService(NsdManager::class.java)?.unregisterService(listener) }
    }

    // endregion

    /** Ein Lauf der Pipeline: Antwort auf den Start und die Meldungen bis zum Ende. */
    private class Run {
        val accepted = CompletableDeferred<Boolean>()
        val events = Channel<VoiceEventMessage>(Channel.UNLIMITED)
    }

    private class Turn(val transcript: String, val conversationId: String, val continueConversation: Boolean)

    private class Connection(private val socket: Socket, private val id: SatelliteIdentity) {
        private val input: InputStream = BufferedInputStream(socket.getInputStream())
        private val output: OutputStream = BufferedOutputStream(socket.getOutputStream())
        private val closed = AtomicBoolean(false)
        private val writer = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "HeimDash-Satellit-Senden") }
        @Volatile var subscribed = false
        private val pendingActions = java.util.concurrent.ConcurrentHashMap<Int, CompletableDeferred<Boolean>>()
        private val nextCall = java.util.concurrent.atomic.AtomicInteger(1)
        @Volatile private var run: Run? = null
        private val address = socket.inetAddress?.hostAddress

        fun run() {
            socket.tcpNoDelay = true
            Log.i(Tag, "Verbindung von $address")
            try {
                while (!closed.get()) {
                    val frame = EspHomeFraming.read(input) ?: break
                    handle(frame)
                }
            } catch (e: Exception) {
                if (!closed.get()) Log.w(Tag, "Verbindung beendet: ${e.message}")
            } finally {
                close()
            }
        }

        fun close() {
            if (!closed.compareAndSet(false, true)) return
            subscribed = false
            writer.shutdown()
            runCatching { socket.close() }
            run?.accepted?.complete(false)
            run?.events?.close()
            pendingActions.values.forEach { it.complete(false) }
            if (connection === this) {
                connection = null
                main.post {
                    if (connection == null && server != null) status = SatelliteStatus.Waiting
                    if (connection == null) peer = null
                }
            }
            Log.i(Tag, "Verbindung zu $address geschlossen")
        }

        /**
         * Schreibt auf einem eigenen Thread, in Aufrufreihenfolge: Gesendet wird auch vom Hauptthread (Ende einer
         * Durchsage), und Android verbietet dort Netzwerkzugriffe.
         */
        private fun send(type: Int, payload: ByteArray) {
            if (closed.get()) return
            runCatching {
                writer.execute {
                    if (closed.get()) return@execute
                    try {
                        EspHomeFraming.write(output, type, payload)
                        output.flush()
                    } catch (e: Exception) {
                        Log.w(Tag, "Senden fehlgeschlagen: $e")
                        close()
                    }
                }
            }
        }

        private fun handle(frame: EspHomeFrame) {
            when (frame.type) {
                EspMsg.HelloRequest -> send(EspMsg.HelloResponse, EspCodec.helloResponse(id))
                EspMsg.DeviceInfoRequest -> send(EspMsg.DeviceInfoResponse, EspCodec.deviceInfo(id, Features))
                // Eigene Entität ist nur „Ausgabe“; Pipeline- und Wakeword-Auswahl legt Home Assistant selbst an.
                EspMsg.ListEntitiesRequest -> {
                    val options = listOf(TabletOutput) + speakers.map { it.name }
                    send(EspMsg.ListEntitiesSelectResponse, EspCodec.listSelect("ausgabe", OutputKey, "Ausgabe", "mdi:speaker", options))
                    send(EspMsg.ListEntitiesDoneResponse, ByteArray(0))
                }
                EspMsg.SubscribeStatesRequest -> publishOutput()
                EspMsg.SelectCommandRequest -> {
                    val (key, option) = EspCodec.parseSelectCommand(frame.payload)
                    if (key == OutputKey) main.post {
                        Log.i(Tag, "Home Assistant wählt Ausgabe $option")
                        selectOutput(speakers.firstOrNull { it.name == option }?.entityId)
                    }
                }
                EspMsg.HomeassistantActionResponse -> {
                    val (call, success, error) = EspCodec.parseActionResponse(frame.payload)
                    if (!success) Log.w(Tag, "Aktion $call fehlgeschlagen: $error")
                    pendingActions.remove(call)?.complete(success)
                }
                EspMsg.PingRequest -> send(EspMsg.PingResponse, ByteArray(0))
                EspMsg.DisconnectRequest -> {
                    send(EspMsg.DisconnectResponse, ByteArray(0))
                    close()
                }
                EspMsg.SubscribeVoiceAssistantRequest -> {
                    subscribed = EspCodec.parseSubscribe(frame.payload)
                    val on = subscribed
                    main.post {
                        if (connection !== this) return@post
                        status = if (on) SatelliteStatus.Connected else SatelliteStatus.Waiting
                        peer = if (on) address else null
                        lastProblem = null
                        // Beim ersten Verbinden legt Home Assistant das Gerät gerade erst an; kurz warten.
                        if (on) main.postDelayed({ syncRoom() }, 3_000)
                    }
                    Log.i(Tag, if (subscribed) "Home Assistant hört auf den Satelliten" else "Home Assistant hört nicht mehr zu")
                }
                EspMsg.VoiceAssistantConfigurationRequest -> {
                    val (words, active) = wakeWords()
                    send(EspMsg.VoiceAssistantConfigurationResponse, EspCodec.configuration(words, listOfNotNull(active)))
                }
                EspMsg.VoiceAssistantSetConfiguration -> EspCodec.parseActiveWakeWords(frame.payload).firstOrNull()?.let { word ->
                    Log.i(Tag, "Home Assistant wählt Wakeword $word")
                    onSelectWakeWord(word)
                }
                EspMsg.VoiceAssistantResponse -> run?.accepted?.complete(EspCodec.parseVoiceResponse(frame.payload))
                EspMsg.VoiceAssistantEventResponse -> {
                    val event = EspCodec.parseEvent(frame.payload)
                    Log.d(Tag, "Ereignis ${event.type} ${event.data}")
                    run?.events?.trySend(event)
                }
                EspMsg.VoiceAssistantAnnounceRequest -> announce(EspCodec.parseAnnounce(frame.payload))
                // Hallo, Zeit, Zustände, Logs, Dienste: braucht der Satellit nicht.
                else -> Unit
            }
        }

        fun publishOutput() = send(EspMsg.SelectStateResponse, EspCodec.selectState(OutputKey, outputName()))

        /**
         * Lässt Home Assistant [url] auf dem Lautsprecher [entityId] abspielen (`media_player.play_media` als Ansage).
         * Das Ergebnis meldet HA zurück; ist die Option „Aktionen erlauben“ aus, kommt nichts.
         */
        private fun playOnSpeaker(entityId: String, url: String): CompletableDeferred<Boolean> {
            val call = nextCall.getAndIncrement()
            val done = CompletableDeferred<Boolean>()
            pendingActions[call] = done
            val absolute = HomeAssistant.absoluteUrl(url) ?: url
            Log.i(Tag, "Antwort auf $entityId: ${loggable(absolute)}")
            send(EspMsg.HomeassistantActionRequest, EspCodec.action(
                "media_player.play_media",
                mapOf("entity_id" to entityId, "media_content_id" to absolute, "media_content_type" to "music", "announce" to "true"),
                call,
                // Sonos spielt Ansagen mit eigener Lautstärke (0–100), ohne die der Musik zu ändern.
                templates = volume.takeIf { it > 0 }?.let { mapOf("extra" to "{{ {'volume': $it} }}") } ?: emptyMap(),
            ))
            return done
        }

        /** Wartet auf die Bestätigung; `false` heißt: auf dem Tablet abspielen. */
        private suspend fun confirmed(request: CompletableDeferred<Boolean>): Boolean {
            val ok = withTimeoutOrNull(ActionTimeoutMs) { request.await() } ?: false
            if (!ok) Log.w(Tag, "Lautsprecher nicht bestätigt, Tablet spielt. In HA beim Gerät „Aktionen erlauben“ einschalten?")
            return ok
        }

        /** Durchsage: abspielen, dann melden; mit `start_conversation` danach zuhören. */
        private fun announce(message: AnnounceMessage) {
            Log.i(Tag, "Durchsage: ${message.text.ifBlank { loggable(message.mediaId) }}")
            val h = host
            if (h == null) {
                // Ohne Oberfläche (HeimDash im Hintergrund): trotzdem abspielen.
                background.launch {
                    try {
                        playAnnouncement(message)
                    } finally {
                        send(EspMsg.VoiceAssistantAnnounceFinished, EspCodec.announceFinished(true))
                    }
                }
                return
            }
            h.begin(null) {
                busy = true
                try {
                    show(AssistantState.Done("", message.text.ifBlank { "Durchsage" }, answer = true))
                    playAnnouncement(message)
                } finally {
                    // Auch bei Abbruch melden, sonst wartet Home Assistant bis zum Zeitlimit.
                    send(EspMsg.VoiceAssistantAnnounceFinished, EspCodec.announceFinished(true))
                    busy = false
                }
                if (message.startConversation && subscribed) {
                    startTone()
                    converse(this, null, null, "")
                }
            }
        }

        private suspend fun playAnnouncement(message: AnnounceMessage) {
            val speaker = HaSatellite.output
            if (speaker != null && message.mediaId.isNotBlank()) {
                // Der Lautsprecher kündigt selbst an (Musik leiser); der Vorton bleibt dort weg.
                if (confirmed(playOnSpeaker(speaker, message.mediaId))) {
                    delay(speakingMs(message.text.ifBlank { "Durchsage" }))
                    return
                }
            }
            if (message.preannounceMediaId.isNotBlank()) playUrl(message.preannounceMediaId)
            if (message.mediaId.isNotBlank()) playUrl(message.mediaId)
        }

        /** Gespräch mit Folgefragen, solange Home Assistant eine Antwort erwartet (`continue_conversation`). */
        suspend fun converse(ui: ExternalTurn, firstFeed: WakeAudioFeed?, phrase: String?, conversationId: String) {
            var feed = firstFeed
            var wake = phrase
            var conversation = conversationId
            busy = true
            try {
                for (round in 0 until MaxRounds) {
                    if (round > 0) ui.startTone()
                    Log.d(Tag, "Lauf ${round + 1} startet" + if (feed != null) " mit Audio ab dem Wakeword" else "")
                    val result = turn(ui, feed, wake, conversation)
                    feed?.closeAndAwait()
                    feed = null
                    wake = null
                    Log.d(Tag, "Lauf ${round + 1} fertig: " + when {
                        result == null -> "Fehler"
                        result.continueConversation -> "Home Assistant erwartet eine Antwort"
                        else -> "Ende"
                    })
                    if (result == null || !result.continueConversation || !subscribed) return
                    conversation = result.conversationId
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                Log.d(Tag, "Gespräch abgebrochen")
                throw e
            } finally {
                busy = false
            }
        }

        /** Ein Lauf: Start melden, Audio schicken bis zum Satzende, Antwort zeigen und abspielen. */
        private suspend fun turn(ui: ExternalTurn, feed: WakeAudioFeed?, phrase: String?, conversationId: String): Turn? {
            val r = Run()
            run = r
            var finished = false
            try {
                send(EspMsg.VoiceAssistantRequest, EspCodec.voiceRequest(true, conversationId, phrase))
                val accepted = withTimeoutOrNull(ResponseTimeoutMs) { r.accepted.await() } ?: false
                if (!accepted) {
                    ui.show(AssistantState.Failed(null, "Home Assistant hat den Satelliten nicht angenommen"))
                    finished = true
                    return null
                }
                ui.show(AssistantState.Listening())
                val streaming = AtomicBoolean(true)
                var transcript = ""
                var speech = ""
                var url: String? = null
                var nextConversation = conversationId
                var again = false
                var problem: String? = null
                // Ausgabe für diesen Lauf festhalten; wechselt sie mittendrin, gilt der nächste Lauf.
                val speaker = HaSatellite.output
                var remote: CompletableDeferred<Boolean>? = null
                var streamUrl: String? = null
                coroutineScope {
                    val mic = launch(Dispatchers.IO) { stream(feed, streaming) }
                    withTimeoutOrNull(RunLimitMs) {
                        for (event in r.events) {
                            when (event.type) {
                                VoiceEvent.RunStart -> streamUrl = event.data["url"]
                                // Die Antwort entsteht noch: Der Lautsprecher kann den Strom schon jetzt holen.
                                VoiceEvent.IntentProgress -> if (speaker != null && remote == null && event.data["tts_start_streaming"] == "1") {
                                    streamUrl?.let { remote = playOnSpeaker(speaker, it) }
                                }
                                VoiceEvent.SttVadStart -> ui.show(AssistantState.Listening(hearing = true))
                                VoiceEvent.SttVadEnd -> stopStreaming(streaming)
                                VoiceEvent.SttEnd -> {
                                    stopStreaming(streaming)
                                    transcript = event.data["text"].orEmpty()
                                    ui.show(AssistantState.Working(transcript))
                                }
                                VoiceEvent.IntentEnd -> {
                                    speech = event.data["speech"].orEmpty()
                                    nextConversation = event.data["conversation_id"] ?: nextConversation
                                    again = event.data["continue_conversation"] == "1"
                                }
                                VoiceEvent.TtsEnd -> {
                                    url = event.data["url"]
                                    if (speaker != null && remote == null) url?.let { remote = playOnSpeaker(speaker, it) }
                                }
                                VoiceEvent.Error -> {
                                    stopStreaming(streaming)
                                    problem = errorText(event.data["code"].orEmpty(), event.data["message"].orEmpty())
                                }
                                VoiceEvent.RunEnd -> break
                            }
                        }
                    }
                    stopStreaming(streaming)
                    mic.cancel()
                }
                finished = true
                problem?.let {
                    ui.show(AssistantState.Failed(transcript.ifBlank { null }, it))
                    return null
                }
                if (speech.isNotBlank()) ui.show(AssistantState.Done(transcript, speech, answer = true))
                val answer = url
                if (answer != null) {
                    val onSpeaker = remote?.let { confirmed(it) } == true
                    // Auf dem Lautsprecher: ungefähr abwarten, bis die Antwort gesprochen ist, sonst hörte eine
                    // Rückfrage schon während der Ansage zu.
                    ui.speaking(true, replyNext = again)
                    try {
                        if (onSpeaker) delay(speakingMs(speech)) else playUrl(answer)
                    } finally {
                        ui.speaking(false, replyNext = again)
                    }
                    send(EspMsg.VoiceAssistantAnnounceFinished, EspCodec.announceFinished(true))
                }
                return Turn(transcript, nextConversation, again)
            } finally {
                run = null
                r.events.close()
                // Abgebrochen (Blase geschlossen): Lauf in Home Assistant ebenfalls beenden.
                if (!finished) withContext(NonCancellable) { send(EspMsg.VoiceAssistantRequest, EspCodec.voiceRequest(false, "", null)) }
            }
        }

        private fun stopStreaming(streaming: AtomicBoolean) {
            if (streaming.getAndSet(false)) send(EspMsg.VoiceAssistantAudio, EspCodec.audioEnd())
        }

        /** Audio in Blöcken an Home Assistant, aus der Pipe des Wakewords oder vom eigenen Recorder. */
        @SuppressLint("MissingPermission")
        private suspend fun stream(feed: WakeAudioFeed?, streaming: AtomicBoolean) {
            val buffer = ByteArray(ChunkBytes)
            val until = System.currentTimeMillis() + ListenLimitMs
            if (feed != null) {
                val pipe = FileInputStream(feed.readSide.fileDescriptor)
                // Der Vorlauf vor dem Treffer gehört zum Wakeword; Home Assistant soll nur den Befehl hören.
                var skip = feed.preRollMs * 32L
                try {
                    while (skip > 0) {
                        val n = pipe.read(buffer, 0, minOf(buffer.size.toLong(), skip).toInt())
                        if (n < 0) return
                        skip -= n
                    }
                    while (streaming.get() && currentCoroutineContext().isActive && System.currentTimeMillis() < until) {
                        val n = readFully(pipe, buffer)
                        if (n <= 0) break
                        send(EspMsg.VoiceAssistantAudio, EspCodec.audio(buffer, n))
                    }
                } catch (e: Exception) {
                    Log.d(Tag, "Pipe zu: ${e.message}")
                } finally {
                    // Der Wakeword-Recorder hört auf und gibt das Mikrofon frei.
                    feed.close()
                }
            } else {
                val recorder = openRecorder() ?: return run {
                    Log.w(Tag, "Mikrofon nicht verfügbar")
                    stopStreaming(streaming)
                }
                try {
                    recorder.startRecording()
                    while (streaming.get() && currentCoroutineContext().isActive && System.currentTimeMillis() < until) {
                        val n = recorder.read(buffer, 0, buffer.size)
                        if (n < 0) break
                        if (n > 0) send(EspMsg.VoiceAssistantAudio, EspCodec.audio(buffer, n))
                    }
                } finally {
                    runCatching { recorder.stop() }
                    recorder.release()
                }
            }
            // Zeitlimit oder Pipe zu: Home Assistant soll mit dem Bisherigen weitermachen.
            stopStreaming(streaming)
        }

        private fun readFully(input: InputStream, buffer: ByteArray): Int {
            var read = 0
            while (read < buffer.size) {
                val n = input.read(buffer, read, buffer.size - read)
                if (n < 0) return if (read > 0) read else -1
                read += n
            }
            return read
        }

        /** Der Wakeword-Recorder gibt das Mikrofon gerade erst frei; ein paar Versuche abwarten. */
        @SuppressLint("MissingPermission")
        private suspend fun openRecorder(): AudioRecord? {
            repeat(10) {
                val min = AudioRecord.getMinBufferSize(16_000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                val r = runCatching {
                    AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16_000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, ChunkBytes * 4))
                }.getOrNull()
                if (r != null && r.state == AudioRecord.STATE_INITIALIZED) {
                    de.heimdash.assistant.TabletSpeaker.input()?.let { r.setPreferredDevice(it) }
                    return r
                }
                r?.release()
                delay(100)
            }
            return null
        }
    }

    private fun errorText(code: String, message: String): String = when (code) {
        "stt-no-text-recognized" -> "Ich habe nichts verstanden"
        "no_wake_word" -> "Kein Wakeword erkannt"
        "pipeline-not-found" -> "In Home Assistant ist keine Pipeline für den Satelliten eingestellt"
        else -> message.ifBlank { "Home Assistant meldet einen Fehler ($code)" }
    }

    /** URL fürs Log ohne Abfrage: signierte HA-URLs (`authSig=…`) gehören nicht in die Logs. */
    private fun loggable(url: String) = url.substringBefore('?').let { if (it.length < url.length) "$it?…" else it }

    /** Höchstens so lange spielt eine Antwort oder Durchsage, falls der Player weder Ende noch Fehler meldet. */
    private const val PlayLimitMs = 180_000L

    /** Spielt die Antwort oder Durchsage von Home Assistant; wartet bis zum Ende, höchstens [PlayLimitMs]. */
    private suspend fun playUrl(path: String): Boolean {
        val url = HomeAssistant.absoluteUrl(path) ?: return false
        return withTimeoutOrNull(PlayLimitMs) { play(url) } ?: run {
            Log.w(Tag, "Wiedergabe nach ${PlayLimitMs / 1000} s abgebrochen: ${loggable(url)}")
            false
        }
    }

    private suspend fun play(url: String): Boolean {
        return withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val player = MediaPlayer()
                fun finish(ok: Boolean) {
                    runCatching { player.release() }
                    if (cont.isActive) cont.resume(ok)
                }
                try {
                    player.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build(),
                    )
                    player.setDataSource(url)
                    // Antworten auf dem Tablet gehen an den eingebauten Lautsprecher, nicht an Bluetooth.
                    de.heimdash.assistant.TabletSpeaker.output()?.let { player.setPreferredDevice(it) }
                    player.setOnPreparedListener { it.start() }
                    player.setOnCompletionListener { finish(true) }
                    player.setOnErrorListener { _, what, extra ->
                        Log.w(Tag, "Wiedergabe fehlgeschlagen ($what/$extra): ${loggable(url)}")
                        finish(false)
                        true
                    }
                    player.prepareAsync()
                } catch (e: Exception) {
                    Log.w(Tag, "Wiedergabe nicht möglich: ${loggable(url)}", e)
                    finish(false)
                }
                cont.invokeOnCancellation { runCatching { player.release() } }
            }
        }
    }
}
