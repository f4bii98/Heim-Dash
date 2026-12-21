package de.heimdash.data

import androidx.annotation.StringRes
import de.heimdash.tr
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.heimdash.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.async
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString
import org.json.JSONArray
import org.json.JSONObject
import java.time.OffsetDateTime
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

enum class HaStatus(@StringRes val labelRes: Int) {
    Off(R.string.has_off),
    Connecting(R.string.has_connecting),
    Connected(R.string.has_connected),
    Unreachable(R.string.has_unreachable),
    AuthFailed(R.string.has_auth_failed),;

    val label: String get() = tr(labelRes)

}

/**
 * Verbindung zu Home Assistant über die WebSocket-API. Lädt Räume, Geräte und Szenen,
 * folgt jeder Zustandsänderung live und schickt Befehle als `call_service`.
 * Ohne gespeicherten Zugang zeigt [HomeState] die Demo. Mit Zugang, aber ohne Verbindung, zeigt es den zuletzt
 * bekannten Stand (beim Kaltstart aus [HaSnapshot]) oder nichts; Befehle gehen dann nicht raus.
 */
object HomeAssistant : HomeRemote {
    private const val TAG = "HomeAssistant"

    private var statusState by mutableStateOf(HaStatus.Off)
    private val _statusFlow = MutableStateFlow(HaStatus.Off)

    /** Verbindungsstatus; in Compose direkt lesbar (Snapshot-State), außerhalb über [statusFlow]. */
    var status: HaStatus
        get() = statusState
        private set(value) {
            statusState = value
            _statusFlow.value = value
        }

    /** Derselbe Status als [StateFlow], etwa für einen Offline-Hinweis außerhalb von Compose. */
    val statusFlow: StateFlow<HaStatus> = _statusFlow.asStateFlow()

    /**
     * Zeitpunkt (System-Millisekunden), aus dem die angezeigten Geräte stammen, solange keine Verbindung besteht:
     * Ende der letzten Verbindung oder Alter des beim Start geladenen Stands. Null, solange nie verbunden und
     * nichts geladen; während [HaStatus.Connected] ohne Bedeutung.
     */
    var lastLiveMs by mutableStateOf<Long?>(null)
        private set

    /** Name des Zuhauses aus Home Assistant, z. B. „Zuhause“. */
    var locationName by mutableStateOf<String?>(null)
        private set

    private var credentialsState by mutableStateOf<HaCredentials?>(null)

    var credentials: HaCredentials?
        get() = credentialsState
        private set(value) {
            credentialsState = value
            HaConfigured.value = value != null
        }

    val configured get() = credentials != null

    /** Standort des Zuhauses aus Home Assistant, als (Breite, Länge). */
    var coordinates by mutableStateOf<Pair<Double, Double>?>(null)
        private set

    /** `weather.*`-Entitäten als (Entity-ID, Name), z. B. aus der Met.no-Integration. */
    var weatherEntities by mutableStateOf<List<Pair<String, String>>>(emptyList())
        private set

    /** `calendar.*`-Entitäten als (Entity-ID, Name), z. B. aus Google Kalender, CalDAV oder Local Calendar. */
    var calendarEntities by mutableStateOf<List<Pair<String, String>>>(emptyList())
        private set

    /** `camera.*`-Entitäten; bleiben bei kurzen Verbindungsabbrüchen stehen, damit die Kacheln nicht verschwinden. */
    var cameras by mutableStateOf<List<HaCamera>>(emptyList())
    /** Alle Räume, Geräte und Entitäten für die Geräte-Freigabe; null, solange nichts geladen ist. */
    var accessCatalog by mutableStateOf<AccessCatalog?>(null)
        private set

    /** Echos aus der Alexa-Integration, an die das Tablet per Bluetooth Ton schicken kann. */
    var echos by mutableStateOf<List<Echo>>(emptyList())
        private set

    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .pingInterval(30, TimeUnit.SECONDS)
        .build()
    val auth = HaAuth(http)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var store: HaCredentialStore
    private var snapshotStore: HaSnapshotStore? = null
    private var snapshotLoad: Deferred<HaSnapshot?>? = null
    private var snapshotJob: Job? = null
    private var snapshotSource: Session? = null

    /** Netz wieder da: Die Wartezeit zwischen zwei Versuchen endet sofort. */
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val refreshLock = Mutex()

    /** Zuletzt von Home Assistant bestätigter Stand je Gerät; offline geschaltete Kacheln springen darauf zurück. */
    private val confirmed = HashMap<String, Device>()
    private var home: HomeState? = null
    private var receiverRetained = false
    private var session: Session? = null
    private var connectJob: Job? = null

    fun init(context: Context) {
        if (::store.isInitialized) return
        store = HaCredentialStore(context.applicationContext)
        credentials = store.load()
        val snapshots = HaSnapshotStore(context.applicationContext.filesDir)
        snapshotStore = snapshots
        // Früh lesen, damit der letzte Stand schon da ist, wenn die Oberfläche das Zuhause anhängt.
        if (credentials != null) snapshotLoad = scope.async(Dispatchers.IO) { snapshots.read() }
        watchNetwork(context.applicationContext)
        EntityAccess.init(context)
        LiveActivities.load(context.applicationContext)
        HaMusic.init(context)
        TabletAudio.init(context)
        CameraEventShots.init(context)
        // Eine geänderte Freigabe gilt sofort; beim schnellen Abhaken vieler Häkchen nur einmal neu aufbauen.
        scope.launch {
            EntityAccess.rules.drop(1).collectLatest {
                delay(400)
                session?.publish()
            }
        }
    }

    /** Verbindet das Zuhause der Oberfläche; ohne gespeicherten Zugang bleibt die Demo. */
    fun attach(home: HomeState) {
        this.home = home
        if (credentials != null) restoreSnapshot(home)
        if (connectJob?.isActive != true) connect() else session?.publish()
    }

    /**
     * Ohne laufende Verbindung beim Start: den zuletzt gesicherten Stand zeigen statt der Demo. Kommt die Verbindung
     * zuerst zustande, bleibt es beim echten Stand.
     */
    private fun restoreSnapshot(home: HomeState) {
        if (home.remote == null) home.clearForHomeAssistant(HomeAssistant)
        if (home.devices.isNotEmpty()) return
        val load = snapshotLoad ?: snapshotStore?.let { s -> scope.async(Dispatchers.IO) { s.read() } } ?: return
        snapshotLoad = null
        scope.launch {
            val snapshot = load.await() ?: return@launch
            // Inzwischen verbunden, getrennt oder ein anderes Zuhause: nichts überschreiben.
            fun stale() = this@HomeAssistant.home !== home || credentials == null || session?.loaded == true || home.devices.isNotEmpty()
            val raw = snapshot.registry
            val byId = snapshot.states.associateBy { it.getString("entity_id") }
            val (registry, catalog) = withContext(Dispatchers.Default) {
                raw.registry() to accessCatalog(raw.floors, raw.areas, raw.devices, raw.entities, byId)
            }
            if (stale()) return@launch
            // Nur der Index (Raum je Entität) für die Freigabe; der Katalog der Einstellungen bleibt dem Live-Stand.
            EntityAccess.onRegistry(catalog.index)
            val model = withContext(Dispatchers.Default) {
                val allowed = { id: String -> byId[id]?.takeIf { EntityAccess.isAllowed(id) } }
                buildHome(snapshot.states.filter { EntityAccess.isAllowed(it.getString("entity_id")) }, registry, allowed)
            }
            if (stale()) return@launch
            showHome(home, model)
            lastLiveMs = snapshot.savedAtMs
            Log.i(TAG, "Letzter Stand geladen: ${model.devices.size} Geräte von ${snapshot.savedAtMs}")
        }
    }

    /** Was [HomeState] aus Home Assistant zeigt; live aus der Sitzung oder aus dem gesicherten Stand gebaut. */
    private class HomeModel(
        val rooms: List<Room>,
        val devices: List<Device>,
        val scenes: List<Scene>,
        val climate: List<ClimateSensor>,
        val climateIds: Set<String>,
    )

    /** Reine Berechnung ohne Seiteneffekte; darf auch im Hintergrund laufen. [states] sind schon freigegeben. */
    private fun buildHome(states: List<JSONObject>, registry: Registry, stateOf: (String) -> JSONObject?): HomeModel {
        val devices = states.mapNotNull { registry.device(it, stateOf) }.sortedWith(compareBy({ it.roomId }, { it.kind.ordinal }, { it.name }))
        val favorites = registry.favoriteIds.takeIf { it.isNotEmpty() } ?: defaultFavorites(devices)
        val scenes = states
            .filter { it.getString("entity_id").startsWith("scene.") && registry.visible(it.getString("entity_id")) }
            .map { Scene(it.getString("entity_id"), friendlyName(it), sceneIcon(friendlyName(it)), registry.aliases(it.getString("entity_id"))) }
            .sortedBy { it.name }
        val readings = states.mapNotNull { registry.sensorReading(it) }
        return HomeModel(
            rooms = registry.rooms + Room(NO_ROOM, tr(R.string.ha_more_devices)),
            devices = devices.map { it.copy(favorite = it.id in favorites) },
            scenes = scenes,
            climate = climateSensors(readings, registry.rooms.map { it.id }),
            climateIds = readings.mapTo(HashSet()) { it.id },
        )
    }

    private fun showHome(target: HomeState, model: HomeModel) {
        confirmed.clear()
        model.devices.associateByTo(confirmed) { it.id }
        target.replaceWith(HomeAssistant, rooms = model.rooms, devices = model.devices, scenes = model.scenes, climate = model.climate)
    }

    private fun HaRegistryData.registry() = Registry(areas = areas, devices = devices, entities = entities, labels = labels, details = details)

    /**
     * Merkt vor, den Stand für den nächsten Kaltstart zu sichern: höchstens alle [SNAPSHOT_INTERVAL_MS], kompakt
     * (nur freigegebene, anzeigerelevante Entitäten) und auf dem IO-Thread.
     */
    private fun snapshotDirty(source: Session) {
        snapshotSource = source
        if (snapshotJob?.isActive == true) return
        val store = snapshotStore ?: return
        snapshotJob = scope.launch {
            delay(SNAPSHOT_INTERVAL_MS)
            val s = snapshotSource ?: return@launch
            val raw = s.raw ?: return@launch
            // Nach einem Abbruch (session == null) gilt der letzte Stand der beendeten Sitzung noch.
            if (credentials == null || (session !== s && session != null)) return@launch
            val states = s.allStates()
            val now = System.currentTimeMillis()
            withContext(Dispatchers.IO) {
                runCatching { store.write(HaSnapshot.compact(raw, states, EntityAccess::isAllowed, now)) }
                    .onFailure { Log.w(TAG, "Letzten Stand nicht gesichert", it) }
            }
            // Während des Schreibens getrennt: nichts zurücklassen.
            if (credentials == null) withContext(Dispatchers.IO) { store.delete() }
        }
    }

