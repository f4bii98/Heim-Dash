package de.heimdash.assistant

import de.heimdash.assistant.intent.Catalog
import de.heimdash.assistant.intent.Command
import de.heimdash.assistant.intent.Interpretation
import de.heimdash.assistant.intent.MediaAction
import de.heimdash.assistant.ai.MusicControl
import de.heimdash.data.formatTemp
import de.heimdash.data.DeviceKind
import de.heimdash.data.EntityAccess
import de.heimdash.data.HomeAssistant
import de.heimdash.data.HomeState
import de.heimdash.data.LightColor
import de.heimdash.data.NamedColor
import de.heimdash.data.TimerKind
import de.heimdash.data.VacuumActivity
import de.heimdash.data.VacuumCommand
import de.heimdash.data.roomList
import de.heimdash.data.vacuumDisplayName
import de.heimdash.data.WeatherReport
import de.heimdash.data.TimerEntry
import de.heimdash.data.TimerPhase
import de.heimdash.data.SecureActions
import de.heimdash.data.clockText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale

/**
 * Das Zuhause so, wie die Sprachsteuerung es sieht. [hereRoomId] ist der Raum dieses Tablets.
 * [HomeState] enthält mit Home Assistant nur freigegebene Entitäten (siehe [EntityAccess]); mehr bekommt
 * auch eine KI nicht zu sehen.
 */
fun HomeState.voiceCatalog(hereRoomId: String? = null) = Catalog(
    rooms = rooms.filter { it.id != HomeAssistant.NO_ROOM }.map { Catalog.Room(it.id, it.name, it.aliases) },
    devices = devices.map {
        Catalog.Device(it.id, it.name, it.roomId.takeIf { r -> r != HomeAssistant.NO_ROOM }, it.kind == DeviceKind.Light, it.aliases, voiceKind(it.kind))
    },
    scenes = scenes.map { Catalog.Scene(it.id, it.name, it.aliases) },
    hereRoomId = hereRoomId?.takeIf { id -> rooms.any { it.id == id } },
    vacuums = devices.filter { it.kind == DeviceKind.Vacuum }.map { d ->
        Catalog.Vacuum(d.id, d.name, d.vacuum?.rooms.orEmpty().map { Catalog.Room(it.id, it.name) }, d.aliases)
    },
)

private fun voiceKind(kind: DeviceKind) = when (kind) {
    DeviceKind.Light -> Catalog.Kind.Light
    DeviceKind.Blinds -> Catalog.Kind.Cover
    DeviceKind.Climate -> Catalog.Kind.Climate
    DeviceKind.Plug, DeviceKind.Fan -> Catalog.Kind.Switch
    DeviceKind.Lock -> Catalog.Kind.Lock
    DeviceKind.Vacuum -> Catalog.Kind.Vacuum
    DeviceKind.Tv, DeviceKind.Speaker, DeviceKind.Alarm -> Catalog.Kind.Other
}

sealed interface Outcome {
    /** Ausgeführt; [text] steht in der Blase, z. B. „Wohnzimmer · 40 %“. [answer]: eine Auskunft statt einer Aktion. */
    data class Done(val text: String, val answer: Boolean = false) : Outcome
    /** Nicht ausgeführt; [text] erklärt warum. */
    data class Failed(val text: String) : Outcome
    /** Erst nach Zustimmung: [command] ausführen, wenn der Nutzer „Ja“ wählt. */
    data class Confirm(val question: String, val command: Command) : Outcome
    /** Mehrere passen, z. B. zwei laufende Timer: der Nutzer wählt eine der [options]. */
    data class Choose(val question: String, val options: List<Interpretation.Option>) : Outcome
    /** Diese Anfrage wurde schon ausgeführt. */
    data object Duplicate : Outcome
}

