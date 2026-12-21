package de.heimdash.data

import de.heimdash.AppLanguage

import de.heimdash.tr
import androidx.annotation.DrawableRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import de.heimdash.R
import de.heimdash.ui.theme.HdColors

enum class DeviceKind(@DrawableRes val icon: Int, val color: Color, val hasLevel: Boolean) {
    Light(R.drawable.ic_lightbulb, HdColors.Light, hasLevel = true),
    Climate(R.drawable.ic_thermostat, HdColors.Climate, hasLevel = false),
    Lock(R.drawable.ic_lock, HdColors.Lock, hasLevel = false),
    Blinds(R.drawable.ic_blinds, HdColors.Blinds, hasLevel = true),
    Fan(R.drawable.ic_mode_fan, HdColors.Fan, hasLevel = false),
    Plug(R.drawable.ic_power, HdColors.Plug, hasLevel = false),
    Tv(R.drawable.ic_tv, HdColors.Media, hasLevel = false),
    Speaker(R.drawable.ic_speaker, HdColors.Media, hasLevel = false),
    Vacuum(R.drawable.ic_robot_vacuum, HdColors.Vacuum, hasLevel = false),
    Alarm(R.drawable.ic_alarm_siren, HdColors.Alarm, hasLevel = false),
    ;

    /** Langes Drücken öffnet eine eigene Ansicht: Regler oder, beim Saugroboter und der Alarmanlage, ihre Steuerung. */
    val hasDetail get() = hasLevel || this == Vacuum || this == Alarm

    /** Antippen öffnet die eigene Ansicht statt zu schalten: Eine Alarmanlage schaltet man nie aus Versehen. */
    /** Antippen öffnet das Vollbild statt zu schalten: Alarmanlage und Saugroboter fahren bzw. schalten nur ausdrücklich. */
    val tapOpensDetail get() = this == Alarm || this == Vacuum
}

/**
 * [aliases]: weitere Namen aus Home Assistant, unter denen die Sprachsteuerung Raum, Gerät oder Szene findet.
 * [icon]: Symbol des Bereichs in Home Assistant (`mdi:sofa`), Grundlage für das Raumsymbol ([RoomIcons]).
 */
data class Room(val id: String, val name: String, val aliases: List<String> = emptyList(), val icon: String? = null)

data class Device(
    val id: String,
    val name: String,
    val roomId: String,
    val kind: DeviceKind,
    val isOn: Boolean,
    val level: Int = 100,
    val reading: String? = null,
    val target: Float = 21f,
    val favorite: Boolean = false,
    val aliases: List<String> = emptyList(),
    /** Nur bei Lichtern: Farbe und Weißtöne, die es kann, und die aktuelle Farbe. */
    val colorSupport: ColorSupport = ColorSupport.None,
    val color: LightColor? = null,
    val minKelvin: Int = 2000,
    val maxKelvin: Int = 6500,
    /** Nur bei Thermostaten: gemessene Raumtemperatur in °C. */
    val current: Float? = null,
    /** Nur beim Saugroboter: Zustand, Akku und Räume. */
    val vacuum: VacuumInfo? = null,
    /** Nur bei Alarmanlagen: Zustand, Modi und ob ein Code nötig ist. */
    val alarm: AlarmInfo? = null,
    /** Nur bei Abdeckungen: Tür oder Tor ([GateDeviceClasses]); Öffnen nur mit PIN bzw. Rückfrage ([SecureActions]). */
    val gate: Boolean = false,
)

data class Scene(val id: String, val name: String, @DrawableRes val icon: Int, val aliases: List<String> = emptyList())

fun Device.statusText(): String = when (kind) {
    DeviceKind.Light -> if (isOn) "$level %" else tr(R.string.dh_off)
    DeviceKind.Blinds -> when {
        !isOn -> tr(R.string.dh_closed)
        level >= 100 -> tr(R.string.dh_open)
        else -> tr(R.string.dh_pct_open, level)
    }
    DeviceKind.Climate -> if (isOn) tr(R.string.dh_heating_to, formatTemp(target)) else tr(R.string.dh_off_reading, reading ?: "")
    DeviceKind.Lock -> if (isOn) tr(R.string.dh_locked) else tr(R.string.dh_unlocked)
    DeviceKind.Vacuum -> vacuum?.summary ?: if (isOn) tr(R.string.dh_cleaning) else tr(R.string.dh_ready)
    DeviceKind.Alarm -> alarm?.label ?: if (isOn) tr(R.string.dh_armed) else tr(R.string.dh_off)
    else -> if (isOn) tr(R.string.dh_on) else tr(R.string.dh_off)
}

