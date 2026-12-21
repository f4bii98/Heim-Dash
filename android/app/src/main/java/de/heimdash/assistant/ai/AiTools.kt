package de.heimdash.assistant.ai

import de.heimdash.assistant.ActionDispatcher
import de.heimdash.assistant.AnswerApps
import de.heimdash.R
import de.heimdash.assistant.AssistantLanguage
import de.heimdash.assistant.Lang
import de.heimdash.assistant.Outcome
import de.heimdash.assistant.pick
import de.heimdash.assistant.tx
import de.heimdash.assistant.intent.Command
import de.heimdash.assistant.intent.Interpretation
import de.heimdash.data.Device
import de.heimdash.data.EntityAccess
import de.heimdash.data.DeviceKind
import de.heimdash.data.HomeAssistant
import de.heimdash.data.HomeState
import de.heimdash.data.LightColor
import de.heimdash.data.NamedColor
import de.heimdash.data.VacuumCommand
import de.heimdash.data.WeatherReport
import de.heimdash.data.statusText
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.format.TextStyle
import java.util.Locale

/** Musik so, wie die KI sie steuern darf; umgesetzt über den aktiven Musikdienst (YouTube Music, Spotify, Music Assistant). */
interface MusicControl {
    /** Ein Dienst ist verbunden. */
    val available: Boolean
    /** „Läuft: Titel – Interpret (YouTube Music)“, „Pausiert: …“ oder `null`, wenn nichts geladen ist. */
    val status: String?
    fun pause()
    fun resume()
    fun next()
    fun previous()
    val volume: Int? get() = null
    suspend fun setVolume(percent: Int): Boolean = false
    /** Sucht [query] und spielt den besten Treffer; liefert, was jetzt läuft, oder `null` ohne Treffer. */
    suspend fun play(query: String): String?
}

/** Ergebnis eines Tool-Aufrufs. */
sealed interface ToolOutcome {
    /**
     * Geht als Tool-Ergebnis an die KI; [shown] erscheint als Aktion in der Sprachblase („Küche · 40 %“), [card] als
     * Karte darunter (z. B. das geöffnete Rezept).
     */
    data class Result(val content: String, val isError: Boolean = false, val shown: String? = null, val card: AnswerCard? = null) : ToolOutcome
    /** Erst der Mensch muss wählen (Timer ersetzen, welcher Timer); die KI-Runde endet mit Auswahl-Chips. */
    data class Ask(val question: String, val options: List<Interpretation.Option>) : ToolOutcome
    data class Consent(val question: String, val proceed: suspend () -> Result) : ToolOutcome
}

/**
 * Werkzeuge der KI. Licht und Timer verwenden den [ActionDispatcher], zusätzliche Steuerungen die geprüften
 * Schnittstellen von [HomeState]: gleiche Freigaben, keine Schlösser, Erfolg erst nach Bestätigung. Ziele kommen als
 * IDs aus dem [catalog] und werden gegen [HomeState] geprüft; erfundene IDs gehen als Fehler zurück.
 */