    private fun watchNetwork(context: Context) {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    mainHandler.post { if (status == HaStatus.Unreachable) wake.trySend(Unit) }
                }
            })
        }.onFailure { Log.w(TAG, "Netzwerk-Rückruf nicht registriert", it) }
    }

    fun detach(home: HomeState) {
        if (this.home !== home) return
        this.home = null
        if (!receiverRetained) stopSession()
    }

    /** Prüft einen neuen Zugang, speichert ihn und verbindet. Liefert eine Fehlermeldung oder null. */
    suspend fun connectWith(newCredentials: HaCredentials): String? {
        val probe = Session(newCredentials)
        val error = probe.check()
        if (error != null) return error
        store.save(newCredentials)
        credentials = newCredentials
        connect()
        return null
    }

    fun disconnect() {
        val old = credentials
        credentials = null
        store.clear()
        stopSession()
        locationName = null
        coordinates = null
        weatherEntities = emptyList()
        calendarEntities = emptyList()
        Calendars.onHomeAssistantChanged()
        echos = emptyList()
        cameras = emptyList()
        accessCatalog = null
        HaMusic.clear()
        LiveActivities.clearHomeAssistant()
        TabletAudio.stop()
        status = HaStatus.Off
        lastLiveMs = null
        confirmed.clear()
        snapshotJob?.cancel()
        snapshotJob = null
        snapshotSource = null
        snapshotLoad = null
        snapshotStore?.let { s -> scope.launch(Dispatchers.IO) { s.delete() } }
        home?.resetToDemo()
        if (old != null) scope.launch { auth.revoke(old) }
    }

    private fun stopSession() {
        connectJob?.cancel()
        connectJob = null
        session?.close()
        session = null
        HaMusic.clear()
        TabletAudio.connectionLost()
    }

    internal fun retainMusicReceiver(retain: Boolean) {
        receiverRetained = retain
        if (retain && connectJob?.isActive != true) connect()
        if (!retain && home == null) stopSession()
        session?.let { s -> scope.launch { s.updateReceiver() } }
    }

    /** Reload the encrypted saved account without requiring the server to be reachable. */
    internal fun reloadSavedCredentials() {
        credentials = store.load()
        connect()
    }

    /**
     * Startet einen Lauf der Assist-Pipeline (`assist_pipeline/run`), etwa nur Spracherkennung mit Whisper auf dem
     * Rechner von Home Assistant. Ereignisse kommen auf dem Hauptthread an [onEvent], Audio geht über [AssistRun].
     * Null ohne Verbindung.
     */
    fun assistRun(message: JSONObject, onEvent: (JSONObject) -> Unit): AssistRun? {
        if (status != HaStatus.Connected) return null
        return session?.startRun(message, onEvent)
    }

    /** Assist-Pipelines aus Home Assistant mit der bevorzugten zuerst. */
    suspend fun assistPipelines(): List<AssistPipeline> {
        val result = musicRequest(JSONObject().put("type", "assist_pipeline/pipeline/list")).optJSONObject("result") ?: return emptyList()
        val preferred = result.optStringOrNull("preferred_pipeline")
        return buildList {
            result.optJSONArray("pipelines")?.forEachObject { p ->
                add(
                    AssistPipeline(
                        id = p.getString("id"), name = p.optString("name"),
                        stt = p.optStringOrNull("stt_engine"), wakeWord = p.optStringOrNull("wake_word_entity"),
                        preferred = p.getString("id") == preferred,
                    ),
                )
            }
        }.sortedByDescending { it.preferred }
    }

    /**
     * Trägt beim Gerät mit dieser MAC (etwa dem ESPHome-Satelliten des Tablets) den Raum [areaId] ein, `null` = keiner.
     * Gibt `null` zurück, wenn es geklappt hat oder schon stimmte, sonst einen kurzen Fehlertext. Das Ändern der
     * Geräteliste erlaubt Home Assistant nur Administratoren.
     */
    suspend fun assignDeviceArea(mac: String, areaId: String?): String? {
        val wanted = mac.replace(":", "").lowercase()
        return try {
            var deviceId: String? = null
            var current: String? = null
            musicRequest(JSONObject().put("type", "config/device_registry/list")).array().forEachObject { d ->
                val connections = d.optJSONArray("connections") ?: return@forEachObject
                for (i in 0 until connections.length()) {
                    val pair = connections.optJSONArray(i) ?: continue
                    if (pair.optString(1).replace(":", "").lowercase() == wanted) {
                        deviceId = d.getString("id")
                        current = d.optStringOrNull("area_id")
                    }
                }
            }
            val id = deviceId ?: return tr(R.string.ha_device_not_found)
            if (current != areaId) {
                musicRequest(
                    JSONObject().put("type", "config/device_registry/update").put("device_id", id).put("area_id", areaId ?: JSONObject.NULL),
                )
            }
            null
        } catch (e: Exception) {
            Log.w(TAG, "Raum für $mac nicht gesetzt", e)
            val text = e.message.orEmpty()
            if ("unauthorized" in text.lowercase() || "admin" in text.lowercase()) tr(R.string.ha_room_needs_admin)
            else tr(R.string.ha_room_not_set)
        }
    }

    suspend fun musicRequest(message: JSONObject): JSONObject {
        check(status == HaStatus.Connected) { tr(R.string.ha_not_connected) }
        return (session ?: error(tr(R.string.ha_not_connected))).request(message)
    }

    /** `todo.*`-Entitäten, deren Zustand sich geändert hat (Zahl offener Einträge); für die Einkaufsliste. */
    val todoChanges = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 16)

    /** Aktueller Zustand einer Entität, solange die Verbindung steht und sie freigegeben ist (der Sonnenstand immer). */
    fun entityState(entityId: String): JSONObject? =
        if (entityId == SUN || EntityAccess.isAllowed(entityId)) session?.state(entityId) else null

    /** Freigegebene Entitäten einer Domäne mit aktuellem Zustand, solange die Verbindung steht. */
    fun entitiesOf(domain: String): List<JSONObject> =
        session?.entities(domain)?.filter { EntityAccess.isAllowed(it.optString("entity_id")) }.orEmpty()

    /** Vorhersage einer `weather.*`-Entität über `weather.get_forecasts`; [type] ist „hourly“ oder „daily“. */
    suspend fun weatherForecast(entityId: String, type: String): JSONArray {
        val result = musicRequest(
            JSONObject()
                .put("type", "call_service")
                .put("domain", "weather")
                .put("service", "get_forecasts")
                .put("target", JSONObject().put("entity_id", entityId))
                .put("service_data", JSONObject().put("type", type))
                .put("return_response", true),
        )
        return result.optJSONObject("result")?.optJSONObject("response")?.optJSONObject(entityId)?.optJSONArray("forecast") ?: JSONArray()
    }

    /**
     * Alle To-do-Listen aus Home Assistant, auch nicht freigegebene ([TodoList.allowed]), damit Einstellungen und
     * [ShoppingList] sagen können, was fehlt, statt still eine andere Liste zu nehmen.
     */
    fun allTodoLists(): List<TodoList> = session?.entities("todo").orEmpty()
        .map { s ->
            val id = s.getString("entity_id")
            TodoList(id, s.optJSONObject("attributes")?.optString("friendly_name")?.takeIf { it.isNotBlank() } ?: id, EntityAccess.isAllowed(id))
        }
        .sortedBy { it.name.lowercase() }

    private fun requireTodo(entityId: String) =
        require(entityId.startsWith("todo.") && EntityAccess.isAllowed(entityId) && allTodoLists().any { it.id == entityId })

    /** Einträge auf eine To-do-Liste setzen, einzeln über `todo.add_item`; erst nach Bestätigung erfolgreich. */
    suspend fun addTodoItems(entityId: String, items: List<String>) {
        requireTodo(entityId)
        items.map { it.trim() }.filter { it.isNotEmpty() }.forEach { item ->
            callAndWait("todo", "add_item", listOf(entityId), JSONObject().put("item", item))
        }
    }

    /** Einträge einer To-do-Liste über `todo.get_items`. */
    suspend fun todoItems(entityId: String): List<TodoEntry> {
        requireTodo(entityId)
        val result = musicRequest(
            JSONObject()
                .put("type", "call_service")
                .put("domain", "todo")
                .put("service", "get_items")
                .put("target", JSONObject().put("entity_id", entityId))
                .put("service_data", JSONObject())
                .put("return_response", true),
        )
        val items = result.optJSONObject("result")?.optJSONObject("response")?.optJSONObject(entityId)?.optJSONArray("items")
            ?: error("Antwort der To-do-Liste fehlt")
        return buildList {
            items.forEachObject { o ->
                add(TodoEntry(o.optStringOrNull("uid"), o.optString("summary"), o.optString("status") == "completed"))
            }
        }
    }

    /** Einen Eintrag ([item]: UID oder Text) abhaken, über `todo.update_item`. */
    suspend fun completeTodoItem(entityId: String, item: String) = setTodoDone(entityId, item, true)

    /** Einen Eintrag ([item]: UID oder Text) abhaken oder wieder öffnen, über `todo.update_item`. */
    suspend fun setTodoDone(entityId: String, item: String, done: Boolean) {
        requireTodo(entityId)
        callAndWait("todo", "update_item", listOf(entityId), JSONObject().put("item", item).put("status", if (done) "completed" else "needs_action"))
    }

    /** Einträge ([items]: UIDs oder Texte) löschen, über `todo.remove_item`. */
    suspend fun removeTodoItems(entityId: String, items: List<String>) {
        requireTodo(entityId)
        if (items.isEmpty()) return
        callAndWait("todo", "remove_item", listOf(entityId), JSONObject().put("item", JSONArray(items)))
    }

    /** Neuen Termin anlegen; erst nach Bestätigung durch Home Assistant erfolgreich. */
    suspend fun createCalendarEvent(entityId: String, title: String, start: java.time.LocalDateTime, end: java.time.LocalDateTime) {
        require(calendarEntities.any { it.first == entityId } && EntityAccess.isAllowed(entityId))
        callAndWait("calendar", "create_event", listOf(entityId), JSONObject()
            .put("summary", title).put("start_date_time", start.atZone(java.time.ZoneId.systemDefault()).toOffsetDateTime().toString())
            .put("end_date_time", end.atZone(java.time.ZoneId.systemDefault()).toOffsetDateTime().toString()))
    }

    /** Termine über calendar.get_events; Fehler dürfen keinen leeren Kalender vortäuschen. */
    suspend fun calendarEvents(entityIds: List<String>, from: OffsetDateTime, to: OffsetDateTime): Map<String, JSONArray> {
        if (entityIds.isEmpty()) return emptyMap()
        val result = musicRequest(
            JSONObject()
                .put("type", "call_service")
                .put("domain", "calendar")
                .put("service", "get_events")
                .put("target", JSONObject().put("entity_id", JSONArray(entityIds)))
                .put("service_data", JSONObject().put("start_date_time", from.toString()).put("end_date_time", to.toString()))
                .put("return_response", true),
        )
        val response = result.optJSONObject("result")?.optJSONObject("response") ?: error("Kalenderantwort fehlt")
        return entityIds.associateWith { response.optJSONObject(it)?.optJSONArray("events") ?: error("Kalender nicht geladen") }
    }

    /** Entitäten am Gerät der Kamera, aus deren Verlauf die Ereignisliste entsteht (Bewegung, Person, Klingel). */
    fun cameraEventSources(cameraId: String): List<CameraEventSource> = session?.eventSources?.get(cameraId).orEmpty()

    /** Lichter, Schalter und Schlösser am Gerät der Kamera; die Live-Ansicht zeigt sie als Kurzbefehle. */
    fun cameraShortcutIds(cameraId: String): List<String> = session?.siblings(cameraId).orEmpty()
        .filter { it.substringBefore('.') in setOf("light", "switch", "lock") }

    /**
     * Die Kamera an der Haustür: die erste mit Klingel-Entität am Gerät, sonst die erste, deren Name nach Tür oder
     * Klingel klingt, sonst die erste überhaupt.
     */
    fun doorbellCameraId(): String? {
        val list = cameras
        return list.firstOrNull { c -> cameraEventSources(c.id).any { it.kind == CameraEventKind.Doorbell } }?.id
            ?: list.firstOrNull { c -> listOf("tür", "tuer", "door", "klingel", "bell", "eingang").any { it in c.name.lowercase(Locale.ROOT) } }?.id
            ?: list.firstOrNull()?.id
    }

    /**
     * Ereignisse einer Kamera der letzten [CameraEvents.DAYS] Tage aus der History von Home Assistant.
     * Leer, wenn am Gerät keine passenden Sensoren hängen; Fehler gehen an den Aufrufer.
     */
    suspend fun cameraEvents(cameraId: String): List<CameraEvent> {
        val sources = cameraEventSources(cameraId)
        if (sources.isEmpty()) return emptyList()
        val since = java.time.Instant.now().minus(java.time.Duration.ofDays(CameraEvents.DAYS))
        val result = musicRequest(
            JSONObject()
                .put("type", "history/history_during_period")
                .put("start_time", since.toString())
                .put("entity_ids", JSONArray(sources.map { it.entityId }))
                .put("include_start_time_state", true)
                .put("significant_changes_only", false)
                .put("minimal_response", true)
                .put("no_attributes", true),
        )
        return withContext(Dispatchers.Default) { CameraEvents.parse(result.optJSONObject("result") ?: JSONObject(), sources, since) }
    }

    suspend fun musicArtwork(path: String): ImageBitmap? = image(path, maxSize = 512, maxBytes = 4 * 1024 * 1024)

    /**
     * Standbild einer Kamera über `camera_proxy`, auf höchstens [maxSize] Pixel Kantenlänge verkleinert.
     * Die Breite geht als Wunsch mit, damit Integrationen, die das können, gleich ein kleineres Bild schicken.
     * Null, wenn die Kamera nicht antwortet.
     */
    suspend fun cameraSnapshot(entityId: String, maxSize: Int): ImageBitmap? =
        image("/api/camera_proxy/$entityId?width=$maxSize", maxSize, maxBytes = 8 * 1024 * 1024, opaque = true)

    /**
     * Karte eines Saugroboters aus seiner Kamera-Entität (Dreame: `camera.*_map`). Anders als [cameraSnapshot] mit
     * Transparenz, weil Karten oft einen durchsichtigen Hintergrund haben. Null, wenn sie nicht antwortet.
     */
    suspend fun vacuumMap(entityId: String, maxSize: Int = 1400): ImageBitmap? =
        image("/api/camera_proxy/$entityId", maxSize, maxBytes = 8 * 1024 * 1024, opaque = false)

    /**
     * Legt eine Datei unter „Meine Medien“ von Home Assistant ab (`/api/media_source/local_source/upload`) und liefert
     * ihre Media-Source-ID. Braucht in HA Admin-Rechte; ohne sie wirft der Aufruf, und der Aufrufer nimmt einen anderen
     * Weg (Durchsagen: das Tablet liefert die Datei selbst aus).
     */
    suspend fun uploadLocalMedia(fileName: String, bytes: ByteArray, mime: String): String {
        val creds = freshCredentials() ?: error(tr(R.string.ha_not_connected))
        val url = creds.url.toHttpUrlOrNull()?.resolve("/api/media_source/local_source/upload") ?: error("Ungültige Adresse")
        val body = okhttp3.MultipartBody.Builder().setType(okhttp3.MultipartBody.FORM)
            .addFormDataPart("media_content_id", "media-source://media_source/local/.")
            .addFormDataPart("file", fileName, bytes.toRequestBody(mime.toMediaTypeOrNull()))
            .build()
        return withContext(Dispatchers.IO) {
            http.newCall(Request.Builder().url(url).header("Authorization", "Bearer ${creds.accessToken}").post(body).build()).execute().use { r ->
                check(r.isSuccessful) { "Hochladen abgelehnt (${r.code})" }
                JSONObject(r.body.string()).getString("media_content_id")
            }
        }
    }

    /** Bild des Autos aus der `image`-Entität der BMW-Integration (`/api/image_proxy/…`), mit Transparenz. */
    suspend fun vehicleImage(path: String): ImageBitmap? = image(path, maxSize = 1600, maxBytes = 8 * 1024 * 1024)

    /** Lädt ein Bild von Home Assistant und dekodiert es verkleinert; [opaque] spart bei JPEGs die Hälfte des Speichers. */
    private suspend fun image(path: String, maxSize: Int, maxBytes: Int, opaque: Boolean = false): ImageBitmap? {
        val creds = freshCredentials() ?: return null
        val base = creds.url.toHttpUrlOrNull() ?: return null
        val url = base.resolve(path) ?: return null
        val builder = Request.Builder().url(url)
        if (url.scheme == base.scheme && url.host == base.host && url.port == base.port) {
            builder.header("Authorization", "Bearer ${creds.accessToken}")
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                http.newCall(builder.build()).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val bytes = response.body.byteStream().use stream@{ input ->
                        val output = java.io.ByteArrayOutputStream()
                        val chunk = ByteArray(8192)
                        while (true) {
                            val count = input.read(chunk)
                            if (count < 0) break
                            if (output.size() + count > maxBytes) return@stream null
                            output.write(chunk, 0, count)
                        }
                        output.toByteArray()
                    } ?: return@use null
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    val options = BitmapFactory.Options().apply {
                        inSampleSize = (maxOf(bounds.outWidth, bounds.outHeight) / maxSize).coerceAtLeast(1)
                        if (opaque) inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                    }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
                }
            }.getOrNull()
        }
    }

    private fun connect() {
        stopSession()
        if (credentials == null || (home == null && !receiverRetained)) {
            status = HaStatus.Off
            return
        }
        connectJob = scope.launch {
            var backoff = MIN_BACKOFF_MS
            // Wie oft hintereinander ein gerade erneuertes Token abgelehnt wurde.
            var rejectedAfterRefresh = 0

            /** Wartet [ms]; mit [wakeable] endet das Warten, sobald das Netz zurück ist (dann wieder kurzer Backoff). */
            suspend fun pause(ms: Long, wakeable: Boolean = true) {
                if (wakeable && withTimeoutOrNull(ms) { wake.receive() } != null) {
                    backoff = MIN_BACKOFF_MS
                } else if (!wakeable) delay(ms)
            }

            /** Ergebnis einer Erneuerung; null heißt: aufgeben (neu anmelden). */
            suspend fun renew(creds: HaCredentials): HaCredentials? {
                when (val r = refreshed(creds)) {
                    is Refresh.Ok -> return r.credentials
                    Refresh.Revoked -> return null
                    is Refresh.Later -> if (r.blocked) {
                        // 401/403/429: etwa eine IP-Sperre in Home Assistant. Selten erneut versuchen, nie dauerfeuern.
                        status = HaStatus.AuthFailed
                        pause(BLOCKED_RETRY_MS, wakeable = false)
                    } else {
                        status = HaStatus.Unreachable
                        pause(backoff)
                        backoff = (backoff * 2).coerceAtMost(MAX_BACKOFF_MS)
                    }
                }
                return creds
            }

            while (true) {
                var creds = credentials ?: return@launch
                if (creds.expired) {
                    val next = renew(creds) ?: return@launch giveUp()
                    if (next === creds) continue
                    creds = next
                }
                status = HaStatus.Connecting
                val s = Session(creds)
                session = s
                val reason = s.run()
                session = null
                HaMusic.clear()
                TabletAudio.connectionLost()
                if (reason == Session.End.WasConnected) {
                    lastLiveMs = System.currentTimeMillis()
                    rejectedAfterRefresh = 0
                    backoff = MIN_BACKOFF_MS
                }
                if (reason == Session.End.AuthInvalid) {
                    // Langlebiges Token abgelehnt oder ein frisch erneuertes gleich wieder: neu anmelden. Kein
                    // Dauerversuch, weil Home Assistant fehlgeschlagene Anmeldungen zählt und die IP sperren kann.
                    if (creds.refreshToken == null || rejectedAfterRefresh >= 1) return@launch giveUp()
                    val next = renew(creds) ?: return@launch giveUp()
                    if (next !== creds) rejectedAfterRefresh++
                    continue
                }
                status = HaStatus.Unreachable
                pause(backoff)
                backoff = (backoff * 2).coerceAtMost(MAX_BACKOFF_MS)
            }
        }
    }

    private fun giveUp() {
        status = HaStatus.AuthFailed
    }

    /** Ein Pfad aus Home Assistant („/api/tts_proxy/…“) als vollständige Adresse; volle Adressen bleiben, wie sie sind. */
    fun absoluteUrl(path: String): String? {
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        return credentials?.url?.toHttpUrlOrNull()?.resolve(path)?.toString()
    }

    /** Gültiger Zugang; erneuert ihn bei Bedarf. Null, wenn die Anmeldung nicht mehr gilt. */
    private suspend fun freshCredentials(): HaCredentials? {
        val creds = credentials ?: return null
        if (!creds.expired) return creds
        return when (val r = refreshed(creds)) {
            is Refresh.Ok -> r.credentials
            Refresh.Revoked -> {
                status = HaStatus.AuthFailed
                null
            }
            // Netz- oder Serverfehler: das alte Token versuchen; die Verbindung kümmert sich um den Rest.
            is Refresh.Later -> creds
        }
    }

    private sealed interface Refresh {
        data class Ok(val credentials: HaCredentials) : Refresh
        data object Revoked : Refresh

        /** Später erneut versuchen; [blocked]: Home Assistant hat abgewiesen (selten versuchen), sonst Netz-/Serverfehler. */
        data class Later(val blocked: Boolean) : Refresh
    }

    /** Erneuert das Token höchstens einmal gleichzeitig; hat es ein anderer Aufruf schon getan, gilt dessen Ergebnis. */
    private suspend fun refreshed(creds: HaCredentials): Refresh = refreshLock.withLock {
        val current = credentials ?: return@withLock Refresh.Revoked
        if (current.refreshToken == creds.refreshToken && current.accessToken != creds.accessToken && !current.expired) {
            return@withLock Refresh.Ok(current)
        }
        val next = try {
            auth.refresh(creds)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: HaHttpException) {
            Log.w(TAG, "Token nicht erneuert: HTTP ${e.code}")
            return@withLock Refresh.Later(blocked = refreshFailureOf(e.code) == RefreshFailure.Blocked)
        } catch (e: Exception) {
            Log.i(TAG, "Token nicht erneuert: ${e.message}")
            return@withLock Refresh.Later(blocked = false)
        } ?: return@withLock Refresh.Revoked
        // Inzwischen getrennt oder neu angemeldet: das Ergebnis verwerfen.
        if (credentials?.refreshToken != creds.refreshToken) return@withLock Refresh.Revoked
        store.save(next)
        credentials = next
        Refresh.Ok(next)
    }

    // region Befehle

    override fun toggle(device: Device) {
        val id = device.id
        when (device.kind) {
            // Aufschließen und Tore öffnen nur mit frischer Freigabe nach PIN bzw. Rückfrage ([SecureActions]).
            DeviceKind.Lock -> if (!device.isOn) call("lock", "lock", id) else if (secured(device)) call("lock", "unlock", id)
            DeviceKind.Blinds -> if (device.isOn) call("cover", "close_cover", id) else if (!device.gate || secured(device)) call("cover", "open_cover", id)
            DeviceKind.Climate -> {
                val modes = session?.state(id)?.optJSONObject("attributes")?.optJSONArray("hvac_modes").strings()
                val on = listOf("heat", "heat_cool", "auto", "cool").firstOrNull { it in modes } ?: modes.firstOrNull { it != "off" } ?: "heat"
                call("climate", "set_hvac_mode", id, JSONObject().put("hvac_mode", if (device.isOn) "off" else on))
            }
            // Alarmanlagen und Saugroboter schalten nur über ihr Vollbild ([alarmCommand], [vacuumCommand]) bzw. per Sprache.
            DeviceKind.Alarm, DeviceKind.Vacuum -> Unit
            else -> call(id.substringBefore('.'), "toggle", id)
        }
    }

    override suspend fun alarmCommand(id: String, mode: AlarmMode?, code: String?) {
        require(id.startsWith("alarm_control_panel.") && EntityAccess.isAllowed(id)) { tr(R.string.ha_alarm_not_shared) }
        val info = home?.device(id)?.alarm ?: error(tr(R.string.ha_alarm_unreachable))
        require(mode == null || mode in info.modes) { "Dieser Modus wird nicht unterstützt" }
        val data = JSONObject()
        if (!code.isNullOrEmpty()) data.put("code", code)
        try {
            callAndWait("alarm_control_panel", mode?.service ?: "alarm_disarm", listOf(id), data)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            throw IllegalStateException(if (info.needsCode(mode)) tr(R.string.ha_code_wrong) else tr(R.string.ha_alarm_rejected), e)
        }
    }

    override suspend fun vacuumCommand(id: String, command: VacuumCommand, mop: Boolean) {
        val info = requireVacuum(id)
        // Neuer Auftrag (nicht Fortsetzen): erst Saugen bzw. Wischen einstellen.
        if (command == VacuumCommand.Start && info.activity != VacuumActivity.Paused) setCleaningMode(info, mop)
        val service = when (command) {
            VacuumCommand.Start -> "start".also { require(info.supports(VacuumFeature.Start)) { "Starten wird nicht unterstützt" } }
            VacuumCommand.Pause -> "pause".also { require(info.supports(VacuumFeature.Pause)) { "Pausieren wird nicht unterstützt" } }
            VacuumCommand.Return -> "return_to_base".also { require(info.supports(VacuumFeature.ReturnHome)) { "Zurückfahren wird nicht unterstützt" } }
            VacuumCommand.Locate -> "locate".also { require(info.supports(VacuumFeature.Locate)) { "Suchen wird nicht unterstützt" } }
        }
        callAndWait("vacuum", service, listOf(id))
    }

    override suspend fun vacuumCleanRooms(id: String, rooms: List<String>, mop: Boolean) {
        val info = requireVacuum(id)
        require(rooms.isNotEmpty() && rooms.all { r -> info.rooms.any { it.id == r } }) { "Unbekannter Raum" }
        setCleaningMode(info, mop)
        when (info.roomMode) {
            VacuumRoomMode.Segments -> {
                val platform = session?.platform(id)
                val (domain, service) = SegmentServices[platform] ?: error("Raumreinigung für diesen Sauger nicht bekannt")
                val segments = JSONArray(rooms.map { it.toIntOrNull() ?: it })
                callAndWait(domain, service, listOf(id), JSONObject().put("segments", segments))
            }
            VacuumRoomMode.Areas -> try {
                callAndWait("vacuum", "clean_area", listOf(id), JSONObject().put("cleaning_area_id", JSONArray(rooms)))
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                // Meist fehlt die Zuordnung der Sauger-Räume zu Bereichen in Home Assistant.
                throw IllegalStateException(tr(R.string.ha_vac_rooms_unknown), e)
            }
            VacuumRoomMode.None -> error("Raumreinigung wird nicht unterstützt")
        }
    }

    override suspend fun vacuumFanSpeed(id: String, speed: String) {
        val info = requireVacuum(id)
        require(info.supports(VacuumFeature.FanSpeed) && speed in info.fanSpeeds) { "Saugstufe nicht unterstützt" }
        callAndWait("vacuum", "set_fan_speed", listOf(id), JSONObject().put("fan_speed", speed))
    }

    /**
     * Stellt vor einem neuen Auftrag Saugen oder Wischen ein, sofern der Sauger einen Modus-Select hat (Dreame). Standard
     * ist immer nur Saugen; ist schon der richtige Modus eingestellt, passiert nichts. Wischen ohne passenden Modus wirft.
     */
    private suspend fun setCleaningMode(info: VacuumInfo, mop: Boolean) {
        val select = info.modeSelect
        val mode = cleaningModeFor(mop, info.cleaningModes)
        if (select == null || mode == null) {
            require(!mop) { "Dieser Sauger kann von HeimDash aus nicht wischen." }
            return
        }
        if (info.cleaningMode == cleaningModeKey(mode)) return
        callAndWait("select", "select_option", listOf(select), JSONObject().put("option", mode))
    }

    /** Freigegebener Saugroboter mit aktuellem Zustand; wirft sonst. */
    private fun requireVacuum(id: String): VacuumInfo {
        require(id.startsWith("vacuum.") && EntityAccess.isAllowed(id)) { "Dieser Sauger ist für das Tablet nicht freigegeben." }
        return home?.device(id)?.vacuum ?: error("Sauger nicht erreichbar")
    }

    /** Freigabe für Aufschließen bzw. Öffnen verbrauchen; ohne sie geht nichts raus. */
    private fun secured(device: Device): Boolean {
        if (SecureActions.take(device.id)) return true
        Log.w(TAG, "Öffnen ohne Freigabe verworfen: ${device.id}")
        return false
    }

    override fun setLevel(device: Device, level: Int) {
        val id = device.id
        if (device.levelOpensSecured(level) && !secured(device)) return
        when (device.kind) {
            DeviceKind.Light ->
                if (level <= 0) call("light", "turn_off", id) else call("light", "turn_on", id, JSONObject().put("brightness_pct", level))
            DeviceKind.Blinds -> {
                val features = session?.state(id)?.optJSONObject("attributes")?.optInt("supported_features") ?: 0
                if (features and COVER_SET_POSITION != 0) {
                    call("cover", "set_cover_position", id, JSONObject().put("position", level))
                } else {
                    call("cover", if (level > 0) "open_cover" else "close_cover", id)
                }
            }
            else -> Unit
        }
    }

    override fun setTarget(device: Device, target: Float) =
        call("climate", "set_temperature", device.id, JSONObject().put("temperature", target.toDouble()))

    override fun activate(scene: Scene) = call(scene.id.substringBefore('.'), "turn_on", scene.id)

    override suspend fun setLights(ids: List<String>, on: Boolean, level: Int?) {
        val data = JSONObject()
        if (on && level != null) data.put("brightness_pct", level)
        // Ohne Übergang: Viele Lampen dimmen sonst sekundenlang aus und melden so lange „on“.
        if (!on) data.put("transition", 0)
        callAndWait("light", if (on) "turn_on" else "turn_off", ids, data)
    }

    override fun sendLights(ids: List<String>, level: Int?, color: LightColor?) {
        if (ids.isEmpty()) return
        if (level == 0) return call("light", "turn_off", JSONArray(ids), JSONObject().put("transition", 0))
        val data = JSONObject()
        if (level != null) data.put("brightness_pct", level)
        when (color) {
            is LightColor.Hs -> data.put("hs_color", JSONArray().put(color.hue.toDouble()).put(color.saturation.toDouble()))
            is LightColor.White -> data.put("color_temp_kelvin", color.kelvin)
            null -> Unit
        }
        call("light", "turn_on", JSONArray(ids), data)
    }

    override suspend fun setLightColor(ids: List<String>, color: LightColor, level: Int?) {
        val data = JSONObject()
        if (level != null) data.put("brightness_pct", level)
        when (color) {
            is LightColor.Hs -> data.put("hs_color", JSONArray().put(color.hue.toDouble()).put(color.saturation.toDouble()))
            is LightColor.White -> data.put("color_temp_kelvin", color.kelvin)
        }
        callAndWait("light", "turn_on", ids, data)
    }

    override suspend fun controlClimate(ids: List<String>, temperature: Float?, mode: String?) {
        val s = liveSession() ?: throw HaClosedException()
        // Vor dem ersten Schreiben sämtliche Ziele prüfen, damit ungültige Werte keine Teiländerung erzeugen.
        ids.forEach { id ->
            require(EntityAccess.isAllowed(id))
            val attrs = s.state(id)?.optJSONObject("attributes") ?: error("Heizung nicht erreichbar")
            if (mode != null) require(mode in attrs.optJSONArray("hvac_modes").strings()) { "Heizmodus nicht unterstützt" }
            if (temperature != null) require(temperature >= attrs.optDouble("min_temp", 5.0) && temperature <= attrs.optDouble("max_temp", 30.0)) { "Temperatur außerhalb des Gerätebereichs" }
        }
        if (mode != null) callAndWait("climate", "set_hvac_mode", ids, JSONObject().put("hvac_mode", mode))
        if (temperature != null) callAndWait("climate", "set_temperature", ids, JSONObject().put("temperature", temperature.toDouble()))
    }

    override suspend fun setSwitches(ids: List<String>, on: Boolean) {
        ids.forEach { require(EntityAccess.isAllowed(it)) }
        for ((domain, group) in ids.groupBy { it.substringBefore('.') }) {
            require(domain in setOf("switch", "input_boolean", "fan")) { "Kein Schalter: $domain" }
            callAndWait(domain, if (on) "turn_on" else "turn_off", group)
        }
    }

    override suspend fun controlCovers(ids: List<String>, action: String, position: Int?) {
        val s = liveSession() ?: throw HaClosedException()
        ids.forEach { id ->
            require(EntityAccess.isAllowed(id))
            val attrs = s.state(id)?.optJSONObject("attributes") ?: error("Rollladen nicht erreichbar")
            require(attrs.optString("device_class") !in GateDeviceClasses) { "Türen und Tore sind per KI nicht freigegeben" }
            val features = attrs.optInt("supported_features")
            val feature = when (action) { "open" -> 1; "close" -> 2; "position" -> 4; "stop" -> 8; else -> error("Unbekannte Aktion") }
            require(features and feature != 0) { "Rollladen unterstützt diese Aktion nicht" }
        }
        val service = when (action) { "open" -> "open_cover"; "close" -> "close_cover"; "stop" -> "stop_cover"; else -> "set_cover_position" }
        callAndWait("cover", service, ids, JSONObject().apply { if (action == "position") put("position", position) })
    }

    override suspend fun activateAndWait(scene: Scene) = callAndWait(scene.id.substringBefore('.'), "turn_on", listOf(scene.id))

    /** Sagt dem Echo etwas, als hätte man es ausgesprochen, z. B. „verbinde Bluetooth“. */
    fun alexaCommand(echo: Echo, text: String) {
        val s = liveSession() ?: return
        s.send(
            JSONObject()
                .put("type", "call_service")
                .put("domain", "alexa_devices")
                .put("service", "send_text_command")
                .put("service_data", JSONObject().put("device_id", echo.deviceId).put("text_command", text)),
        )
    }

    private fun call(domain: String, service: String, entityId: String, data: JSONObject = JSONObject()) =
        call(domain, service, entityId as Any, data)

    /** Die Sitzung, sobald sie verbunden und geladen ist; vorher gehen keine Befehle raus. */
    private fun liveSession(): Session? = session?.takeIf { it.connected }

    /**
     * Ohne Verbindung: Die Oberfläche hat die Änderung schon angezeigt, sie kommt aber nie an. Die Kacheln springen
     * auf den zuletzt bestätigten Stand zurück, statt einen falschen Zustand zu zeigen.
     */
    private fun revertUnsent(ids: Collection<String>) {
        val target = home ?: return
        ids.forEach { id -> confirmed[id]?.let(target::revert) }
    }

    private fun idsOf(target: Any): List<String> = when (target) {
        is JSONArray -> target.strings()
        else -> listOf(target.toString())
    }

    /** [target] ist eine Entity-ID oder ein [JSONArray] davon: mehrere Entitäten in einem Aufruf. */
    private fun call(domain: String, service: String, target: Any, data: JSONObject) {
        val s = liveSession() ?: return revertUnsent(idsOf(target))
        s.send(
            JSONObject()
                .put("type", "call_service")
                .put("domain", domain)
                .put("service", service)
                .put("service_data", data)
                .put("target", JSONObject().put("entity_id", target)),
        )
    }

    /**
     * Ein Aufruf für mehrere Entitäten, der auf das Ergebnis wartet. Bei Ablehnung oder Zeitüberschreitung
     * wird der echte Zustand neu angezeigt und der Fehler weitergereicht; wiederholt wird nichts.
     */
    private suspend fun callAndWait(domain: String, service: String, entityIds: List<String>, data: JSONObject = JSONObject()) {
        val s = liveSession() ?: run {
            revertUnsent(entityIds)
            throw HaClosedException()
        }
        try {
            withTimeout(confirmTimeoutMs(domain)) {
                s.request(
                    JSONObject()
                        .put("type", "call_service")
                        .put("domain", domain)
                        .put("service", service)
                        .put("service_data", data)
                        .put("target", JSONObject().put("entity_id", JSONArray(entityIds))),
                )
            }
        } catch (e: Exception) {
            s.publish()
            throw e
        }
    }

    // endregion

    /**
     * Eine einzelne WebSocket-Verbindung. Endet bei Verbindungsabbruch; [connect] baut dann eine neue auf.
     * Alle Rückrufe von OkHttp landen auf dem Hauptthread, damit Compose-Zustand sicher geändert wird.
     */
    private class Session(private val creds: HaCredentials) {
        enum class End { AuthInvalid, Failed, WasConnected }

        private val nextId = AtomicInteger(1)
        private val pending = ConcurrentHashMap<Int, CompletableDeferred<JSONObject>>()
        private val authResult = CompletableDeferred<Boolean>()
        private val closed = CompletableDeferred<Unit>()
        private var socket: WebSocket? = null

        /** Angemeldet und vollständig geladen; erst dann gehen Befehle raus. */
        var connected = false
            private set

        /** Zustände und Registry sind geladen; vorher würde [publish] ein leeres Zuhause zeigen. */
        var loaded = false
            private set
        private var stateChangedSub = -1
        private var liveEventSub = -1

        /** Live-Aktivitäten kommen über die HeimDash-Integration statt über subscribe_events (Benutzer ohne Adminrechte). */
        private var liveViaBridge = false
        /** Laufende Assist-Pipelines nach Nachrichten-ID. */
        private val runs = ConcurrentHashMap<Int, (JSONObject) -> Unit>()

        fun startRun(message: JSONObject, onEvent: (JSONObject) -> Unit): AssistRun? {
            val id = nextId.getAndIncrement()
            runs[id] = onEvent
            if (socket?.send(message.put("id", id).toString()) != true) {
                runs.remove(id)
                return null
            }
            return AssistRun(
                id,
                send = { bytes -> socket?.send(bytes.toByteString()) == true },
                onClose = { runs.remove(id) },
            )
        }
        private var receiverSub = -1
        private val receiverLock = Mutex()

        suspend fun updateReceiver() = receiverLock.withLock {
            if (!connected) return@withLock
            if (receiverRetained && receiverSub == -1) {
                try {
                    val result = request(JSONObject().put("type", "heimdash_player/subscribe").put("tablet_id", TabletAudio.id))
                    receiverSub = result.getInt("id")
                    TabletAudio.connected = true
                    TabletAudio.report()
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    TabletAudio.connectionError()
                }
            } else if (!receiverRetained && receiverSub != -1) {
                val old = receiverSub
                receiverSub = -1
                runCatching { request(JSONObject().put("type", "unsubscribe_events").put("subscription", old)) }
                TabletAudio.connected = false
            }
        }
        private val registrySubs = HashSet<Int>()
        private var reloadJob: Job? = null

        private val states = HashMap<String, JSONObject>()
        private var registry = Registry()

        fun state(entityId: String) = states[entityId]

        fun platform(entityId: String): String? = registry.platforms[entityId]

        /** Alle bekannten Entitäten einer Domäne, z. B. „todo“. */
        fun entities(domain: String): List<JSONObject> = states.values.filter { it.optString("entity_id").startsWith("$domain.") }

        /** Nur prüfen, ob Adresse und Zugang stimmen; die Verbindung wird danach geschlossen. */
        suspend fun check(): String? = try {
            open()
            val ok = withTimeout(10_000) { authResult.await() }
            if (ok) null else tr(R.string.ha_access_denied)
        } catch (e: Exception) {
            if (e is HaClosedException) tr(R.string.ha_unreachable_at) else tr(R.string.ha_no_reply)
        } finally {
            close()
        }

        suspend fun run(): End {
            open()
            val ok = runCatching { withTimeout(15_000) { authResult.await() } }.getOrElse {
                close()
                return End.Failed
            }
            if (!ok) {
                close()
                return End.AuthInvalid
            }
            runCatching { load() }.onFailure {
                Log.w(TAG, "Laden fehlgeschlagen", it)
                close()
                return End.Failed
            }
            connected = true
            status = HaStatus.Connected
            updateReceiver()
            closed.await()
            return End.WasConnected
        }

        private fun open() {
            val wsUrl = creds.url.replaceFirst("http", "ws") + "/api/websocket"
            socket = http.newWebSocket(Request.Builder().url(wsUrl).build(), object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    val message = runCatching { JSONObject(text) }.getOrNull() ?: return
                    // Ein Post je Nachricht statt einer Coroutine: bei vielen Ereignissen pro Sekunde billiger.
                    mainHandler.post { handle(message) }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = finish()

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    Log.i(TAG, "Verbindung beendet: ${t.message}")
                    finish()
                }
            })
        }

        private fun finish() {
            authResult.completeExceptionally(HaClosedException())
            pending.values.forEach { it.completeExceptionally(HaClosedException()) }
            pending.clear()
            val ended = runs.values.toList()
            runs.clear()
            ended.forEach { it(JSONObject().put("type", "error").put("data", JSONObject().put("code", "disconnected").put("message", "Verbindung beendet"))) }
            closed.complete(Unit)
        }

        fun close() {
            reloadJob?.cancel()
            publishJob?.cancel()
            socket?.close(1000, null)
            socket = null
            finish()
        }

        /** Nicht freigegebene Befehle gehen gar nicht erst raus; die schon gezeigte Änderung wird zurückgenommen. */
        fun send(message: JSONObject): Int {
            val id = nextId.getAndIncrement()
            if (!EntityAccess.permits(message)) {
                publish()
                return id
            }
            socket?.send(message.put("id", id).toString())
            return id
        }

        suspend fun request(message: JSONObject, onSent: (Int) -> Unit = {}): JSONObject {
            check(EntityAccess.permits(message)) { tr(R.string.ha_device_not_shared) }
            val result = CompletableDeferred<JSONObject>()
            val id = nextId.getAndIncrement()
            pending[id] = result
            onSent(id)
            try {
                check(socket?.send(message.put("id", id).toString()) == true) { "Verbindung geschlossen" }
                return withTimeout(30_000) { result.await() }
            } finally { pending.remove(id) }
        }

        private fun handle(message: JSONObject) {
            when (message.optString("type")) {
                "auth_required" -> socket?.send(JSONObject().put("type", "auth").put("access_token", creds.accessToken).toString())
                "auth_ok" -> authResult.complete(true)
                "auth_invalid" -> authResult.complete(false)
                "result" -> {
                    val success = message.optBoolean("success")
                    // Abgelehnter Lauf der Assist-Pipeline (etwa unbekannte Pipeline): als Fehler-Ereignis melden.
                    runs[message.optInt("id")]?.let { onRunEvent ->
                        if (!success) {
                            runs.remove(message.optInt("id"))
                            val error = message.optJSONObject("error")
                            onRunEvent(JSONObject().put("type", "error").put("data", JSONObject().put("code", error?.optString("code") ?: "failed").put("message", error?.optString("message") ?: "")))
                        }
                        return
                    }
                    if (message.optInt("id") == liveEventSub) {
                        // Eigene Events darf über subscribe_events nur ein Administrator abonnieren. Ohne Adminrechte
                        // leitet die HeimDash-Integration (heimdash_player/subscribe_live) sie weiter; fehlt auch die,
                        // bleiben die Entitäten als Quelle und die Einstellungen sagen, was zu tun ist.
                        if (success) {
                            LiveActivities.eventChannelError = null
                        } else if (!liveViaBridge) {
                            Log.i(TAG, "Abo von ${LiveActivityContract.EventType} abgelehnt, versuche die HeimDash-Integration: ${message.optJSONObject("error")}")
                            liveViaBridge = true
                            liveEventSub = send(JSONObject().put("type", "heimdash_player/subscribe_live"))
                        } else {
                            Log.w(TAG, "Live-Aktivitäten auch über die Integration nicht abonnierbar: ${message.optJSONObject("error")}")
                            LiveActivities.eventChannelError = tr(R.string.ha_live_error1) +
                                tr(R.string.ha_live_error2)
                        }
                        return
                    }
                    // Ab der Antwort auf get_states ist alles, was noch kommt, neuer als diese Liste.
                    if (message.optInt("id") == statesRequestId) lateChanges = HashMap()
                    val waiting = pending.remove(message.optInt("id"))
                    when {
                        waiting == null && !success -> {
                            // Ein Befehl wurde abgelehnt: die schon angezeigte Änderung zurücknehmen.
                            Log.w(TAG, "Befehl abgelehnt: ${message.optJSONObject("error")}")
                            publish()
                        }
                        waiting == null -> Unit
                        success -> waiting.complete(message)
                        else -> waiting.completeExceptionally(
                            IllegalStateException(message.optJSONObject("error")?.optString("message") ?: "Fehler"),
                        )
                    }
                }
                "event" -> {
                    val event = message.optJSONObject("event") ?: return
                    val id = message.optInt("id")
                    runs[id]?.let { onRunEvent ->
                        onRunEvent(event)
                        if (event.optString("type") == "run-end") runs.remove(id)
                        return
                    }
                    if (id == receiverSub) TabletAudio.handle(event)
                    if (id == stateChangedSub) onStateChanged(event.optJSONObject("data") ?: return)
                    if (id == liveEventSub) LiveActivities.onEvent(event.optJSONObject("data") ?: return)
                    if (id in registrySubs) scheduleReload()
                }
            }
        }

        /** Räume, Geräte und Zustände laden und danach Änderungen abonnieren. */
        private suspend fun load() {
            val config = request(JSONObject().put("type", "get_config")).optJSONObject("result")
            locationName = config?.optString("location_name")?.takeIf { it.isNotBlank() }
            coordinates = config?.takeIf { it.has("latitude") && it.has("longitude") }?.let { it.getDouble("latitude") to it.getDouble("longitude") }
            stateChangedSub = send(JSONObject().put("type", "subscribe_events").put("event_type", "state_changed"))
            liveViaBridge = false
            liveEventSub = send(JSONObject().put("type", "subscribe_events").put("event_type", LiveActivityContract.EventType))
            RegistryEvents.forEach { registrySubs += send(JSONObject().put("type", "subscribe_events").put("event_type", it)) }
            reload()
        }

        /** Nachrichten-ID der laufenden `get_states`-Anfrage, sonst -1. */
        private var statesRequestId = -1

        /** Änderungen nach der Antwort auf `get_states`, bevor die Liste übernommen ist (null = entfernt). */
        private var lateChanges: HashMap<String, JSONObject?>? = null

        /** Roh-Registry für den gesicherten Stand ([HaSnapshot]). */
        var raw: HaRegistryData? = null
            private set

        /** Alle bekannten Zustände, für den gesicherten Stand; nur auf dem Hauptthread lesen. */
        fun allStates(): List<JSONObject> = ArrayList(states.values)

        private suspend fun reload() {
            val entities = request(JSONObject().put("type", "config/entity_registry/list")).array()
            val areas = request(JSONObject().put("type", "config/area_registry/list")).array()
            val devices = request(JSONObject().put("type", "config/device_registry/list")).array()
            // Etagen gibt es erst seit Home Assistant 2024.4.
            val floors = runCatching { request(JSONObject().put("type", "config/floor_registry/list")).array() }.getOrDefault(JSONArray())
            val labels = runCatching { request(JSONObject().put("type", "config/label_registry/list")).array() }.getOrDefault(JSONArray())
            val details = runCatching { aliasDetails(entities) }.getOrDefault(JSONObject())
            val data = HaRegistryData(floors, areas, devices, entities, labels, details)
            // Bei großen Installationen teuer: im Hintergrund bauen, nicht auf dem UI-Thread.
            val nextRegistry = withContext(Dispatchers.Default) { data.registry() }
            // Erst vollständig laden, dann auf einmal tauschen: Zwischendurch eintreffende Ereignisse sollen keine
            // halbe Liste veröffentlichen (Kacheln würden flackern).
            val list = try {
                request(JSONObject().put("type", "get_states")) { statesRequestId = it }.array()
            } catch (e: Exception) {
                lateChanges = null
                throw e
            } finally {
                statesRequestId = -1
            }
            val fresh = withContext(Dispatchers.Default) {
                HashMap<String, JSONObject>(list.length() * 2).also { map -> list.forEachObject { map[it.getString("entity_id")] = it } }
            }
            lateChanges?.forEach { (id, state) -> if (state == null) fresh.remove(id) else fresh[id] = state }
            lateChanges = null
            states.clear()
            states.putAll(fresh)
            registry = nextRegistry
            raw = data
            mediaIds.clear()
            states.keys.filterTo(mediaIds) { it.startsWith("media_player.") }
            // Bei Tausenden Entitäten im Hintergrund aufbauen; die Freigabe kennt danach Raum und Gerät jeder Entität.
            val catalog = withContext(Dispatchers.Default) { accessCatalog(floors, areas, devices, entities, fresh) }
            EntityAccess.onRegistry(catalog.index)
            accessCatalog = catalog
            loaded = true
            publish()
            snapshotDirty(this)
        }

        /** Alle bekannten `media_player.*`, damit eine Player-Änderung nicht jedes Mal alle Zustände durchsucht. */
        private val mediaIds = HashSet<String>()

        private var publishJob: Job? = null

        /**
         * Für Massenänderungen (neue oder entfernte Entitäten, etwa beim Start einer Integration): höchstens alle
         * [PUBLISH_DEBOUNCE_MS] neu aufbauen. Das Schalten einzelner Geräte läuft nicht hierüber, sondern sofort
         * über [HomeState.updateDevice].
         */
        private fun schedulePublish() {
            if (publishJob?.isActive == true) return
            publishJob = scope.launch {
                delay(PUBLISH_DEBOUNCE_MS)
                publishJob = null
                publish()
            }
        }

        /**
         * Aliasse stehen nicht in der Registry-Liste, nur in den Einzeleinträgen. Für Lichter und Szenen nachladen,
         * damit die Sprachsteuerung sie auch unter diesen Namen findet. Ergebnis: entity_id → Eintrag.
         */
        private suspend fun aliasDetails(entities: JSONArray): JSONObject {
            val ids = JSONArray()
            entities.forEachObject { e ->
                val id = e.getString("entity_id")
                if (id.startsWith("light.") || id.startsWith("scene.")) ids.put(id)
            }
            if (ids.length() == 0) return JSONObject()
            return request(JSONObject().put("type", "config/entity_registry/get_entries").put("entity_ids", ids))
                .optJSONObject("result") ?: JSONObject()
        }

        /** Mehrere Registry-Änderungen kurz hintereinander, z. B. beim Umbenennen, lösen nur ein Neuladen aus. */
        private fun scheduleReload() {
            reloadJob?.cancel()
            reloadJob = scope.launch {
                delay(1_500)
                runCatching { reload() }
            }
        }

        private fun allowedState(entityId: String) = states[entityId]?.takeIf { EntityAccess.isAllowed(entityId) }

        /** Nur freigegebene Zustände erreichen Kacheln, Faces, Auswahllisten und die Sprachsteuerung. */
        private fun allowedStates() = states.values.filter { EntityAccess.isAllowed(it.getString("entity_id")) }

        fun publish() {
            if (!loaded) return
            publishJob?.cancel()
            publishJob = null
            // Live-Aktivitäten (Attribut heimdash_live, input_text.heimdash_live_*) sind in Home Assistant ausdrücklich
            // für HeimDash angelegt und gelten daher unabhängig von der Geräte-Freigabe.
            LiveActivities.onHomeAssistant(this.states.values)
            WasherLive.onHomeAssistant(this.states.values)
            val states = allowedStates()
            Parcels.onHomeAssistant(states, this.states.values)
            Car.onHomeAssistant(states, this.states.values)
            FuelPrices.onHomeAssistant(states, this.states.values)
            HaMusic.publish(states, registry.platforms)
            val target = home ?: return
            val model = buildHome(states, registry, ::allowedState)
            climateIds = model.climateIds
            echos = states.mapNotNull { registry.echo(it) }.sortedBy { it.name }
            publishCameras()
            weatherEntities = states
                .filter { it.getString("entity_id").startsWith("weather.") }
                .map { it.getString("entity_id") to friendlyName(it) }
                .sortedBy { it.second }
            val calendars = states
                .filter { it.getString("entity_id").startsWith("calendar.") && registry.visible(it.getString("entity_id")) }
                .map { it.getString("entity_id") to friendlyName(it) }
                .sortedBy { it.second }
            if (calendars != calendarEntities) {
                calendarEntities = calendars
                Calendars.onHomeAssistantChanged()
            }
            showHome(target, model)
        }

        /** Temperatur- und Feuchtigkeitssensoren, deren Änderung die Raumklima-Kacheln betrifft. */
        private var climateIds: Set<String> = emptySet()

        private fun climate(states: List<JSONObject>): List<ClimateSensor> {
            val readings = states.mapNotNull { registry.sensorReading(it) }
            climateIds = readings.mapTo(HashSet()) { it.id }
            return climateSensors(readings, registry.rooms.map { it.id })
        }

        private fun publishCameras() {
            val list = allowedStates()
                .filter { it.getString("entity_id").startsWith("camera.") && registry.visible(it.getString("entity_id")) }
                .map { HaCamera(it.getString("entity_id"), friendlyName(it), it.optString("state") != "unavailable", registry.areaOf(it.getString("entity_id"))) }
                .sortedBy { it.name }
            if (list != cameras) cameras = list
            val sources = list.associate { cam ->
                cam.id to registry.siblings(cam.id).mapNotNull { id ->
                    val state = states[id] ?: return@mapNotNull null
                    if (!registry.enabled(id)) return@mapNotNull null
                    val attrs = state.optJSONObject("attributes")
                    CameraEvents.classify(id, attrs?.optStringOrNull("device_class"), attrs?.optString("friendly_name"))?.let { CameraEventSource(id, it) }
                }
            }
            eventSources = sources
            camerasBySource = buildMap<String, MutableList<String>> {
                sources.forEach { (cam, list) -> list.forEach { getOrPut(it.entityId) { mutableListOf() }.add(cam) } }
            }
        }

        fun siblings(entityId: String) = registry.siblings(entityId)

        /** Ereignis-Entitäten je Kamera und umgekehrt die Kameras je Entität. */
        var eventSources: Map<String, List<CameraEventSource>> = emptyMap()
            private set
        private var camerasBySource: Map<String, List<String>> = emptyMap()

        /** Ein Ereignis an einer Kamera beginnt: Vorschaubild für die Ereignisliste festhalten. */
        private fun captureEventShot(id: String, old: JSONObject?, new: JSONObject) {
            val cams = camerasBySource[id] ?: return
            val state = new.optString("state")
            val starts = if (id.startsWith("event.")) state != old?.optString("state") && state != "unavailable" && state != "unknown"
            else state == "on" && old?.optString("state") != "on"
            if (!starts) return
            // Hauptstrom und Nebenstrom hängen am selben Gerät; ein Bild reicht, vom ersten verfügbaren.
            val cam = cams.firstOrNull { c -> cameras.any { it.id == c && it.available } } ?: return
            CameraEventShots.capture(cam) { cameraSnapshot(cam, CameraEventShots.SIZE) }
        }

        private fun onStateChanged(data: JSONObject) {
            val id = data.optString("entity_id")
            val newState = data.optJSONObject("new_state")
            if (newState == null) {
                lateChanges?.put(id, null)
                states.remove(id)
                mediaIds -= id
                schedulePublish()
                return
            }
            lateChanges?.put(id, newState)
            val known = states.containsKey(id)
            val oldState = states[id]
            states[id] = newState
            if (!known && id.startsWith("media_player.")) mediaIds += id
            captureEventShot(id, oldState, newState)
            if (LiveActivityContract.isLive(newState) || LiveActivityContract.isInputText(id) || id.startsWith(LiveActivityContract.RoutePrefix) || LiveActivities.knows(id)) LiveActivities.onHomeAssistant(states.values)
            if (WasherLive.watches(id)) WasherLive.onHomeAssistant(states.values)
            if (!EntityAccess.isAllowed(id)) return
            // Die Zahl offener Einträge hat sich geändert, etwa vom iPhone aus: Einkaufsliste neu laden.
            if (id.startsWith("todo.")) todoChanges.tryEmit(id)
            if (id.startsWith("media_player.")) HaMusic.publish(mediaIds.mapNotNull(::allowedState), registry.platforms)
            // Kameras melden sich hier ab und wieder an; das Bild selbst holt die Kachel.
            if (id.startsWith("camera.") && known) publishCameras()
            // Der Zustand wechselt, wenn ein Termin beginnt oder endet – oft auch nach Änderungen.
            if (id.startsWith("calendar.") && known) Calendars.onHomeAssistantChanged()
            if (!known) return schedulePublish()
            if (snapshotRelevant(newState)) snapshotDirty(this)
            val target = home ?: return
            // Sensoren melden oft; neu gerechnet wird nur bei Temperatur und Luftfeuchtigkeit, nur die Klima-Kacheln.
            if (id in climateIds) return target.updateClimate(climate(allowedStates()))
            val previous = target.device(id) ?: return
            // Einzelne Geräte (auch das, das gerade jemand schaltet) sofort und ohne Entprellen aktualisieren.
            registry.device(newState, ::allowedState)?.let {
                val device = it.copy(favorite = previous.favorite)
                confirmed[id] = device
                target.updateDevice(device)
            }
        }
    }

    /** Räume, Geräte und Einträge aus den Registern von Home Assistant, für die Zuordnung zu Räumen. */
    private class Registry(
        areas: JSONArray = JSONArray(),
        devices: JSONArray = JSONArray(),
        entities: JSONArray = JSONArray(),
        labels: JSONArray = JSONArray(),
        private val details: JSONObject = JSONObject(),
    ) {
        val rooms = buildList { areas.forEachObject { add(Room(it.getString("area_id"), it.getString("name"), it.optJSONArray("aliases").strings(), it.optStringOrNull("icon"))) } }
        private val areaNames = rooms.associate { it.id to it.name }
        private val deviceInfo = buildMap { devices.forEachObject { put(it.getString("id"), it) } }
        private val deviceAreas = buildMap { devices.forEachObject { d -> d.optStringOrNull("area_id")?.let { put(d.getString("id"), it) } } }
        private val entries = buildMap { entities.forEachObject { put(it.getString("entity_id"), it) } }
        private val entitiesByDevice: Map<String, List<String>> = entries.values
            .mapNotNull { e -> e.optStringOrNull("device_id")?.let { it to e.getString("entity_id") } }
            .groupBy({ it.first }, { it.second })
        private val favoriteLabels = buildSet {
            labels.forEachObject { if (it.optString("name").lowercase(Locale.ROOT) in FavoriteLabelNames) add(it.getString("label_id")) }
        }

        val platforms = entries.mapValues { it.value.optString("platform") }

        /** Andere Entitäten am selben Gerät, etwa die Bewegungsmelder einer Kamera. */
        fun siblings(entityId: String): List<String> =
            entries[entityId]?.optStringOrNull("device_id")?.let(entitiesByDevice::get).orEmpty().filter { it != entityId }

        /** Einträge mit dem Label „Favorit“; sie erscheinen auf dem Home-Face. */
        val favoriteIds: Set<String> = entries.values
            .filter { e -> e.optJSONArray("labels").strings().any { it in favoriteLabels } }
            .map { it.getString("entity_id") }
            .toSet()

        /** Nicht deaktiviert; ausgeblendete Sensoren (etwa die Bewegungsmelder einer Kamera) zählen mit. */
        fun enabled(entityId: String): Boolean = entries[entityId]?.isNull("disabled_by") ?: true

        /** Ausgeblendete, deaktivierte und Einstellungs-Entitäten (z. B. „Firmware aktualisieren“) gehören nicht in die Kacheln. */
        fun visible(entityId: String): Boolean {
            val e = entries[entityId] ?: return true
            return e.isNull("hidden_by") && e.isNull("disabled_by") && e.isNull("entity_category")
        }

        /**
         * Ein Temperatur- oder Feuchtigkeitssensor (`sensor.*` mit `device_class`), sichtbar und mit Raum; sonst null.
         * Werte in °F werden in °C umgerechnet.
         */
        fun sensorReading(state: JSONObject): SensorReading? {
            val id = state.getString("entity_id")
            if (!id.startsWith("sensor.")) return null
            val attrs = state.optJSONObject("attributes") ?: return null
            val deviceClass = attrs.optString("device_class").takeIf { it == "temperature" || it == "humidity" } ?: return null
            if (!visible(id)) return null
            val room = areaOf(id)?.takeIf { it in areaNames } ?: return null
            var value = state.optString("state").toFloatOrNull()
            if (value != null && deviceClass == "temperature" && attrs.optString("unit_of_measurement") == "°F") value = (value - 32f) * 5f / 9f
            return SensorReading(id, friendlyName(state), deviceClass, value, entries[id]?.optStringOrNull("device_id"), room)
        }

        fun areaOf(entityId: String): String? {
            val e = entries[entityId] ?: return null
            return e.optStringOrNull("area_id") ?: e.optStringOrNull("device_id")?.let(deviceAreas::get)
        }

        /**
         * Ein echter Echo aus der Alexa-Integration. Gruppen aus der Alexa-App („Überall“) und Geräte
         * anderer Hersteller mit eingebauter Alexa können kein Bluetooth vom Tablet und bleiben draußen.
         */
        fun echo(state: JSONObject): Echo? {
            val id = state.getString("entity_id")
            val e = entries[id] ?: return null
            if (!id.startsWith("media_player.") || e.optString("platform") != "alexa_devices" || !visible(id)) return null
            val deviceId = e.optStringOrNull("device_id") ?: return null
            val device = deviceInfo[deviceId] ?: return null
            if (device.optString("manufacturer") != "Amazon" || device.optString("model") == "Speaker Group") return null
            return Echo(id, deviceId, friendlyName(state), areaOf(id)?.let(areaNames::get))
        }

        /**
         * Aus einem Zustand von Home Assistant eine Kachel; null für alles, was keine Kachel bekommt.
         * [stateOf] liefert freigegebene Zustände anderer Entitäten, etwa den Akkusensor des Saugers.
         */
        fun device(state: JSONObject, stateOf: (String) -> JSONObject? = { null }): Device? {
            val id = state.getString("entity_id")
            val domain = id.substringBefore('.')
            val attrs = state.optJSONObject("attributes") ?: JSONObject()
            val value = state.optString("state")
            val kind = when (domain) {
                "light" -> DeviceKind.Light
                "climate" -> DeviceKind.Climate
                "lock" -> DeviceKind.Lock
                "cover" -> DeviceKind.Blinds
                "fan" -> DeviceKind.Fan
                "switch", "input_boolean" -> DeviceKind.Plug
                "media_player" -> if (attrs.optString("device_class") == "tv") DeviceKind.Tv else DeviceKind.Speaker
                "vacuum" -> DeviceKind.Vacuum
                "alarm_control_panel" -> DeviceKind.Alarm
                else -> return null
            }
            if (!visible(id)) return null
            val room = areaOf(id)?.takeIf { it in areaNames } ?: NO_ROOM
            val name = friendlyName(state).removePrefix(areaNames[room].orEmpty()).trim().ifEmpty { friendlyName(state) }
            return when (kind) {
                DeviceKind.Light -> {
                    val brightness = attrs.optDouble("brightness", Double.NaN)
                    Device(
                        id, name, room, kind, isOn = value == "on",
                        level = if (brightness.isNaN()) 100 else (brightness / 255 * 100).roundToInt().coerceIn(1, 100),
                        colorSupport = ColorSupport.of(attrs.optJSONArray("supported_color_modes").strings()),
                        color = lightColor(attrs),
                        minKelvin = attrs.optInt("min_color_temp_kelvin", 2000),
                        maxKelvin = attrs.optInt("max_color_temp_kelvin", 6500),
                    )
                }
                DeviceKind.Blinds -> {
                    val position = attrs.optInt("current_position", if (value == "closed") 0 else 100)
                    Device(id, name, room, kind, isOn = value != "closed", level = position, gate = attrs.optString("device_class") in GateDeviceClasses)
                }
                DeviceKind.Climate -> Device(
                    id, name, room, kind,
                    isOn = value != "off" && value != "unavailable",
                    reading = attrs.optDouble("current_temperature", Double.NaN).takeUnless { it.isNaN() }?.let { formatTemp(it.toFloat()) },
                    target = attrs.optDouble("temperature", attrs.optDouble("target_temp_low", 21.0)).toFloat(),
                    current = attrs.optDouble("current_temperature", Double.NaN).takeUnless { it.isNaN() }?.toFloat(),
                )
                DeviceKind.Vacuum -> vacuum(id, value, attrs, stateOf).let { v -> Device(id, name, room, kind, isOn = v.busy, vacuum = v) }
                DeviceKind.Lock -> Device(id, name, room, kind, isOn = value == "locked")
                DeviceKind.Alarm -> AlarmInfo.of(
                    value, attrs.optInt("supported_features"), attrs.optStringOrNull("code_format"), attrs.optBoolean("code_arm_required", true),
                ).let { a -> Device(id, name, room, kind, isOn = a.armed, alarm = a) }
                DeviceKind.Tv, DeviceKind.Speaker -> Device(id, name, room, kind, isOn = value !in setOf("off", "standby", "unavailable", "unknown"))
                else -> Device(id, name, room, kind, isOn = value == "on")
            }.copy(aliases = aliases(id))
        }

        /**
         * Zustand eines Saugroboters. Akku aus `battery_level`, dem Attribut `battery` (Dreame) oder dem Akkusensor
         * desselben Geräts. Räume: eigene Segmente, wenn die Integration einen Dienst dafür hat ([SegmentServices]),
         * sonst die Bereiche von Home Assistant über `vacuum.clean_area`.
         */
        private fun vacuum(id: String, value: String, attrs: JSONObject, stateOf: (String) -> JSONObject?): VacuumInfo {
            val activity = VacuumActivity.of(value)
            val battery = attrs.optIntOrNull("battery_level") ?: attrs.optIntOrNull("battery")
                ?: entries[id]?.optStringOrNull("device_id")?.let(entitiesByDevice::get).orEmpty().firstNotNullOfOrNull { other ->
                    stateOf(other)?.takeIf { it.optJSONObject("attributes")?.optString("device_class") == "battery" && other.startsWith("sensor.") }
                        ?.optString("state")?.toFloatOrNull()?.roundToInt()
                }
            val features = attrs.optInt("supported_features")
            val segments = if (platforms[id] in SegmentServices) attrs.optJSONObject("rooms")?.let { maps ->
                val parsed = buildMap {
                    maps.keys().forEach { map ->
                        val list = maps.optJSONArray(map) ?: return@forEach
                        put(map, buildList { list.forEachObject { r -> add(r.optString("id") to r.optString("name")) } })
                    }
                }
                vacuumSegments(parsed, attrs.optStringOrNull("selected_map"))
            }.orEmpty() else emptyList()
            val (mode, rooms) = when {
                segments.isNotEmpty() -> VacuumRoomMode.Segments to segments
                features and VacuumFeature.CleanArea != 0 -> VacuumRoomMode.Areas to this.rooms.map { VacuumRoom(it.id, it.name) }
                else -> VacuumRoomMode.None to emptyList()
            }
            val current = attrs.optStringOrNull("current_segment")?.let { c -> segments.firstOrNull { it.id == c }?.name }
            // Teile desselben Geräts (Dreame): Select für den Reinigungsmodus und Kamera mit der Karte.
            val parts = siblings(id).filter(::enabled)
            val modeSelect = parts.filter { it.startsWith("select.") && it.endsWith("_cleaning_mode") && "_room_" !in it }.minByOrNull { it.length }
            val modes = modeSelect?.let(stateOf)?.optJSONObject("attributes")?.optJSONArray("options").strings().filter { it.isNotBlank() }
                .ifEmpty { attrs.optJSONArray("cleaning_mode_list").strings().filter { it.isNotBlank() }.map(::cleaningModeKey) }
            val mapCamera = parts.filter { it.startsWith("camera.") && it.endsWith("_map") }.minByOrNull { it.length }
                ?: parts.firstOrNull { it.startsWith("camera.") && "map" in it && !it.endsWith("_data") }
            val active = attrs.optJSONArray("active_segments")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
                .filter { a -> segments.any { it.id == a } }
            val working = activity == VacuumActivity.Cleaning || activity == VacuumActivity.Paused
            return VacuumInfo(
                activity = activity,
                battery = battery?.coerceIn(0, 100),
                charging = attrs.optBoolean("charging", false),
                error = attrs.optStringOrNull("error")?.takeIf { activity == VacuumActivity.Error && !it.equals("No error", ignoreCase = true) },
                features = features,
                fanSpeed = attrs.optStringOrNull("fan_speed"),
                fanSpeeds = attrs.optJSONArray("fan_speed_list").strings().filter { it.isNotBlank() },
                roomMode = mode,
                rooms = rooms,
                currentRoom = current.takeIf { working },
                cleaningMode = attrs.optStringOrNull("cleaning_mode")?.let(::cleaningModeKey),
                cleaningModes = modes,
                modeSelect = modeSelect,
                mapCamera = mapCamera,
                cleaningMinutes = attrs.optIntOrNull("cleaning_time"),
                cleanedArea = attrs.optIntOrNull("cleaned_area"),
                progress = attrs.optIntOrNull("cleaning_progress"),
                activeRooms = active.takeIf { working }.orEmpty(),
            )
        }

        /** Aktuelle Farbe nach `color_mode`: Weißton in Kelvin oder Farbton und Sättigung. */
        private fun lightColor(attrs: JSONObject): LightColor? {
            if (attrs.optString("color_mode") == "color_temp") {
                return attrs.optInt("color_temp_kelvin", 0).takeIf { it > 0 }?.let { LightColor.White(it) }
            }
            val hs = attrs.optJSONArray("hs_color") ?: return null
            if (hs.length() < 2) return null
            return LightColor.Hs(hs.optDouble(0).toFloat(), hs.optDouble(1).toFloat())
        }

        /** Aliasse aus Home Assistant, sofern [aliasDetails] sie geladen hat. */
        fun aliases(entityId: String): List<String> = details.optJSONObject(entityId)?.optJSONArray("aliases").strings()
    }

    /**
     * Rohdaten der Registry für die Geräte-Freigabe. Entitäten ohne Registry-Eintrag (z. B. aus YAML ohne
     * unique_id) kommen aus den Zuständen dazu, ohne Raum.
     */
    private fun accessCatalog(floors: JSONArray, areas: JSONArray, devices: JSONArray, entities: JSONArray, states: Map<String, JSONObject>): AccessCatalog {
        val deviceList = buildList {
            devices.forEachObject { d ->
                val name = d.optStringOrNull("name_by_user") ?: d.optStringOrNull("name") ?: d.getString("id")
                add(AccessDevice(d.getString("id"), name, d.optStringOrNull("area_id")))
            }
        }
        val deviceNames = deviceList.associate { it.id to it.name }
        val sources = LinkedHashMap<String, AccessEntitySource>()
        entities.forEachObject { e ->
            val id = e.getString("entity_id")
            val deviceId = e.optStringOrNull("device_id")
            val own = e.optStringOrNull("name") ?: e.optStringOrNull("original_name")
            val name = states[id]?.let(::friendlyName)
                ?: listOfNotNull(deviceId?.let(deviceNames::get).takeIf { e.optBoolean("has_entity_name") }, own).joinToString(" ").ifBlank { id.substringAfter('.') }
            sources[id] = AccessEntitySource(
                id = id,
                name = name,
                areaId = e.optStringOrNull("area_id"),
                deviceId = deviceId,
                deviceClass = e.optStringOrNull("device_class") ?: e.optStringOrNull("original_device_class")
                    ?: states[id]?.optJSONObject("attributes")?.optStringOrNull("device_class"),
                hidden = !e.isNull("hidden_by"),
                disabled = !e.isNull("disabled_by"),
                category = e.optStringOrNull("entity_category"),
            )
        }
        states.forEach { (id, state) ->
            if (id !in sources) {
                sources[id] = AccessEntitySource(id, friendlyName(state), deviceClass = state.optJSONObject("attributes")?.optStringOrNull("device_class"))
            }
        }
        return AccessCatalog(
            floors = buildList {
                floors.forEachObject { f -> add(AccessFloor(f.getString("floor_id"), f.getString("name"), if (f.isNull("level")) null else f.optInt("level"))) }
            },
            areas = buildList { areas.forEachObject { add(AccessArea(it.getString("area_id"), it.getString("name"), it.optStringOrNull("floor_id"))) } },
            devices = deviceList,
            entities = sources.values.toList(),
        )
    }

    /** Raum für Geräte ohne Bereich in Home Assistant („Weitere Geräte“). */
    const val NO_ROOM = "_none"
    /**
     * Wie lange [callAndWait] auf die Bestätigung wartet. Lokale Schalter antworten schnell; Cloud-Integrationen
     * (To-do-Listen, Saugroboter, Kalender, Alarmanlagen) brauchen oft mehrere Sekunden.
     */
    internal fun confirmTimeoutMs(domain: String): Long = if (domain in FastDomains) 8_000L else 15_000L
    private val FastDomains = setOf("light", "switch", "input_boolean", "fan", "scene", "script")
    private const val MIN_BACKOFF_MS = 2_000L
    private const val MAX_BACKOFF_MS = 60_000L

    /** Wartezeit, wenn Home Assistant das Erneuern des Tokens abweist (z. B. IP-Sperre). */
    private const val BLOCKED_RETRY_MS = 10 * 60_000L

    /** Höchstens so oft wird der letzte Stand für den nächsten Kaltstart gesichert. */
    private const val SNAPSHOT_INTERVAL_MS = 30_000L

    /** Entprellen von [Session.publish] bei Massenänderungen (neue/entfernte Entitäten). */
    private const val PUBLISH_DEBOUNCE_MS = 200L
    private const val SUN = "sun.sun"
    private val RegistryEvents = listOf("area_registry_updated", "device_registry_updated", "entity_registry_updated", "label_registry_updated")
    private const val COVER_SET_POSITION = 4

    /** Integrationen, deren Sauger einzelne Kartensegmente reinigen: Plattform → (Domain, Dienst mit `segments`). */
    private val SegmentServices = mapOf("dreame_vacuum" to ("dreame_vacuum" to "vacuum_clean_segment"))
    private val FavoriteLabelNames = setOf("favorit", "favoriten", "favorite", "favorites", "home-dash", "homedash", "heimdash")

    /** Ohne Label „Favorit“: Heizung, Schlösser und die ersten Lichter und Schalter, damit das Home-Face nicht leer ist. */
    private fun defaultFavorites(devices: List<Device>): Set<String> = buildSet {
        devices.firstOrNull { it.kind == DeviceKind.Climate }?.let { add(it.id) }
        devices.filter { it.kind == DeviceKind.Lock }.take(2).forEach { add(it.id) }
        devices.filter { it.kind != DeviceKind.Climate && it.kind != DeviceKind.Lock }.take(8 - size).forEach { add(it.id) }
    }

    private fun friendlyName(state: JSONObject) =
        state.optJSONObject("attributes")?.optString("friendly_name")?.takeIf { it.isNotBlank() } ?: state.getString("entity_id").substringAfter('.')

    private fun sceneIcon(name: String): Int {
        val n = name.lowercase(Locale.GERMAN)
        return when {
            "morgen" in n || "morning" in n -> R.drawable.ic_wb_sunny
            "koch" in n || "essen" in n || "dinner" in n -> R.drawable.ic_restaurant
            "film" in n || "kino" in n || "tv" in n || "movie" in n -> R.drawable.ic_tv
            "nacht" in n || "schlaf" in n || "night" in n -> R.drawable.ic_bedtime
            "abend" in n || "evening" in n -> R.drawable.ic_wb_twilight
            "weg" in n || "away" in n || "urlaub" in n -> R.drawable.ic_lock
            else -> R.drawable.ic_lightbulb
        }
    }
}