fun formatTemp(value: Float): String = if (value % 1f == 0f) "${value.toInt()}°" else "%.1f°".format(AppLanguage.locale, value)

/**
 * Gegenstelle für Befehle, sobald ein echtes Zuhause verbunden ist (siehe [HomeAssistant]).
 * [HomeState] zeigt jede Änderung sofort an; die Gegenstelle meldet danach den echten Zustand zurück.
 */
interface HomeRemote {
    fun toggle(device: Device)
    fun setLevel(device: Device, level: Int)
    fun setTarget(device: Device, target: Float)
    fun activate(scene: Scene)

    /**
     * Für Sprachbefehle: mehrere Lichter in einem Aufruf schalten und auf die Antwort warten.
     * [level] `null` behält die Helligkeit. Wirft, wenn der Befehl abgelehnt wird oder keine Antwort kommt.
     */
    suspend fun setLights(ids: List<String>, on: Boolean, level: Int? = null)

    /** Wie [activate], wartet aber auf die Antwort; wirft bei Fehler. */
    suspend fun activateAndWait(scene: Scene)

    /** Für Sprachbefehle: Farbe (und optional Helligkeit) setzen und auf die Antwort warten; wirft bei Fehler. */
    suspend fun setLightColor(ids: List<String>, color: LightColor, level: Int? = null) = sendLights(ids, level, color)

    /**
     * Für Regler: mehrere Lichter in einem Aufruf auf Helligkeit und/oder Farbe setzen, ohne auf die Antwort
     * zu warten. [level] 0 schaltet aus. Gedrosselt wird vorher (siehe [CommandThrottle]).
     */
    fun sendLights(ids: List<String>, level: Int? = null, color: LightColor? = null) = Unit

    suspend fun controlClimate(ids: List<String>, temperature: Float?, mode: String?) {
        throw UnsupportedOperationException("Heizungssteuerung nicht verfügbar")
    }
    suspend fun controlCovers(ids: List<String>, action: String, position: Int?) {
        throw UnsupportedOperationException("Rollladensteuerung nicht verfügbar")
    }

    /** Steckdosen, Schalter und Ventilatoren ein- oder ausschalten und auf die Antwort warten; wirft bei Fehler. */
    suspend fun setSwitches(ids: List<String>, on: Boolean) {
        throw UnsupportedOperationException("Schalter nicht verfügbar")
    }

    /** Saugroboter: Befehl senden und auf die Antwort warten; wirft bei Ablehnung. */
    /** [mop]: nur bei [VacuumCommand.Start] – wischen statt nur saugen. */
    suspend fun vacuumCommand(id: String, command: VacuumCommand, mop: Boolean = false) {
        throw UnsupportedOperationException("Saugroboter nicht verfügbar")
    }

    /** Saugroboter: nur diese Räume ([VacuumRoom.id]) reinigen, mit [mop] auch wischen; wirft bei Ablehnung. */
    suspend fun vacuumCleanRooms(id: String, rooms: List<String>, mop: Boolean = false) {
        throw UnsupportedOperationException("Raumreinigung nicht verfügbar")
    }

    /** Saugroboter: Saugstufe setzen; wirft bei Ablehnung. */
    suspend fun vacuumFanSpeed(id: String, speed: String) {
        throw UnsupportedOperationException("Saugstufe nicht verfügbar")
    }

    /** Alarmanlage scharf schalten ([mode]) oder ausschalten (null), mit [code], wenn sie einen verlangt; wirft bei Ablehnung. */
    suspend fun alarmCommand(id: String, mode: AlarmMode?, code: String?) {
        throw UnsupportedOperationException("Alarmanlage nicht verfügbar")
    }
}

/** Alarmanlage der Demo: aus, mit drei Modi und ohne Code. */
private val DemoAlarm = AlarmInfo("disarmed", listOf(AlarmMode.Home, AlarmMode.Away, AlarmMode.Night))