/**
 * Führt aufgelöste Sprachbefehle aus: Licht und Szenen über [HomeState] (Demo oder Home Assistant), Timer über
 * [HomeState.timers]. Meldet Erfolg erst, wenn Home Assistant bestätigt hat, und führt jede Anfrage
 * höchstens einmal aus – auch wenn die Spracherkennung ein Endergebnis doppelt liefert.
 */
class ActionDispatcher(
    private val home: HomeState,
    /** Wetter am Ort des Tablets; `null`, wenn es keine Daten gibt. */
    private val weather: suspend () -> WeatherReport? = { null },
    private val music: MusicControl? = null,
    private val now: () -> LocalDateTime = LocalDateTime::now,
) {
    private fun today() = now().toLocalDate()

    private val handled = ArrayDeque<Long>()

    suspend fun run(command: Command, requestId: Long): Outcome {
        if (requestId in handled) return Outcome.Duplicate
        handled.addLast(requestId)
        if (handled.size > 32) handled.removeFirst()
        return try {
            execute(command)
        } catch (e: TimeoutCancellationException) {
            Outcome.Failed("Home Assistant hat nicht geantwortet")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Outcome.Failed(
                when {
                    home.remote == null -> "Das hat nicht geklappt"
                    // HomeAssistant lehnt Befehle ohne Verbindung mit dieser Meldung ab (check in callAndWait).
                    e is IllegalStateException && e.message?.contains("nicht verbunden") == true ->
                        "Home Assistant ist gerade nicht erreichbar"
                    else -> "Home Assistant hat abgelehnt"
                },
            )
        }
    }

    private suspend fun execute(command: Command): Outcome {
        if (command.entityIds().any(::blocked)) return Outcome.Failed("Für dieses Tablet nicht freigegeben")
        return when (command) {
            is Command.StartTimer -> startTimer(command)
            is Command.QueryTimer -> queryTimer(command)
            is Command.PauseTimer -> controlTimer(command.name, command.id, TimerPhase.Running, "Es läuft kein Timer", "pausiert") {
                Command.PauseTimer(id = it.id)
            }
            is Command.ResumeTimer -> controlTimer(command.name, command.id, TimerPhase.Paused, "Kein pausierter Timer", "läuft weiter") {
                Command.ResumeTimer(id = it.id)
            }
            is Command.CancelTimer -> cancelTimer(command)
            is Command.SetPower -> {
                val (lights, others) = command.deviceIds.partition { home.device(it)?.kind == DeviceKind.Light }
                if (lights.isNotEmpty()) home.setLights(lights, command.on)
                if (others.isNotEmpty()) home.setSwitches(others, command.on)
                Outcome.Done("${label(command.deviceIds)} ${if (command.on) "an" else "aus"}")
            }
            is Command.SetLevel -> {
                home.setLights(command.deviceIds, on = command.percent > 0, level = command.percent.takeIf { it > 0 })
                Outcome.Done("${label(command.deviceIds)} · ${command.percent} %")
            }
            is Command.StepLevel -> {
                // Jedes Licht von seiner eigenen Helligkeit aus; gleiche Zielwerte in einem Aufruf.
                val targets = command.deviceIds.mapNotNull(home::device).groupBy { d ->
                    val from = if (d.isOn) d.level else 0
                    (from + command.delta).coerceIn(0, 100).let { if (command.delta > 0) it.coerceAtLeast(1) else it }
                }
                for ((level, devices) in targets) {
                    home.setLights(devices.map { it.id }, on = level > 0, level = level.takeIf { it > 0 })
                }
                val single = targets.keys.singleOrNull()
                Outcome.Done(
                    "${label(command.deviceIds)} " +
                        if (single != null) "· $single %" else if (command.delta > 0) "heller" else "dunkler",
                )
            }
            is Command.SetColor -> setColor(command)
            is Command.Vacuum -> vacuum(command)
            is Command.CleanRooms -> cleanRooms(command)
            is Command.QueryWeather -> queryWeather(command.day)
            is Command.Cover -> cover(command)
            is Command.Climate -> climate(command)
            is Command.QueryClimate -> queryClimate(command)
            is Command.Media -> media(command.action)
            is Command.QueryTime -> Outcome.Done(clockText(now(), command.date), answer = true)
            Command.Dismiss -> Outcome.Done("Okay")
            is Command.ActivateScene -> {
                val scene = home.scenes.firstOrNull { it.id == command.sceneId } ?: return Outcome.Failed("Szene nicht gefunden")
                home.activateAndWait(scene)
                Outcome.Done("${scene.name} aktiviert")
            }
        }
    }

    /** Nur Lichter, die die Farbe bzw. den Weißton können; die anderen bleiben, wie sie sind. */
    private suspend fun setColor(command: Command.SetColor): Outcome {
        val white = command.color is LightColor.White
        val devices = command.deviceIds.mapNotNull(home::device)
        val (able, unable) = devices.partition { if (white) it.colorSupport.temperature else it.colorSupport.colors }
        if (able.isEmpty() && command.percent == null) {
            val what = if (white) "Weißtöne" else "Farben"
            return Outcome.Failed("${label(command.deviceIds)} ${if (devices.size == 1) "kann" else "können"} keine $what")
        }
        if (able.isNotEmpty()) home.setLightColor(able.map { it.id }, command.color, command.percent)
        // „Gemütlich“ für Lichter ohne Weißton: wenigstens die Helligkeit.
        if (unable.isNotEmpty() && command.percent != null) home.setLights(unable.map { it.id }, on = true, level = command.percent)
        if (able.isEmpty()) return Outcome.Done("${label(command.deviceIds)} · ${command.percent} %")
        return Outcome.Done("${label(able.map { it.id })} · ${colorName(command.color)}" + (command.percent?.let { " · $it %" } ?: ""))
    }

    private suspend fun vacuum(command: Command.Vacuum): Outcome {
        val device = home.device(command.vacuumId) ?: return Outcome.Failed("Saugroboter nicht gefunden")
        val info = device.vacuum ?: return Outcome.Failed("${device.name} meldet sich nicht")
        val name = vacuumDisplayName(device.name)
        if (info.activity == VacuumActivity.Unavailable) return Outcome.Failed("$name ist nicht erreichbar")
        val mop = command.mop && command.command == VacuumCommand.Start
        val text = when (command.command) {
            VacuumCommand.Start -> {
                if (info.activity == VacuumActivity.Cleaning) return Outcome.Done(if (info.mopping) "$name wischt schon" else "$name saugt schon")
                if (!info.canStart) return Outcome.Failed("$name lässt sich nicht starten")
                if (mop) {
                    if (!info.canChooseMode) return Outcome.Failed("$name kann von hier aus nicht wischen")
                    if (!command.confirmed) return Outcome.Confirm(MopQuestion, command.copy(confirmed = true))
                }
                when {
                    mop -> "$name wischt die ganze Wohnung"
                    info.activity == VacuumActivity.Paused -> "$name macht weiter"
                    else -> "$name saugt"
                }
            }
            VacuumCommand.Pause -> {
                if (!info.canPause) return Outcome.Done("${device.name} saugt gerade nicht")
                "${device.name} pausiert"
            }
            VacuumCommand.Return -> {
                if (info.activity == VacuumActivity.Docked) return Outcome.Done("${device.name} ist schon an der Station")
                if (!info.canReturn) return Outcome.Failed("${device.name} kann nicht zurückfahren")
                "${device.name} fährt zur Station"
            }
            VacuumCommand.Locate -> "${device.name} meldet sich"
        }
        home.vacuumCommand(device.id, command.command, mop)
        return Outcome.Done(text)
    }

    private suspend fun cleanRooms(command: Command.CleanRooms): Outcome {
        val device = home.device(command.vacuumId) ?: return Outcome.Failed("Saugroboter nicht gefunden")
        val info = device.vacuum ?: return Outcome.Failed("${device.name} meldet sich nicht")
        val name = vacuumDisplayName(device.name)
        if (info.activity == VacuumActivity.Unavailable) return Outcome.Failed("$name ist nicht erreichbar")
        val rooms = command.roomIds.mapNotNull { id -> info.rooms.firstOrNull { it.id == id } }
        if (rooms.isEmpty() || rooms.size != command.roomIds.size) return Outcome.Failed("$name kennt diesen Raum nicht")
        if (command.mop) {
            if (!info.canChooseMode) return Outcome.Failed("$name kann von hier aus nicht wischen")
            if (!command.confirmed) return Outcome.Confirm(MopQuestion, command.copy(confirmed = true))
        }
        home.vacuumCleanRooms(device.id, rooms.map { it.id }, command.mop)
        return Outcome.Done("$name ${if (command.mop) "wischt" else "saugt"} ${roomList(rooms.map { it.name })}")
    }

    /** Kurze Auskunft zum Vorlesen: „Jetzt 5 °C, bewölkt. Heute 3 bis 9 °C.“ */
    private suspend fun queryWeather(day: Int): Outcome {
        val report = weather() ?: return Outcome.Failed("Keine Wetterdaten")
        return Outcome.Done(weatherText(report, day, today()) ?: return Outcome.Failed("Dafür gibt es noch keine Vorhersage"), answer = true)
    }

    private suspend fun cover(command: Command.Cover): Outcome {
        // Türen und Tore nie per Sprache (keine PIN per Stimme); Öffnen geht nur am Tablet ([SecureActions]).
        if (command.deviceIds.any { home.device(it)?.gate == true }) {
            return Outcome.Failed(if (command.action == "open" || command.action == "position") SecureActions.voiceRefusal() else "Türen und Tore steuere ich nicht per Sprache")
        }
        home.controlCovers(command.deviceIds, command.action, command.position)
        val what = when (command.action) {
            "open" -> "auf"
            "close" -> "zu"
            "stop" -> "gestoppt"
            else -> "· ${command.position} %"
        }
        return Outcome.Done("${group(command.deviceIds)} $what")
    }

    /** Relativ ([Command.Climate.delta]) von der eingestellten Temperatur jeder Heizung aus, in halben Grad, 5–30 °C. */
    private suspend fun climate(command: Command.Climate): Outcome {
        val devices = command.deviceIds.mapNotNull(home::device)
        if (command.delta != null) {
            val targets = devices.groupBy { d -> (Math.round((d.target + command.delta) * 2) / 2f).coerceIn(5f, 30f) }
            for ((t, list) in targets) home.controlClimate(list.map { it.id }, t, null)
            val single = targets.keys.singleOrNull()
            return Outcome.Done("${group(command.deviceIds)} " + (single?.let { "· ${formatTemp(it)}C" } ?: if (command.delta > 0) "wärmer" else "kälter"))
        }
        home.controlClimate(command.deviceIds, command.temperature, command.mode)
        val what = command.temperature?.let { "· ${formatTemp(it)}C" } ?: if (command.mode == "off") "aus" else "an"
        return Outcome.Done("${group(command.deviceIds)} $what")
    }

    /** Raumtemperatur vom Raumklimasensor, sonst vom Thermostat; Luftfeuchtigkeit nur vom Sensor. */
    private fun queryClimate(command: Command.QueryClimate): Outcome {
        val room = home.roomName(command.roomId)
        val sensors = home.climateSensors.filter { it.roomId == command.roomId }.sortedByDescending { it.paired }
        if (command.humidity) {
            val h = sensors.firstNotNullOfOrNull { it.humidity } ?: return Outcome.Failed("Keine Luftfeuchtigkeit für $room")
            return Outcome.Done("$room: ${Math.round(h)} % Luftfeuchtigkeit", answer = true)
        }
        val t = sensors.firstNotNullOfOrNull { it.temperature }
            ?: home.devices.firstOrNull { it.kind == DeviceKind.Climate && it.roomId == command.roomId }?.current
            ?: return Outcome.Failed("Keine Temperatur für $room")
        val humidity = sensors.firstNotNullOfOrNull { it.humidity }?.let { ", ${Math.round(it)} % Luftfeuchtigkeit" } ?: ""
        return Outcome.Done("$room: ${formatTemp(Math.round(t * 10) / 10f)}C$humidity", answer = true)
    }

    private suspend fun media(action: MediaAction): Outcome {
        val music = music?.takeIf { it.available } ?: return Outcome.Failed("Keine Musik verbunden")
        suspend fun volume(percent: Int): Outcome {
            val target = percent.coerceIn(0, 100)
            if (!music.setVolume(target)) return Outcome.Failed("Die Lautstärke lässt sich nicht ändern")
            return Outcome.Done(if (target == 0) "Stumm" else "Lautstärke · $target %")
        }
        return when (action) {
            MediaAction.Pause -> { music.pause(); Outcome.Done("Musik pausiert") }
            MediaAction.Resume -> { music.resume(); Outcome.Done("Musik läuft") }
            MediaAction.Next -> { music.next(); Outcome.Done("Nächster Titel") }
            MediaAction.Previous -> { music.previous(); Outcome.Done("Vorheriger Titel") }
            MediaAction.Louder -> volume((music.volume ?: return Outcome.Failed("Lautstärke unbekannt")) + VolumeStep)
            MediaAction.Quieter -> volume((music.volume ?: return Outcome.Failed("Lautstärke unbekannt")) - VolumeStep)
            is MediaAction.Volume -> volume(action.percent)
            MediaAction.Mute -> volume(0)
        }
    }

    /** Raumname, wenn alle Geräte dieser Art im Raum gemeint sind; sonst Gerätenamen. */
    private fun group(ids: List<String>): String {
        val devices = ids.mapNotNull(home::device)
        val kind = devices.firstOrNull()?.kind
        val room = devices.map { it.roomId }.distinct().singleOrNull()
        if (room != null && devices.size == home.devices.count { it.kind == kind && it.roomId == room } &&
            (devices.size > 1 || devices.single().name.equals(kindName(kind), ignoreCase = true))
        ) return "${kindName(kind)} ${home.roomName(room)}"
        return when (devices.size) {
            1 -> devices.single().name
            2 -> devices.joinToString(" und ") { it.name }
            else -> "${devices.size} ${kindName(kind)}"
        }
    }

    private fun kindName(kind: DeviceKind?) = when (kind) {
        DeviceKind.Blinds -> "Rollladen"
        DeviceKind.Climate -> "Heizung"
        else -> "Geräte"
    }

    private val timers get() = home.timers
    private val kitchenTimers get() = timers.entries.filter { it.kind == TimerKind.Timer }

    private fun startTimer(command: Command.StartTimer): Outcome {
        val same = command.name?.let { timers.named(it).filter { e -> e.kind == TimerKind.Timer } }.orEmpty()
        if (same.isNotEmpty() && !command.replace) {
            val running = same.first()
            return Outcome.Confirm(
                "Es läuft schon ein ${running.title} (${spoken(running.remaining(Instant.now()))}). Ersetzen?",
                command.copy(replace = true),
            )
        }
        same.forEach { timers.cancel(it.id) }
        val entry = timers.start(command.duration, command.name)
        return Outcome.Done("${entry.title} ${spoken(command.duration)}")
    }

    private fun queryTimer(command: Command.QueryTimer): Outcome {
        val now = Instant.now()
        val found = when {
            command.id != null -> listOfNotNull(timers.get(command.id)).filter { it.kind == TimerKind.Timer }
            command.name != null -> timers.named(command.name).filter { it.kind == TimerKind.Timer }
            else -> kitchenTimers
        }
        if (found.isEmpty()) {
            return if (command.name != null) Outcome.Failed("Kein ${command.name}-Timer")
            else Outcome.Done("Es läuft kein Timer", answer = true)
        }
        fun status(e: TimerEntry) = when (e.phase) {
            TimerPhase.Running -> "noch ${spoken(e.remaining(now))}"
            TimerPhase.Paused -> "pausiert, noch ${spoken(e.remaining(now))}"
            TimerPhase.Ringing -> "abgelaufen"
        }
        val single = found.singleOrNull()
        val text = when {
            single != null && single.name == null -> status(single).replaceFirstChar { it.uppercaseChar() }
            single != null -> "${single.title}: ${status(single)}"
            else -> found.joinToString(", ") { "${it.name ?: "Timer"} ${status(it)}" }.replaceFirstChar { it.uppercaseChar() }
        }
        return Outcome.Done(text, answer = true)
    }

    /**
     * Pausieren oder fortsetzen: der genannte, sonst der einzige Timer in [phase]. Bei mehreren fragt
     * HeimDash nach, welcher gemeint ist; [choice] baut den Befehl für eine Auswahl.
     */
    private fun controlTimer(
        name: String?,
        id: Long?,
        phase: TimerPhase,
        none: String,
        done: String,
        choice: (TimerEntry) -> Command,
    ): Outcome {
        val candidates = candidates(name, id).filter { it.phase == phase }
        if (candidates.isEmpty()) return Outcome.Failed(if (name != null) "Kein passender ${name}-Timer" else none)
        val target = candidates.singleOrNull() ?: return choose(candidates, choice)
        when (phase) {
            TimerPhase.Running -> timers.pause(target.id)
            else -> timers.resume(target.id)
        }
        return Outcome.Done("${target.title} $done")
    }

    private fun cancelTimer(command: Command.CancelTimer): Outcome {
        if (command.all) {
            if (kitchenTimers.isEmpty()) return Outcome.Failed("Es läuft kein Timer")
            kitchenTimers.forEach { timers.cancel(it.id) }
            return Outcome.Done("Alle Timer beendet")
        }
        // „Stopp“, während es klingelt: alle klingelnden Timer verstummen.
        if (command.name == null && command.id == null && timers.ringing.isNotEmpty()) {
            timers.stopRinging()
            return Outcome.Done("Timer gestoppt")
        }
        val candidates = candidates(command.name, command.id)
        if (candidates.isEmpty()) {
            return Outcome.Failed(if (command.name != null) "Kein ${command.name}-Timer" else "Es läuft kein Timer")
        }
        val target = candidates.singleOrNull()
            ?: return choose(candidates, { Command.CancelTimer(id = it.id) }, all = Command.CancelTimer(all = true))
        timers.cancel(target.id)
        return Outcome.Done("${target.title} ${if (target.phase == TimerPhase.Ringing) "gestoppt" else "beendet"}")
    }

    private fun candidates(name: String?, id: Long?): List<TimerEntry> = when {
        id != null -> listOfNotNull(timers.get(id)).filter { it.kind == TimerKind.Timer }
        name != null -> timers.named(name).filter { it.kind == TimerKind.Timer }
        else -> kitchenTimers
    }

    private fun choose(entries: List<TimerEntry>, choice: (TimerEntry) -> Command, all: Command? = null): Outcome {
        val now = Instant.now()
        val options = entries.map { e ->
            Interpretation.Option("${e.name ?: "Timer"} · ${e.remaining(now).clockText()}", choice(e))
        } + listOfNotNull(all?.let { Interpretation.Option("Alle", it) })
        return Outcome.Choose("Welcher Timer?", options)
    }

    /** Mit Home Assistant darf nur Freigegebenes gesteuert werden; die Demo kennt keine Sperren. */
    private fun blocked(entityId: String) = home.remote != null && !EntityAccess.isAllowed(entityId)

    private fun Command.entityIds(): List<String> = when (this) {
        is Command.SetPower -> deviceIds
        is Command.SetLevel -> deviceIds
        is Command.StepLevel -> deviceIds
        is Command.SetColor -> deviceIds
        is Command.ActivateScene -> listOf(sceneId)
        is Command.Vacuum -> listOf(vacuumId)
        is Command.CleanRooms -> listOf(vacuumId)
        is Command.Cover -> deviceIds
        is Command.Climate -> deviceIds
        else -> emptyList()
    }

    /** „Blau“, „Warmweiß“: der nächste bekannte Name, sonst „Farbe“. */
    private fun colorName(color: LightColor): String = NamedColor.closest(color)?.label ?: "Farbe"

    /** „Wohnzimmer“, wenn alle Lichter eines Raums gemeint sind; „Alle Lichter“ fürs ganze Haus; sonst Gerätenamen. */
    private fun label(ids: List<String>): String {
        val lights = home.devices.filter { it.kind == DeviceKind.Light }
        if (ids.toSet() == lights.map { it.id }.toSet() && lights.size > 1) return "Alle Lichter"
        val devices = ids.mapNotNull(home::device)
        val room = devices.map { it.roomId }.distinct().singleOrNull()
        if (room != null && devices.size > 1 && devices.size == lights.count { it.roomId == room }) return home.roomName(room)
        return when (devices.size) {
            1 -> devices.single().name
            2 -> devices.joinToString(" und ") { it.name }
            else -> "${devices.size} Lichter"
        }
    }

    companion object {
        private const val VolumeStep = 10

        /** Rückfrage vor dem Wischen: Der Mopp muss danach lange trocknen. */
        const val MopQuestion = "Wischen dauert lange, weil der Mopp trocknen muss. Wirklich wischen?"

        /** „Es ist 14:05 Uhr.“ bzw. „Heute ist Samstag, der 14. November.“ */
        fun clockText(now: LocalDateTime, date: Boolean): String =
            if (date) "Heute ist ${now.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.GERMAN)}, der ${now.dayOfMonth}. " +
                "${now.month.getDisplayName(TextStyle.FULL, Locale.GERMAN)}."
            else "Es ist %d:%02d Uhr.".format(now.hour, now.minute)

        /**
         * Wetter für [day] Tage nach [today] in einem Satz oder zwei; `null`, wenn die Vorhersage so weit nicht reicht.
         * Regenrisiko erst ab 20 %, darunter wäre es nur Lärm.
         */
        fun weatherText(w: WeatherReport, day: Int, today: LocalDate): String? {
            val forecast = w.daily.firstOrNull { it.date == today.plusDays(day.toLong()) }
            fun rain(chance: Int) = if (chance >= 20) ", Regenrisiko $chance %" else ""
            return when (day) {
                0 -> "Jetzt ${w.temp} °C, ${w.condition.label.lowercase()}. Heute ${w.low} bis ${w.high} °C" +
                    (forecast?.let { rain(it.precipChance) } ?: "") + "."
                else -> forecast?.let {
                    "${if (day == 1) "Morgen" else "Übermorgen"} ${it.low} bis ${it.high} °C, ${it.condition.label.lowercase()}${rain(it.precipChance)}."
                }
            }
        }

        /** „5 Minuten“, „1 Stunde 30 Minuten“, „45 Sekunden“ – zum Anzeigen und Vorlesen. */
        fun spoken(duration: Duration): String {
            val total = (duration.toMillis() + 999) / 1000
            val h = total / 3600
            val m = total % 3600 / 60
            val s = total % 60
            return buildList {
                if (h > 0) add(if (h == 1L) "1 Stunde" else "$h Stunden")
                if (m > 0) add(if (m == 1L) "1 Minute" else "$m Minuten")
                if (s > 0 && h == 0L) add(if (s == 1L) "1 Sekunde" else "$s Sekunden")
            }.ifEmpty { listOf("0 Sekunden") }.joinToString(" ")
        }
    }
}