private class HaClosedException : Exception("Verbindung geschlossen")

private fun JSONObject.array(): JSONArray = optJSONArray("result") ?: JSONArray()

private inline fun JSONArray.forEachObject(action: (JSONObject) -> Unit) {
    for (i in 0 until length()) optJSONObject(i)?.let(action)
}

private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else List(length()) { optString(it) }

private fun JSONObject.optStringOrNull(key: String): String? = if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

private fun JSONObject.optIntOrNull(key: String): Int? = if (!has(key) || isNull(key)) null else optDouble(key, Double.NaN).takeUnless { it.isNaN() }?.roundToInt()

/** Kamera aus Home Assistant; [available] ist falsch, solange sie als „unavailable“ gemeldet wird. */
/** [roomId]: Bereich in Home Assistant (Entität vor Gerät), damit die Raum-Kachel das Bild zeigen kann. */
data class HaCamera(val id: String, val name: String, val available: Boolean, val roomId: String? = null)

/** Eine Assist-Pipeline aus Home Assistant; [stt]: Spracherkennung (etwa `stt.faster_whisper`), [wakeWord]: Wakeword-Erkennung. */
data class AssistPipeline(val id: String, val name: String, val stt: String?, val wakeWord: String?, val preferred: Boolean)

/**
 * Ein laufender `assist_pipeline/run`. Audio geht als Binärnachricht mit vorangestellter Handler-ID an Home Assistant
 * (16 kHz, Mono, PCM 16 Bit); eine leere Nachricht beendet den Audiostrom. Darf von jedem Thread benutzt werden.
 */