/** Saugroboter der Demo: an der Ladestation, mit eigenen Räumen. */
private val DemoVacuum = VacuumInfo(
    VacuumActivity.Docked, battery = 100, features = VacuumFeature.Start or VacuumFeature.Pause or VacuumFeature.ReturnHome or
        VacuumFeature.FanSpeed or VacuumFeature.Locate,
    fanSpeed = "standard", fanSpeeds = listOf("silent", "standard", "strong", "turbo"),
    roomMode = VacuumRoomMode.Segments,
    rooms = listOf(VacuumRoom("1", tr(R.string.dh_r_living)), VacuumRoom("2", tr(R.string.dh_r_kitchen)), VacuumRoom("3", tr(R.string.dh_r_bedroom)), VacuumRoom("4", tr(R.string.dh_r_hall))),
    cleaningMode = "sweeping",
    cleaningModes = listOf("sweeping", "mopping", "sweeping_and_mopping", "mopping_after_sweeping"),
    modeSelect = "select.demo_cleaning_mode",
)

/** Geräte, deren An/Aus nach einem Befehl gehalten wird, bis Home Assistant es bestätigt. */
private val Switchable = setOf(DeviceKind.Light, DeviceKind.Plug, DeviceKind.Fan)

/**
 * Ob ein Home-Assistant-Zugang hinterlegt ist; von [HomeAssistant] gepflegt. Eigenes Objekt, damit [HomeState]
 * (auch in Tests und Vorschauen) nicht das ganze HomeAssistant-Objekt laden muss.
 */
internal object HaConfigured {
    @Volatile var value = false
}

/** Das Zuhause der Oberfläche: Demo-Daten ohne Zugang, sonst der Stand aus [HomeAssistant]. */
class HomeState {
    val rooms = mutableStateListOf(
        Room("living", tr(R.string.dh_r_living)),
        Room("kitchen", tr(R.string.dh_r_kitchen)),
        Room("bedroom", tr(R.string.dh_r_bedroom)),
        Room("office", tr(R.string.dh_r_office)),
        Room("hall", tr(R.string.dh_r_hall)),
        Room("outside", tr(R.string.dh_r_outside)),
    )

    val scenes = mutableStateListOf(
        Scene("morning", tr(R.string.dh_s_morning), R.drawable.ic_wb_sunny),
        Scene("cooking", tr(R.string.dh_s_cooking), R.drawable.ic_restaurant),
        Scene("movie", tr(R.string.dh_s_movie), R.drawable.ic_tv),
        Scene("night", tr(R.string.dh_s_night), R.drawable.ic_lock),
    )

    val devices = mutableStateListOf(
        Device("l1", tr(R.string.dh_d_ceiling), "living", DeviceKind.Light, isOn = true, level = 80, favorite = true),
        Device("l2", tr(R.string.dh_d_floor), "living", DeviceKind.Light, isOn = false, level = 40),
        Device("c1", tr(R.string.dh_d_heating), "living", DeviceKind.Climate, isOn = true, reading = "20,4°", target = 21.5f, favorite = true, current = 20.4f),
        Device("b1", tr(R.string.dh_d_blinds), "living", DeviceKind.Blinds, isOn = true, level = 100, favorite = true),
        Device("t1", tr(R.string.dh_d_tv), "living", DeviceKind.Tv, isOn = false),
        Device("s1", tr(R.string.dh_d_speaker), "living", DeviceKind.Speaker, isOn = true, favorite = true),
        Device("l3", tr(R.string.dh_d_counter), "kitchen", DeviceKind.Light, isOn = true, level = 100, favorite = true),
        Device("l4", tr(R.string.dh_d_dining), "kitchen", DeviceKind.Light, isOn = false, level = 70),
        Device("p1", tr(R.string.dh_d_coffee), "kitchen", DeviceKind.Plug, isOn = false, favorite = true),
        Device("f1", tr(R.string.dh_d_hood), "kitchen", DeviceKind.Fan, isOn = false, favorite = true),
        Device("l5", tr(R.string.dh_d_nightstand), "bedroom", DeviceKind.Light, isOn = false, level = 30, favorite = true),
        Device("c2", tr(R.string.dh_d_heating), "bedroom", DeviceKind.Climate, isOn = false, reading = "19,0°", target = 19f, current = 19f),
        Device("b2", tr(R.string.dh_d_blinds), "bedroom", DeviceKind.Blinds, isOn = false, level = 0),
        Device("l6", tr(R.string.dh_d_desk), "office", DeviceKind.Light, isOn = false, level = 100),
        Device("p2", tr(R.string.dh_d_monitor), "office", DeviceKind.Plug, isOn = false),
        Device("k1", tr(R.string.dh_d_front_door), "hall", DeviceKind.Lock, isOn = true, favorite = true),
        Device("l7", tr(R.string.dh_d_hall_light), "hall", DeviceKind.Light, isOn = false, level = 60, favorite = true),
        Device("v1", tr(R.string.dh_d_vacuum), "hall", DeviceKind.Vacuum, isOn = false, vacuum = DemoVacuum),
        Device("a1", tr(R.string.dh_d_alarm), "hall", DeviceKind.Alarm, isOn = false, alarm = DemoAlarm),
        Device("l8", tr(R.string.dh_d_outdoor), "outside", DeviceKind.Light, isOn = false, level = 100),
        Device("l9", tr(R.string.dh_d_garden), "outside", DeviceKind.Light, isOn = false, level = 70),
    )