class AiToolbox(
    private val home: HomeState,
    private val hereRoomId: () -> String? = { null },
    /** Wetter am Ort des Tablets (`null`) oder an einem genannten Ort; `null`, wenn es keine Daten gibt. */
    private val weather: suspend (place: String?) -> WeatherReport? = { null },
    private val music: MusicControl? = null,
    /** Apps, die die KI öffnen darf: Schlüssel → Anzeigename. */
    private val apps: Map<String, String> = emptyMap(),
    private val openApp: (String) -> Unit = {},
    /**
     * Zeigt die App zum Thema einer Antwort hinter der Sprachblase („weather“ beim Wetter, „timer“ beim Timer). Anders
     * als [openApp] auf Wunsch schließt sie sich nach einer Weile ohne Bedienung wieder.
     */
    private val showApp: (String) -> Unit = {},
    private val extra: AssistantExtensions? = null,
    /** Rezepte-App: Ideen, Rezepte, Kochmodus, Einkaufsliste. */
    private val recipes: RecipeTools? = null,
    /** Einkaufsliste in Home Assistant; immer da, auch ohne Rezepte-App. */
    private val shopping: ShoppingTools = ShoppingTools(),
) {
    val tools: List<AiTool> = buildList {
        add(
            AiTool(
                "get_home",
                pick(
                    "Aktueller Zustand aller Geräte (an/aus, Helligkeit, Schlösser, Rollläden, Temperaturen). Vor Antworten auf Fragen zum Zustand aufrufen.",
                    "Current state of all devices (on/off, brightness, locks, shutters, temperatures). Call before answering questions about state.",
                ),
            ),
        )
        add(
            AiTool(
                "set_lights",
                pick(
                    "Lichter schalten, dimmen oder färben. Ziele per device_ids, room_ids (auch mehrere Räume auf einmal) oder everywhere. " +
                        "Genau eine Aktion: on, brightness, change, color oder kelvin; brightness darf zusätzlich zu color oder kelvin stehen. " +
                        "Farbe oder Weißton schaltet ausgeschaltete Lichter mit ein.",
                    "Switch, dim or color lights. Targets via device_ids, room_ids (several rooms at once are fine) or everywhere. " +
                        "Exactly one action: on, brightness, change, color or kelvin; brightness may be combined with color or kelvin. " +
                        "A color or white tone also switches on lights that are off.",
                ),
                properties = mapOf(
                    "device_ids" to mapOf("type" to "array", "items" to mapOf("type" to "string"), "description" to pick("Geräte-IDs aus dem Katalog", "Device IDs from the catalog")),
                    "room_ids" to mapOf("type" to "array", "items" to mapOf("type" to "string"), "description" to pick("Alle Lichter dieser Räume", "All lights in these rooms")),
                    "everywhere" to mapOf("type" to "boolean", "description" to pick("Alle Lichter im Haus", "All lights in the house")),
                    "on" to mapOf("type" to "boolean", "description" to pick("Einschalten (true) oder ausschalten (false)", "Switch on (true) or off (false)")),
                    "brightness" to mapOf("type" to "integer", "description" to pick("Helligkeit in Prozent, 1 bis 100", "Brightness in percent, 1 to 100")),
                    "change" to mapOf("type" to "integer", "description" to pick("Relativ heller (positiv) oder dunkler (negativ) in Prozentpunkten", "Relative change, brighter (positive) or dimmer (negative), in percentage points")),
                    "color" to mapOf(
                        "type" to "string", "enum" to NamedColor.entries.map { it.key },
                        "description" to pick(
                            "Farbe oder Weißton; nur Lichter, die im Katalog „Farbe“ bzw. „Weißtöne“ haben",
                            "Color or white tone; only lights marked \"color\" or \"white tones\" in the catalog",
                        ),
                    ),
                    "kelvin" to mapOf("type" to "integer", "description" to pick("Weißton in Kelvin, 2000 (warm) bis 6500 (kalt), statt color", "White tone in Kelvin, 2000 (warm) to 6500 (cold), instead of color")),
                ),
            ),
        )
        val targets = mapOf(
            "device_ids" to mapOf<String, Any>("type" to "array", "items" to mapOf("type" to "string")),
            "room_ids" to mapOf<String, Any>("type" to "array", "items" to mapOf("type" to "string")),
        )
        add(
            AiTool(
                "set_climate",
                pick(
                    "Heizung: Zieltemperatur in Celsius (5–30) und/oder Modus off, heat, auto, cool. Geräte oder Räume aus dem Katalog. Ohne Ziel gilt nur der Raum des Tablets.",
                    "Heating: target temperature in Celsius (5–30) and/or mode off, heat, auto, cool. Devices or rooms from the catalog. Without a target only the tablet's room is meant.",
                ),
                targets + mapOf(
                    "temperature" to mapOf("type" to "number"),
                    "mode" to mapOf("type" to "string", "enum" to listOf("off", "heat", "auto", "cool", "heat_cool", "dry", "fan_only")),
                ),
            ),
        )
        add(
            AiTool(
                "set_covers",
                pick(
                    "Rollläden öffnen, schließen, stoppen oder auf Öffnungsgrad setzen: 0 geschlossen, 100 offen. Geräte oder Räume aus dem Katalog.",
                    "Open, close or stop shutters and blinds, or set an opening position: 0 closed, 100 open. Devices or rooms from the catalog.",
                ),
                targets + mapOf(
                    "action" to mapOf("type" to "string", "enum" to listOf("open", "close", "stop", "position")),
                    "position" to mapOf("type" to "integer", "minimum" to 0, "maximum" to 100),
                ),
                listOf("action"),
            ),
        )
        extra?.tools?.let { addAll(it) }
        recipes?.tools?.let { addAll(it) }
        addAll(shopping.tools)
        add(
            AiTool(
                "activate_scene", pick("Eine Szene aus dem Katalog aktivieren.", "Activate a scene from the catalog."),
                properties = mapOf("scene_id" to mapOf("type" to "string")),
                required = listOf("scene_id"),
            ),
        )
        add(
            AiTool(
                "timer",
                pick(
                    "Küchentimer: starten (seconds nötig, optional name wie „Nudeln“), Restzeit abfragen, pausieren, fortsetzen oder beenden.",
                    "Kitchen timer: start (seconds required, optional name like \"pasta\"), query remaining time, pause, resume or cancel.",
                ),
                properties = mapOf(
                    "action" to mapOf("type" to "string", "enum" to listOf("start", "status", "pause", "resume", "cancel")),
                    "seconds" to mapOf("type" to "integer", "description" to pick("Dauer in Sekunden, nur bei start", "Duration in seconds, only for start")),
                    "name" to mapOf("type" to "string", "description" to pick("Name des Timers, optional", "Name of the timer, optional")),
                    "all" to mapOf("type" to "boolean", "description" to pick("Bei cancel: alle Timer beenden", "For cancel: end all timers")),
                ),
                required = listOf("action"),
            ),
        )
        add(
            AiTool(
                "vacuum",
                pick(
                    "Saugroboter: start (ohne room_ids die ganze Wohnung, mit room_ids nur diese Räume, auch mehrere), pause, " +
                        "return (zur Ladestation) oder locate. Standard ist immer nur Saugen. mop=true nur, wenn ausdrücklich Wischen " +
                        "verlangt wird; HeimDash fragt dann selbst nach, weil der Mopp lange trocknen muss.",
                    "Robot vacuum: start (without room_ids the whole home, with room_ids only those rooms, several allowed), pause, " +
                        "return (to the charging station) or locate. The default is always vacuuming only. mop=true only when mopping is " +
                        "explicitly requested; HeimDash then asks for confirmation itself because the mop needs a long time to dry.",
                ),
                properties = mapOf(
                    "action" to mapOf("type" to "string", "enum" to listOf("start", "pause", "return", "locate")),
                    "vacuum_id" to mapOf("type" to "string", "description" to pick("Geräte-ID des Saugroboters; weglassen, wenn es nur einen gibt", "Device ID of the robot vacuum; omit if there is only one")),
                    "room_ids" to mapOf(
                        "type" to "array", "items" to mapOf("type" to "string"),
                        "description" to pick(
                            "Raum-IDs des Saugers aus dem Katalog (\"Räume des Saugers\"), nicht die Haus-Räume",
                            "Room IDs of the vacuum from the catalog (\"Vacuum rooms\"), not the house rooms",
                        ),
                    ),
                    "mop" to mapOf("type" to "boolean", "description" to pick("Wischen statt nur Saugen; nur auf ausdrücklichen Wunsch", "Mop instead of only vacuuming; only on explicit request")),
                ),
                required = listOf("action"),
            ),
        )
        add(
            AiTool(
                "get_weather",
                pick(
                    "Wetter jetzt, heute und die nächsten Tage. Ohne place am Ort des Tablets, mit place für einen anderen Ort.",
                    "Weather now, today and the next days. Without place at the tablet's location, with place for another location.",
                ),
                properties = mapOf("place" to mapOf("type" to "string", "description" to pick("Ortsname, z. B. „Stuttgart“; weglassen für hier", "Place name, e.g. \"Boston\"; omit for here"))),
            ),
        )
        add(
            AiTool(
                ShowImage.Name,
                pick(
                    "Zeigt unter der Antwort ein großes Bild, wenn es die Antwort anschaulicher macht (Tier, Bauwerk, Person, Ort, Gericht). " +
                        "image_url: direkte https-Adresse eines Bildes; oder page_url: https-Seite (z. B. Wikipedia-Artikel), deren Vorschaubild gezeigt wird. " +
                        "Nur Adressen, die du sicher kennst oder aus der Websuche hast; nie erfinden. Höchstens ein Bild pro Antwort.",
                    "Shows a large picture below the answer when it makes the answer clearer (animal, building, person, place, dish). " +
                        "image_url: direct https address of an image; or page_url: https page (e.g. a Wikipedia article) whose preview image is shown. " +
                        "Only addresses you are sure of or got from web search; never invent them. At most one image per answer.",
                ),
                properties = mapOf(
                    "image_url" to mapOf("type" to "string", "description" to pick("Direkte Bildadresse (https)", "Direct image address (https)")),
                    "page_url" to mapOf("type" to "string", "description" to pick("Seite mit Vorschaubild, z. B. https://de.wikipedia.org/wiki/Eiffelturm", "Page with a preview image, e.g. https://en.wikipedia.org/wiki/Eiffel_Tower")),
                    "caption" to mapOf("type" to "string", "description" to pick("Kurz, was zu sehen ist", "Briefly, what can be seen")),
                ),
            ),
        )
        if (music != null) add(
            AiTool(
                "music",
                pick(
                    "Musik auf dem Tablet bzw. über den verbundenen Dienst: abspielen (mit query: Titel, Interpret, Album, Playlist oder Stimmung), pausieren, fortsetzen, weiter, zurück, abfragen, was läuft, oder Lautstärke (volume) setzen.",
                    "Music on the tablet or via the connected service: play (with query: title, artist, album, playlist or mood), pause, resume, next, previous, ask what is playing, or set the volume.",
                ),
                properties = mapOf(
                    "action" to mapOf("type" to "string", "enum" to listOf("play", "pause", "resume", "next", "previous", "status", "volume")),
                    "query" to mapOf("type" to "string", "description" to pick("Suchbegriff, nur bei play", "Search term, only for play")),
                    "percent" to mapOf("type" to "integer", "minimum" to 0, "maximum" to 100),
                    "change" to mapOf("type" to "integer", "description" to pick("Relative Lautstärkeänderung in Prozentpunkten", "Relative volume change in percentage points")),
                ),
                required = listOf("action"),
            ),
        )
        if (apps.isNotEmpty()) add(
            AiTool(
                "open_app", pick("Eine App auf dem Tablet öffnen.", "Open an app on the tablet."),
                properties = mapOf("app" to mapOf("type" to "string", "enum" to apps.keys.sorted())),
                required = listOf("app"),
            ),
        )
    }

    /** Räume, Geräte und Szenen mit IDs, ohne Zustände; stabil sortiert, damit er im Cache bleibt. */
    fun catalog(): String = buildString {
        val rooms = home.rooms.filter { it.id != HomeAssistant.NO_ROOM }.sortedBy { it.id }
        appendLine(pick("Haus-Katalog. Nutze in Werkzeugen nur diese IDs.", "House catalog. Only use these IDs in tools."))
        val here = hereRoomId()?.let { id -> rooms.firstOrNull { it.id == id } }
        appendLine(pick("Das Tablet hängt in: ", "The tablet is in: ") + (here?.let { "${it.name} [${it.id}]" } ?: pick("unbekannt", "unknown")))
        for (room in rooms) {
            appendLine("${pick("Raum", "Room")} ${room.name} [${room.id}]${aliases(room.aliases)}")
            home.devices.filter { it.roomId == room.id }.sortedBy { it.id }.forEach { appendLine("  - ${deviceLine(it)}") }
        }
        val loose = home.devices.filter { d -> rooms.none { it.id == d.roomId } }.sortedBy { it.id }
        if (loose.isNotEmpty()) {
            appendLine(pick("Ohne Raum:", "No room:"))
            loose.forEach { appendLine("  - ${deviceLine(it)}") }
        }
        if (home.scenes.isNotEmpty()) {
            appendLine(pick("Szenen:", "Scenes:"))
            home.scenes.sortedBy { it.id }.forEach { appendLine("  - ${it.name} [${it.id}]${aliases(it.aliases)}") }
        }
        extra?.catalog()?.let { appendLine(it) }
    }.trimEnd()

    private fun deviceLine(d: Device) = "${d.name} [${d.id}], ${kindLabel(d.kind)}${colorLabel(d)}${aliases(d.aliases)}${vacuumRooms(d)}"

    /** Räume, die ein Saugroboter einzeln reinigen kann, mit ihren IDs für das Werkzeug `vacuum`. */
    private fun vacuumRooms(d: Device): String {
        val rooms = d.vacuum?.rooms.orEmpty()
        if (d.kind != DeviceKind.Vacuum || rooms.isEmpty()) return ""
        return pick(", Räume des Saugers: ", ", vacuum rooms: ") + rooms.joinToString(", ") { "${it.name} [${it.id}]" }
    }

    private fun colorLabel(d: Device) = when {
        d.kind != DeviceKind.Light -> ""
        d.colorSupport.colors -> pick(", Farbe", ", color")
        d.colorSupport.temperature -> pick(", Weißtöne", ", white tones")
        else -> ""
    }
    private fun aliases(list: List<String>) = if (list.isEmpty()) "" else pick(", auch: ", ", also: ") + list.joinToString(", ")

    /** Führt einen Aufruf aus; [run] ist der Dispatcher des laufenden Gesprächs (mit eigener Anfrage-ID). */
    suspend fun execute(call: AiEvent.ToolCall, run: suspend (Command) -> Outcome): ToolOutcome = withApp(call, executeTool(call, run))

    /**
     * Passt zum Ergebnis eine App (Wetter, Timer, Kalender …), geht sie hinter der Blase auf und die Antwort bekommt
     * eine Karte, die sie nach vorn holt. Bei Freigaben erst, wenn die Person zugestimmt hat.
     */
    private fun withApp(call: AiEvent.ToolCall, outcome: ToolOutcome): ToolOutcome = when (outcome) {
        is ToolOutcome.Result -> withApp(call, outcome)
        is ToolOutcome.Consent -> outcome.copy(proceed = { withApp(call, outcome.proceed()) })
        is ToolOutcome.Ask -> outcome
    }

    private fun withApp(call: AiEvent.ToolCall, result: ToolOutcome.Result): ToolOutcome.Result {
        if (result.isError) return result
        val app = AnswerApps.forTool(call.name, call.input) ?: return result
        showApp(app.key)
        return if (result.card == null) result.copy(card = AnswerCard.App(app)) else result
    }

    private suspend fun executeTool(call: AiEvent.ToolCall, run: suspend (Command) -> Outcome): ToolOutcome = when (call.name) {
        "get_home" -> ToolOutcome.Result(state())
        "set_climate" -> controlHome(call.input, DeviceKind.Climate)
        "set_covers" -> controlHome(call.input, DeviceKind.Blinds)
        "set_lights" -> lights(call.input).then(run)
        "activate_scene" -> {
            val id = call.input.optString("scene_id")
            if (home.scenes.none { it.id == id }) error(pick("Unbekannte Szene „$id“. Nur IDs aus dem Katalog.", "Unknown scene “$id”. Only IDs from the catalog."))
            else command(Command.ActivateScene(id), run)
        }
        "timer" -> timer(call.input).then(run)
        "vacuum" -> vacuum(call.input).then(run)
        "get_weather" -> weather(call.input.optString("place").trim().ifEmpty { null })
        "music" -> music(call.input)
        ShowImage.Name -> ShowImage.execute(call.input)
        "open_app" -> {
            val app = call.input.optString("app")
            if (app !in apps) error(pick("Unbekannte App „$app“.", "Unknown app “$app”."))
            else {
                openApp(app)
                ToolOutcome.Result(pick("${apps.getValue(app)} ist geöffnet.", "${apps.getValue(app)} is open."), shown = tx(R.string.assistant_ai_app_opened, apps.getValue(app)))
            }
        }
        in shopping.names -> shopping.execute(call)
        in recipes?.names.orEmpty() -> recipes!!.execute(call)
        else -> extra?.execute(call) ?: error(pick("Unbekanntes Werkzeug „${call.name}“.", "Unknown tool “${call.name}”."))
    }

    private fun error(text: String) = ToolOutcome.Result(text, isError = true)

    private suspend fun weather(place: String?): ToolOutcome {
        val report = runCatching { weather.invoke(place) }.getOrNull()
            ?: return if (place != null) error(pick("Kein Wetter für „$place“ gefunden.", "No weather found for “$place”.")) else error(pick("Keine Wetterdaten verfügbar.", "No weather data available."))
        return ToolOutcome.Result(weatherText(report))
    }

    /** Geprüfte Eingabe: ein Befehl oder eine Fehlermeldung für die KI. */
    private sealed interface Parsed {
        /** [note] geht zusätzlich an die KI, etwa welche Lichter keine Farbe können. */
        data class Ok(val command: Command, val note: String? = null) : Parsed
        data class Bad(val problem: String) : Parsed
    }

    private suspend fun Parsed.then(run: suspend (Command) -> Outcome) = when (this) {
        is Parsed.Ok -> command(command, run).let { r ->
            if (note != null && r is ToolOutcome.Result && !r.isError) r.copy(content = "${r.content} $note") else r
        }
        is Parsed.Bad -> error(problem)
    }

    private suspend fun command(command: Command, run: suspend (Command) -> Outcome): ToolOutcome = when (val outcome = run(command)) {
        is Outcome.Done -> ToolOutcome.Result(if (outcome.answer) outcome.text else "Erledigt: ${outcome.text}", shown = outcome.text.takeUnless { outcome.answer })
        is Outcome.Failed -> ToolOutcome.Result(pick("Nicht ausgeführt: ${outcome.text}", "Not executed: ${outcome.text}"), isError = true)
        is Outcome.Confirm -> ToolOutcome.Ask(outcome.question, listOf(Interpretation.Option("Ja", outcome.command)))
        is Outcome.Choose -> ToolOutcome.Ask(outcome.question, outcome.options)
        Outcome.Duplicate -> ToolOutcome.Result(pick("Wurde bereits ausgeführt.", "Was already executed."))
    }

    private fun lights(input: JSONObject): Parsed {
        val lights = home.devices.filter { it.kind == DeviceKind.Light }
        val ids = linkedSetOf<String>()
        for (id in input.strings("device_ids")) {
            val device = home.device(id) ?: return Parsed.Bad("Unbekannte Geräte-ID „$id“. Nur IDs aus dem Katalog.")
            if (device.kind != DeviceKind.Light) return Parsed.Bad("${device.name} ist kein Licht und lässt sich so nicht steuern.")
            ids += id
        }
        for (roomId in input.strings("room_ids")) {
            if (home.rooms.none { it.id == roomId }) return Parsed.Bad("Unbekannter Raum „$roomId“.")
            val inRoom = lights.filter { it.roomId == roomId }
            if (inRoom.isEmpty()) return Parsed.Bad("Im Raum „${home.roomName(roomId)}“ gibt es keine Lichter.")
            inRoom.forEach { ids += it.id }
        }
        if (input.optBoolean("everywhere")) lights.forEach { ids += it.id }
        if (ids.isEmpty()) return Parsed.Bad("Kein Ziel: device_ids, room_ids oder everywhere angeben.")

        val targets = ids.toList()
        if (input.has("color") || input.has("kelvin")) return color(input, targets)
        val actions = listOf("on", "brightness", "change").filter(input::has)
        if (actions.size != 1) return Parsed.Bad(pick("Genau eine Aktion angeben: on, brightness, change, color oder kelvin.", "Give exactly one action: on, brightness, change, color or kelvin."))
        return when (actions.single()) {
            "on" -> Parsed.Ok(Command.SetPower(targets, input.optBoolean("on")))
            "brightness" -> {
                val level = input.optInt("brightness", -1)
                if (level !in 0..100) Parsed.Bad("brightness muss zwischen 0 und 100 liegen.") else Parsed.Ok(Command.SetLevel(targets, level))
            }
            else -> {
                val delta = input.optInt("change", 0)
                if (delta == 0 || delta !in -100..100) Parsed.Bad("change muss zwischen -100 und 100 liegen und darf nicht 0 sein.")
                else Parsed.Ok(Command.StepLevel(targets, delta))
            }
        }
    }

    /** Farbe oder Weißton für [targets]; Lichter, die das nicht können, bleiben unverändert und werden genannt. */
    private fun color(input: JSONObject, targets: List<String>): Parsed {
        if (input.has("color") && input.has("kelvin")) return Parsed.Bad(pick("Entweder color oder kelvin, nicht beides.", "Either color or kelvin, not both."))
        if (input.has("change")) return Parsed.Bad("change lässt sich nicht mit color oder kelvin verbinden; brightness geht.")
        if (input.has("on") && !input.optBoolean("on")) return Parsed.Bad(pick("Ausschalten und Farbe zugleich geht nicht.", "Turning off and setting a color at the same time is not possible."))
        val color = if (input.has("kelvin")) {
            val kelvin = input.optInt("kelvin", -1)
            if (kelvin !in 2000..6500) return Parsed.Bad("kelvin muss zwischen 2000 und 6500 liegen.")
            LightColor.White(kelvin)
        } else {
            val key = input.optString("color")
            NamedColor.of(key)?.color ?: return Parsed.Bad("Unbekannte Farbe „$key“.")
        }
        val level = if (input.has("brightness")) input.optInt("brightness", -1).also {
            if (it !in 1..100) return Parsed.Bad("brightness muss zusammen mit einer Farbe zwischen 1 und 100 liegen.")
        } else null
        val devices = targets.mapNotNull(home::device)
        val (able, unable) = devices.partition { if (color is LightColor.White) it.colorSupport.temperature else it.colorSupport.colors }
        val what = if (color is LightColor.White) "Weißtöne" else "Farben"
        if (able.isEmpty()) return Parsed.Bad("${names(unable)} ${if (unable.size == 1) "kann" else "können"} keine $what.")
        val note = if (unable.isEmpty()) null else "Unverändert, weil ohne $what: ${names(unable)}."
        return Parsed.Ok(Command.SetColor(able.map { it.id }, color, level), note)
    }

    private fun names(devices: List<Device>) = devices.joinToString(", ") { "${it.name} (${home.roomName(it.roomId)})" }

    private suspend fun controlHome(input: JSONObject, kind: DeviceKind): ToolOutcome {
        val ids = input.optJSONArray("device_ids")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
        val rooms = input.optJSONArray("room_ids")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
        if (ids.any { home.device(it)?.kind != kind }) return error(pick("Unbekanntes Gerät oder falscher Gerätetyp", "Unknown device or wrong device type"))
        if (rooms.any { id -> home.rooms.none { it.id == id } }) return error(pick("Unbekannter Raum", "Unknown room"))
        val targets = when {
            ids.isNotEmpty() -> ids
            rooms.isNotEmpty() -> home.devices.filter { it.kind == kind && it.roomId in rooms }.map { it.id }
            else -> home.devices.filter { it.kind == kind && it.roomId == hereRoomId() }.map { it.id }
        }.distinct()
        if (targets.isEmpty()) return error(pick("Kein passendes Gerät gefunden. Bitte Raum oder Gerät nennen.", "No matching device found. Please name a room or device."))
        if (home.remote != null && targets.any { !EntityAccess.isAllowed(it) }) return error(pick("Für dieses Tablet nicht freigegeben", "Not approved for this tablet"))
        return try {
            if (kind == DeviceKind.Climate) {
                val temperature = if (input.has("temperature")) input.optDouble("temperature", Double.NaN).toFloat() else null
                val mode = input.optString("mode").ifBlank { null }
                if (temperature == null && mode == null) return error(pick("Temperatur oder Heizmodus fehlt", "Temperature or heating mode missing"))
                if (temperature != null && (!temperature.isFinite() || temperature !in 5f..30f)) return error(pick("Temperatur muss zwischen 5 und 30 Grad liegen", "Temperature must be between 5 and 30 degrees"))
                if (mode != null && mode !in setOf("off", "heat", "cool", "auto", "heat_cool", "dry", "fan_only")) return error(pick("Unbekannter Heizmodus", "Unknown heating mode"))
                home.controlClimate(targets, temperature, mode)
            } else {
                val action = input.optString("action")
                val position = if (input.has("position")) input.optInt("position", -1) else null
                if (action !in setOf("open", "close", "stop", "position")) return error(pick("Unbekannte Rollladenaktion", "Unknown shutter action"))
                if (action == "position" && (position == null || position !in 0..100)) return error(pick("Öffnungsgrad muss zwischen 0 und 100 liegen", "Opening position must be between 0 and 100"))
                // Türen und Tore nie per KI, auch nicht mit Rückfrage: Öffnen geht nur am Tablet ([SecureActions]).
                if (targets.any { home.device(it)?.gate == true }) {
                    return error(if (action == "open" || action == "position") pick("Nicht ausgeführt: ${de.heimdash.data.SecureActions.voiceRefusal()}", "Not executed: ${de.heimdash.data.SecureActions.voiceRefusal()}") else pick("Türen und Tore sind per Sprache nicht freigegeben", "Doors and gates are not approved for voice control"))
                }
                home.controlCovers(targets, action, position)
            }
            val shown = targets.mapNotNull(home::device).joinToString(" · ") {
                "${home.roomName(it.roomId)} ${it.name}: " + if (kind == DeviceKind.Blinds && input.optString("action") == "stop") tx(R.string.assistant_d_stopped) else it.statusText()
            }
            ToolOutcome.Result(pick("Ausgeführt: $shown", "Executed: $shown"), shown = shown)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { error(pick("Home Assistant hat die Aktion abgelehnt oder nicht bestätigt. Möglicherweise wurde ein Teil bereits ausgeführt; Zustand erneut abfragen.", "Home Assistant rejected the action or did not confirm it. Part of it may already have been executed; query the state again.")) }
    }

    /** Saugroboter prüfen und in einen Befehl übersetzen; Wischen fragt der [ActionDispatcher] selbst nach. */
    private fun vacuum(input: JSONObject): Parsed {
        val vacuums = home.devices.filter { it.kind == DeviceKind.Vacuum }
        if (vacuums.isEmpty()) return Parsed.Bad("Kein Saugroboter freigegeben.")
        val id = input.optString("vacuum_id").trim().ifEmpty { vacuums.singleOrNull()?.id ?: return Parsed.Bad("Mehrere Saugroboter: vacuum_id angeben.") }
        val device = vacuums.firstOrNull { it.id == id } ?: return Parsed.Bad("Unbekannter Saugroboter „$id“. Nur IDs aus dem Katalog.")
        val rooms = input.strings("room_ids").distinct()
        val known = device.vacuum?.rooms.orEmpty()
        val unknown = rooms.filter { r -> known.none { it.id == r } }
        if (unknown.isNotEmpty()) {
            return Parsed.Bad("Unbekannte Raum-ID ${unknown.joinToString()}. Gültig: " + known.joinToString { "${it.name} [${it.id}]" })
        }
        val mop = input.optBoolean("mop")
        return when (input.optString("action")) {
            "start" -> Parsed.Ok(if (rooms.isEmpty()) Command.Vacuum(id, VacuumCommand.Start, mop = mop) else Command.CleanRooms(id, rooms, mop = mop))
            "pause" -> Parsed.Ok(Command.Vacuum(id, VacuumCommand.Pause))
            "return" -> Parsed.Ok(Command.Vacuum(id, VacuumCommand.Return))
            "locate" -> Parsed.Ok(Command.Vacuum(id, VacuumCommand.Locate))
            else -> Parsed.Bad("action muss start, pause, return oder locate sein.")
        }
    }

    private fun timer(input: JSONObject): Parsed {
        val name = input.optString("name").trim().ifEmpty { null }
        return when (input.optString("action")) {
            "start" -> {
                val seconds = input.optLong("seconds", 0)
                if (seconds !in 1..MaxTimerSeconds) Parsed.Bad("seconds muss zwischen 1 und $MaxTimerSeconds liegen.")
                else Parsed.Ok(Command.StartTimer(Duration.ofSeconds(seconds), name))
            }
            "status" -> Parsed.Ok(Command.QueryTimer(name))
            "pause" -> Parsed.Ok(Command.PauseTimer(name))
            "resume" -> Parsed.Ok(Command.ResumeTimer(name))
            "cancel" -> Parsed.Ok(Command.CancelTimer(name, all = input.optBoolean("all")))
            else -> Parsed.Bad("action muss start, status, pause, resume oder cancel sein.")
        }
    }

    private suspend fun music(input: JSONObject): ToolOutcome {
        val music = music ?: return error(pick("Musik ist nicht verfügbar.", "Music is not available."))
        if (!music.available) return error(pick("Kein Musikdienst verbunden. Einrichten unter Einstellungen → Musik.", "No music service connected. Set it up under Settings → Music."))
        val status = music.status
        return when (input.optString("action")) {
            "play" -> {
                val query = input.optString("query").trim()
                when {
                    query.isNotEmpty() -> music.play(query)
                        ?.let { ToolOutcome.Result(pick("Läuft jetzt: $it", "Now playing: $it"), shown = it) }
                        ?: error(pick("Nichts gefunden für „$query“.", "Nothing found for “$query”."))
                    status != null -> { music.resume(); ToolOutcome.Result(pick("Wiedergabe läuft.", "Playback is running."), shown = tx(R.string.assistant_d_music_playing)) }
                    else -> error(pick("Es ist nichts geladen; query angeben.", "Nothing is loaded; give a query."))
                }
            }
            "pause" -> if (status == null) error(pick("Es läuft keine Musik.", "No music is playing.")) else { music.pause(); ToolOutcome.Result(pick("Pausiert.", "Paused."), shown = tx(R.string.assistant_d_music_paused)) }
            "resume" -> if (status == null) error(pick("Es ist nichts geladen; mit play und query starten.", "Nothing is loaded; start with play and a query.")) else { music.resume(); ToolOutcome.Result(pick("Wiedergabe läuft.", "Playback is running."), shown = tx(R.string.assistant_d_music_playing)) }
            "next" -> if (status == null) error(pick("Es läuft keine Musik.", "No music is playing.")) else { music.next(); ToolOutcome.Result(pick("Nächster Titel.", "Next track."), shown = tx(R.string.assistant_d_next_track)) }
            "previous" -> if (status == null) error(pick("Es läuft keine Musik.", "No music is playing.")) else { music.previous(); ToolOutcome.Result(pick("Vorheriger Titel.", "Previous track."), shown = tx(R.string.assistant_d_previous_track)) }
            "volume" -> {
                if (input.has("percent") && input.has("change")) return error(pick("Nur percent oder change angeben", "Give only percent or change"))
                val percent = when {
                    input.has("percent") -> input.optInt("percent", -1)
                    input.has("change") -> {
                        val current = music.volume ?: return error(pick("Aktuelle Lautstärke nicht verfügbar. Absoluten Prozentwert nennen.", "Current volume not available. Give an absolute percentage."))
                        val delta = input.optInt("change", 0)
                        if (delta !in -100..100) return error(pick("Änderung muss zwischen -100 und 100 liegen", "Change must be between -100 and 100"))
                        (current + delta).coerceIn(0, 100)
                    }
                    else -> return ToolOutcome.Result(music.volume?.let { pick("Lautstärke: $it Prozent", "Volume: $it percent") } ?: pick("Lautstärke nicht verfügbar", "Volume not available"))
                }
                if (percent !in 0..100) return error(pick("Lautstärke muss zwischen 0 und 100 liegen", "Volume must be between 0 and 100"))
                try {
                    if (music.setVolume(percent)) ToolOutcome.Result(pick("Lautstärke auf $percent Prozent gesetzt.", "Volume set to $percent percent."), shown = tx(R.string.assistant_d_volume, percent))
                    else error(pick("Das aktive Ausgabegerät unterstützt keine Lautstärkesteuerung", "The active output device does not support volume control"))
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { error(pick("Lautstärke konnte nicht gesetzt werden", "Volume could not be set")) }
            }
            "status" -> ToolOutcome.Result(status ?: pick("Es läuft keine Musik.", "No music is playing."))
            else -> error(pick("action muss play, pause, resume, next, previous oder status sein.", "action must be play, pause, resume, next, previous or status."))
        }
    }

    /** Zustand für `get_home`: pro Raum die Geräte mit Status, dazu laufende Timer. */
    private fun state(): String = buildString {
        for (room in home.rooms.sortedBy { it.id }) {
            val devices = home.devices.filter { it.roomId == room.id }.sortedBy { it.id }
            if (devices.isEmpty()) continue
            appendLine("${home.roomName(room.id)}:")
            devices.forEach { appendLine("  - ${it.name} [${it.id}]: ${it.statusText()}${it.reading?.let { r -> ", misst $r" } ?: ""}") }
        }
        val timers = home.timers.entries
        if (timers.isNotEmpty()) {
            appendLine("Timer:")
            val now = java.time.Instant.now()
            timers.forEach { appendLine("  - ${it.title}: ${it.phase.name.lowercase()}, noch ${ActionDispatcher.spoken(it.remaining(now))}") }
        }
    }.trimEnd().ifEmpty { "Keine Geräte freigegeben." }

    private fun weatherText(w: WeatherReport): String = buildString {
        val german = AssistantLanguage.current() == Lang.De
        appendLine("${pick("Ort", "Place")}: ${w.location}")
        appendLine(
            if (german) "Jetzt: ${w.temp} °C, ${w.condition.label}, gefühlt ${w.feelsLike} °C, Wind ${w.windSpeed} km/h, Böen ${w.windGust} km/h"
            else "Now: ${w.temp} °C, ${w.condition.label}, feels like ${w.feelsLike} °C, wind ${w.windSpeed} km/h, gusts ${w.windGust} km/h",
        )
        appendLine(if (german) "Heute: ${w.low} bis ${w.high} °C. ${w.summary}" else "Today: ${w.low} to ${w.high} °C. ${w.summary}")
        appendLine(if (german) "Regen in den nächsten 24 Stunden: ${w.precipNext24} mm" else "Rain in the next 24 hours: ${w.precipNext24} mm")
        w.daily.take(4).forEach {
            val day = it.date.dayOfWeek.getDisplayName(TextStyle.FULL, if (german) Locale.GERMAN else Locale.US)
            appendLine(
                if (german) "$day: ${it.low} bis ${it.high} °C, ${it.condition.label}, Regenrisiko ${it.precipChance} %"
                else "$day: ${it.low} to ${it.high} °C, ${it.condition.label}, chance of rain ${it.precipChance} %",
            )
        }
    }.trimEnd()

    private fun JSONObject.strings(key: String): List<String> {
        val array = optJSONArray(key) ?: JSONArray()
        return (0 until array.length()).map { array.optString(it) }.filter { it.isNotEmpty() }
    }

    private companion object {
        const val MaxTimerSeconds = 24L * 3600

        fun kindLabel(kind: DeviceKind) = when (kind) {
            DeviceKind.Light -> pick("Licht", "light")
            DeviceKind.Climate -> pick("Thermostat", "thermostat")
            DeviceKind.Lock -> pick("Schloss", "lock")
            DeviceKind.Blinds -> pick("Rollladen", "shutter")
            DeviceKind.Fan -> pick("Ventilator", "fan")
            DeviceKind.Plug -> pick("Steckdose", "plug")
            DeviceKind.Tv -> pick("Fernseher", "TV")
            DeviceKind.Speaker -> pick("Lautsprecher", "speaker")
            DeviceKind.Vacuum -> pick("Saugroboter", "robot vacuum")
            DeviceKind.Alarm -> pick("Alarmanlage", "alarm system")
        }
    }
}

/** Werkzeug `show_image`: legt eine [AnswerCard.Image] unter die Antwort. Prüft nur die Adressen; geladen wird beim Anzeigen. */
internal object ShowImage {
    const val Name = "show_image"

    fun execute(input: JSONObject): ToolOutcome.Result {
        fun url(key: String) = input.optString(key).trim().takeIf { it.isNotEmpty() }
        val image = url("image_url")
        val page = url("page_url")
        if (image == null && page == null) return ToolOutcome.Result(pick("image_url oder page_url fehlt.", "image_url or page_url missing."), isError = true)
        val bad = listOfNotNull(image, page).firstOrNull { !publicHttps(it) }
        if (bad != null) return ToolOutcome.Result(pick("„$bad“ ist keine öffentliche https-Adresse.", "“$bad” is not a public https address."), isError = true)
        val caption = input.optString("caption").trim().takeIf { it.isNotEmpty() }?.take(80)
        return ToolOutcome.Result(pick("Bild wird unter der Antwort gezeigt. Nicht beschreiben, dass ein Bild erscheint.", "The image is shown below the answer. Do not mention that an image appears."), card = AnswerCard.Image(image, page, caption))
    }

    /** https mit Host, der nach einem öffentlichen Namen aussieht; private Ziele sperrt zusätzlich der Lader. */
    fun publicHttps(url: String): Boolean = runCatching {
        val uri = java.net.URI(url)
        val host = uri.host?.lowercase() ?: return false
        uri.scheme == "https" && '.' in host && !host.endsWith(".local") && !host.endsWith(".lan") && !host.endsWith(".home") &&
            !host.endsWith(".internal") && !Regex("""^[0-9.]+$|:""").containsMatchIn(host)
    }.getOrDefault(false)
}