class AssistRun internal constructor(
    val id: Int,
    private val send: (ByteArray) -> Boolean,
    private val onClose: () -> Unit,
) {
    /** Kommt mit dem Ereignis `run-start` (`runner_data.stt_binary_handler_id`); vorher geht kein Audio raus. */
    @Volatile var handler: Int = -1

    val ready get() = handler >= 0

    fun audio(pcm: ByteArray, count: Int = pcm.size): Boolean {
        val h = handler
        if (h < 0) return false
        val message = ByteArray(count + 1)
        message[0] = h.toByte()
        System.arraycopy(pcm, 0, message, 1, count)
        return send(message)
    }

    /** Audio zu Ende; Home Assistant wertet dann aus. */
    fun end() {
        val h = handler
        if (h >= 0) send(byteArrayOf(h.toByte()))
    }

    /** Keine Ereignisse mehr annehmen. */
    fun close() = onClose()

    companion object {
        /** Handler-ID aus dem Ereignis `run-start`, sonst null. */
        fun handlerOf(event: JSONObject): Int? =
            event.optJSONObject("data")?.optJSONObject("runner_data")?.takeIf { it.has("stt_binary_handler_id") && !it.isNull("stt_binary_handler_id") }
                ?.optInt("stt_binary_handler_id")
    }
}