    /** Temperatursensoren für die Raumklima-Kacheln (siehe [ClimateSensor]). */
    val climateSensors = mutableStateListOf(
        ClimateSensor("sensor.wohnzimmer_temperatur", tr(R.string.dh_s_living_temp), "living", 22.4f, 48f),
        ClimateSensor("sensor.schlafzimmer_temperatur", tr(R.string.dh_s_bedroom_temp), "bedroom", 19.6f, 55f),
    )

    private val demoRooms = rooms.toList()
    private val demoClimate = climateSensors.toList()
    private val demoScenes = scenes.toList()
    private val demoDevices = devices.toList()

    /** Erwartete Zustände nach eigenen Befehlen, bis Home Assistant sie bestätigt. */
    private val pending = PendingStates(clock = { System.nanoTime() / 1_000_000 })

    /**
     * Gesetzt, sobald Home Assistant eingerichtet ist (auch ohne laufende Verbindung: dann gehen Befehle nicht raus
     * und die Kacheln springen zurück). Null nur ohne Zugang; dann steuert die Oberfläche die Demo.
     */
    var remote: HomeRemote? = null
        private set

    init {
        // Mit hinterlegtem Zugang nie die Demo zeigen, auch nicht für einen Moment beim Start.
        if (HaConfigured.value) clearForHomeAssistant(HomeAssistant)
    }

    /** Leeres Zuhause für Home Assistant, bis der echte (oder zuletzt gesicherte) Stand da ist. */
    fun clearForHomeAssistant(remote: HomeRemote) {
        this.remote = remote
        rooms.clear()
        devices.clear()
        scenes.clear()
        climateSensors.clear()
    }

    /** Setzt ein Gerät auf einen bestätigten Stand zurück, etwa wenn ein Befehl ohne Verbindung nicht rausging. */
    fun revert(device: Device) {
        pending.clear(listOf(device.id))
        val i = devices.indexOfFirst { it.id == device.id }
        if (i >= 0 && devices[i] != device) devices[i] = device
    }

    /** Ersetzt die Demo durch das echte Zuhause. Leere Räume werden ausgeblendet. */
    fun replaceWith(remote: HomeRemote, rooms: List<Room>, devices: List<Device>, scenes: List<Scene>, climate: List<ClimateSensor> = emptyList()) {
        this.remote = remote
        this.rooms.setAll(rooms.filter { r -> devices.any { it.roomId == r.id } || climate.any { it.roomId == r.id } })
        this.devices.setAll(devices)
        this.scenes.setAll(scenes)
        updateClimate(climate)
    }

    /** Neue Messwerte der Temperatursensoren; ändert die Liste nur, wenn sich etwas geändert hat. */
    fun updateClimate(climate: List<ClimateSensor>) {
        if (climateSensors.toList() != climate) climateSensors.setAll(climate)
    }

    fun climate(id: String) = climateSensors.firstOrNull { it.id == id }

    /** Neuer Zustand eines einzelnen Geräts, z. B. weil jemand am Schalter gedrückt hat. */
    fun updateDevice(device: Device) {
        val i = devices.indexOfFirst { it.id == device.id }
        if (i < 0) return
        // Solange ein eigener Befehl unterwegs ist, überschreiben Zwischenstände (z. B. ausdimmende Lampen) die Anzeige nicht.
        val shown = pending.reconcile(device)
        if (devices[i] != shown) devices[i] = shown
    }

    /** Zurück zur Demo, z. B. nach dem Trennen von Home Assistant. */
    fun resetToDemo() {
        remote = null
        rooms.setAll(demoRooms)
        devices.setAll(demoDevices)
        scenes.setAll(demoScenes)
        climateSensors.setAll(demoClimate)
    }

    val timers = Timers()

    val music = NowPlaying()

    /** Türsummer: bis zu diesem Zeitpunkt (uptime ms) summt er. */
    var buzzingUntil by mutableLongStateOf(0L)
        private set

    fun buzz(nowMs: Long, durationMs: Long = 3_000) {
        buzzingUntil = nowMs + durationMs
    }

    fun devicesIn(roomId: String?) = if (roomId == null) devices.toList() else devices.filter { it.roomId == roomId }

    fun device(id: String) = devices.firstOrNull { it.id == id }

    fun roomName(roomId: String) = rooms.firstOrNull { it.id == roomId }?.name ?: ""

    fun adjustTarget(id: String, delta: Float) {
        val before = device(id) ?: return
        update(id) { it.copy(target = (it.target + delta).coerceIn(5f, 30f), isOn = true) }
        remote?.setTarget(before, device(id)!!.target)
    }

    fun toggle(id: String) {
        val before = device(id) ?: return
        // Alarmanlagen und Saugroboter schalten nur über ihr Vollbild bzw. per Sprache, nie per Antippen
        // ([DeviceKind.tapOpensDetail]): Ein versehentlicher Tipp soll den Sauger nicht losschicken.
        if (before.kind == DeviceKind.Alarm || before.kind == DeviceKind.Vacuum) return
        // Aufschließen und Tore öffnen erst nach PIN bzw. Rückfrage; bis dahin bleibt die Kachel, wie sie ist.
        if (before.toggleOpensSecured()) {
            SecureActions.ask(SecureRequest(before, run = { device(id)?.takeIf { it.toggleOpensSecured() }?.let(::sendToggle) }))
            return
        }
        sendToggle(before)
    }

    private fun sendToggle(before: Device) {
        val id = before.id
        update(id) {
            val turningOn = !it.isOn
            it.copy(isOn = turningOn, level = if (turningOn && it.level == 0) 100 else it.level)
        }
        if (before.kind in Switchable) pending.expect(listOf(id), on = !before.isOn)
        remote?.toggle(before)
    }

    fun setLevel(id: String, level: Int) {
        val before = device(id) ?: return
        if (before.levelOpensSecured(level)) {
            SecureActions.ask(SecureRequest(before, run = { device(id)?.let { sendSetLevel(it, level) } }))
            return
        }
        sendSetLevel(before, level)
    }

    private fun sendSetLevel(before: Device, level: Int) {
        val id = before.id
        update(id) { it.copy(level = level, isOn = level > 0) }
        if (before.kind == DeviceKind.Light) pending.expect(listOf(id), on = level > 0, level = level.takeIf { it > 0 })
        remote?.setLevel(before, level)
    }

    /** Regler: Helligkeit sofort anzeigen, ohne zu senden; gesendet wird gedrosselt mit [sendLevel]. */
    fun showLevel(ids: List<String>, level: Int) {
        // Tore zeigen erst nach der Freigabe einen neuen Stand ([sendLevel]).
        ids.filterNot { device(it)?.gate == true }.forEach { id -> update(id) { it.copy(level = if (level > 0) level else it.level, isOn = level > 0) } }
        pending.expect(ids.filter { device(it)?.kind == DeviceKind.Light }, on = level > 0, level = level.takeIf { it > 0 })
    }

    /** Lichter in einem Aufruf, alles andere (Rollläden) einzeln. */
    fun sendLevel(ids: List<String>, level: Int) {
        val r = remote ?: return
        val (lights, others) = ids.mapNotNull(::device).partition { it.kind == DeviceKind.Light }
        if (lights.isNotEmpty()) r.sendLights(lights.map { it.id }, level = level)
        others.forEach { d ->
            if (d.levelOpensSecured(level)) {
                SecureActions.ask(SecureRequest(d, run = { device(d.id)?.let { sendSetLevel(it, level) } }))
            } else {
                r.setLevel(d, level)
            }
        }
    }

    /** Farbe sofort anzeigen; schaltet ausgeschaltete Lichter ein, wie Home Assistant es beim Senden tut. */
    fun showColor(ids: List<String>, color: LightColor) {
        ids.forEach { id -> update(id) { it.copy(color = color, isOn = true) } }
        pending.expect(ids, on = true)
    }

    fun sendColor(ids: List<String>, color: LightColor) {
        remote?.sendLights(ids, color = color)
    }

    /**
     * Für Sprachbefehle: Lichter sofort anzeigen und bei Home Assistant auf die Bestätigung warten.
     * Wirft, wenn Home Assistant ablehnt oder nicht antwortet; der echte Zustand kommt dann von dort zurück.
     */
    suspend fun setLights(ids: List<String>, on: Boolean, level: Int? = null) {
        val lights = ids.filter { device(it)?.kind == DeviceKind.Light }
        if (lights.isEmpty()) return
        lights.forEach { id ->
            update(id) { it.copy(isOn = on, level = level ?: if (on && it.level == 0) 100 else it.level) }
        }
        pending.expect(lights, on = on, level = level?.takeIf { on })
        try {
            remote?.setLights(lights, on, level)
        } catch (e: Exception) {
            // Home Assistant hat den echten Zustand schon neu gemeldet; er gilt ab jetzt wieder.
            pending.clear(lights)
            throw e
        }
    }

    /** Für Sprachbefehle: Steckdosen, Schalter und Ventilatoren schalten und auf die Bestätigung warten. */
    suspend fun setSwitches(ids: List<String>, on: Boolean) {
        val targets = ids.filter { device(it)?.kind in setOf(DeviceKind.Plug, DeviceKind.Fan) }
        if (targets.isEmpty()) return
        remote?.setSwitches(targets, on)
        targets.forEach { id -> update(id) { it.copy(isOn = on) } }
    }

    /** Für Sprachbefehle: Farbe sofort anzeigen und bei Home Assistant auf die Bestätigung warten. */
    suspend fun setLightColor(ids: List<String>, color: LightColor, level: Int? = null) {
        val lights = ids.filter { device(it)?.kind == DeviceKind.Light }
        if (lights.isEmpty()) return
        lights.forEach { id -> update(id) { it.copy(color = color, isOn = true, level = level ?: if (it.level == 0) 100 else it.level) } }
        pending.expect(lights, on = true, level = level)
        try {
            remote?.setLightColor(lights, color, level)
        } catch (e: Exception) {
            pending.clear(lights)
            throw e
        }
    }

    suspend fun controlClimate(ids: List<String>, temperature: Float?, mode: String?) {
        require(ids.isNotEmpty() && ids.all { device(it)?.kind == DeviceKind.Climate })
        require(temperature == null || temperature.isFinite() && temperature in 5f..30f)
        remote?.controlClimate(ids, temperature, mode)
        ids.forEach { id -> update(id) { it.copy(target = temperature ?: it.target, isOn = mode?.let { m -> m != "off" } ?: it.isOn) } }
    }

    suspend fun controlCovers(ids: List<String>, action: String, position: Int?) {
        require(ids.isNotEmpty() && ids.all { device(it)?.kind == DeviceKind.Blinds })
        // Türen und Tore nie per Sprache oder KI, auch nicht in der Demo (siehe [SecureActions]).
        require(ids.none { device(it)?.gate == true }) { SecureActions.voiceRefusal() }
        require(action in setOf("open", "close", "stop", "position"))
        require(action != "position" || position != null && position in 0..100)
        remote?.controlCovers(ids, action, position)
        val level = when (action) { "open" -> 100; "close" -> 0; "position" -> position; else -> null }
        if (level != null) ids.forEach { id -> update(id) { it.copy(level = level, isOn = level > 0) } }
    }

    /**
     * Saugroboter steuern. Mit Home Assistant kommt der echte Zustand danach von dort; in der Demo
     * ändert sich die Anzeige sofort. Wirft, wenn Home Assistant ablehnt.
     */
    suspend fun vacuumCommand(id: String, command: VacuumCommand, mop: Boolean = false) {
        require(device(id)?.kind == DeviceKind.Vacuum)
        remote?.let { return it.vacuumCommand(id, command, mop) }
        val next = when (command) {
            VacuumCommand.Start -> VacuumActivity.Cleaning
            VacuumCommand.Pause -> VacuumActivity.Paused
            VacuumCommand.Return -> VacuumActivity.Docked
            VacuumCommand.Locate -> return
        }
        updateVacuum(id) {
            val fresh = command == VacuumCommand.Start && it.activity != VacuumActivity.Paused
            it.copy(
                activity = next, currentRoom = null,
                cleaningMode = if (fresh) cleaningModeFor(mop, it.cleaningModes)?.let(::cleaningModeKey) ?: it.cleaningMode else it.cleaningMode,
                activeRooms = if (fresh || next == VacuumActivity.Docked) emptyList() else it.activeRooms,
            )
        }
    }

    suspend fun vacuumCleanRooms(id: String, rooms: List<String>, mop: Boolean = false) {
        val info = device(id)?.vacuum ?: return
        require(rooms.isNotEmpty() && rooms.all { r -> info.rooms.any { it.id == r } })
        remote?.let { return it.vacuumCleanRooms(id, rooms, mop) }
        updateVacuum(id) { v ->
            v.copy(
                activity = VacuumActivity.Cleaning, currentRoom = v.rooms.firstOrNull { it.id == rooms.first() }?.name, activeRooms = rooms,
                cleaningMode = cleaningModeFor(mop, v.cleaningModes)?.let(::cleaningModeKey) ?: v.cleaningMode,
            )
        }
    }

    suspend fun vacuumFanSpeed(id: String, speed: String) {
        val info = device(id)?.vacuum ?: return
        require(speed in info.fanSpeeds)
        remote?.let { return it.vacuumFanSpeed(id, speed) }
        updateVacuum(id) { it.copy(fanSpeed = speed) }
    }

    /** Alarmanlage scharf schalten ([mode]) oder ausschalten (null); bei Home Assistant mit Antwort, wirft bei Ablehnung. */
    suspend fun alarmCommand(id: String, mode: AlarmMode?, code: String?) {
        val info = device(id)?.alarm ?: return
        require(mode == null || mode in info.modes) { "Dieser Modus wird nicht unterstützt" }
        remote?.let { return it.alarmCommand(id, mode, code) }
        val next = info.copy(state = mode?.state ?: "disarmed")
        update(id) { it.copy(alarm = next, isOn = next.armed) }
    }

    private fun updateVacuum(id: String, transform: (VacuumInfo) -> VacuumInfo) = update(id) { d ->
        val v = transform(d.vacuum ?: return@update d)
        d.copy(vacuum = v, isOn = v.busy)
    }

    /** Wie [activate], wartet bei Home Assistant aber auf die Bestätigung. */
    suspend fun activateAndWait(scene: Scene) {
        remote?.let { return it.activateAndWait(scene) }
        activate(scene)
    }

    fun activate(scene: Scene) {
        remote?.let { return it.activate(scene) }
        when (scene.id) {
            "morning" -> devices.indices.forEach { i ->
                val d = devices[i]
                if (d.kind == DeviceKind.Blinds) devices[i] = d.copy(isOn = true, level = 100)
                if (d.kind == DeviceKind.Climate) devices[i] = d.copy(isOn = true)
            }
            "cooking" -> devices.indices.forEach { i ->
                val d = devices[i]
                if (d.roomId == "kitchen" && d.kind == DeviceKind.Light) devices[i] = d.copy(isOn = true, level = 100)
            }
            "movie" -> devices.indices.forEach { i ->
                val d = devices[i]
                if (d.roomId == "living") when (d.kind) {
                    DeviceKind.Light -> devices[i] = d.copy(isOn = true, level = 15)
                    DeviceKind.Tv -> devices[i] = d.copy(isOn = true)
                    DeviceKind.Blinds -> devices[i] = d.copy(isOn = false, level = 0)
                    else -> Unit
                }
            }
            "night" -> devices.indices.forEach { i ->
                val d = devices[i]
                when (d.kind) {
                    DeviceKind.Light, DeviceKind.Tv, DeviceKind.Plug -> devices[i] = d.copy(isOn = false)
                    DeviceKind.Lock -> devices[i] = d.copy(isOn = true)
                    else -> Unit
                }
            }
        }
    }

    private fun <T> MutableList<T>.setAll(items: List<T>) {
        clear()
        addAll(items)
    }

    private inline fun update(id: String, transform: (Device) -> Device) {
        val i = devices.indexOfFirst { it.id == id }
        if (i >= 0) devices[i] = transform(devices[i])
    }
}
