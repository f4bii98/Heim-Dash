package de.heimdash.assistant.ai

import de.heimdash.assistant.ActionDispatcher
import de.heimdash.assistant.AnswerApps
import de.heimdash.assistant.Outcome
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
        add(AiTool("get_home", "Aktueller Zustand aller Geräte (an/aus, Helligkeit, Schlösser, Rollläden, Temperaturen). Vor Antworten auf Fragen zum Zustand aufrufen."))
        add(
            AiTool(
                "set_lights",
                "Lichter schalten, dimmen oder färben. Ziele per device_ids, room_ids (auch mehrere Räume auf einmal) oder everywhere. " +
                    "Genau eine Aktion: on, brightness, change, color oder kelvin; brightness darf zusätzlich zu color oder kelvin stehen. " +
                    "Farbe oder Weißton schaltet ausgeschaltete Lichter mit ein.",
                properties = mapOf(
                    "device_ids" to mapOf("type" to "array", "items" to mapOf("type" to "string"), "description" to "Geräte-IDs aus dem Katalog"),
                    "room_ids" to mapOf("type" to "array", "items" to mapOf("type" to "string"), "description" to "Alle Lichter dieser Räume"),
                    "everywhere" to mapOf("type" to "boolean", "description" to "Alle Lichter im Haus"),
                    "on" to mapOf("type" to "boolean", "description" to "Einschalten (true) oder ausschalten (false)"),
                    "brightness" to mapOf("type" to "integer", "description" to "Helligkeit in Prozent, 1 bis 100"),
                    "change" to mapOf("type" to "integer", "description" to "Relativ heller (positiv) oder dunkler (negativ) in Prozentpunkten"),
                    "color" to mapOf(
                        "type" to "string", "enum" to NamedColor.entries.map { it.key },
                        "description" to "Farbe oder Weißton; nur Lichter, die im Katalog „Farbe“ bzw. „Weißtöne“ haben",
                    ),
                    "kelvin" to mapOf("type" to "integer", "description" to "Weißton in Kelvin, 2000 (warm) bis 6500 (kalt), statt color"),
                ),
            ),
        )
        val targets = mapOf(
            "device_ids" to mapOf<String, Any>("type" to "array", "items" to mapOf("type" to "string")),
            "room_ids" to mapOf<String, Any>("type" to "array", "items" to mapOf("type" to "string")),
        )
        add(AiTool("set_climate", "Heizung: Zieltemperatur in Celsius (5–30) und/oder Modus off, heat, auto, cool. Geräte oder Räume aus dem Katalog. Ohne Ziel gilt nur der Raum des Tablets.", targets + mapOf(
            "temperature" to mapOf("type" to "number"),
            "mode" to mapOf("type" to "string", "enum" to listOf("off", "heat", "auto", "cool", "heat_cool", "dry", "fan_only")),
        )))
        add(AiTool("set_covers", "Rollläden öffnen, schließen, stoppen oder auf Öffnungsgrad setzen: 0 geschlossen, 100 offen. Geräte oder Räume aus dem Katalog.", targets + mapOf(
            "action" to mapOf("type" to "string", "enum" to listOf("open", "close", "stop", "position")),
            "position" to mapOf("type" to "integer", "minimum" to 0, "maximum" to 100),
        ), listOf("action")))
        extra?.tools?.let { addAll(it) }
        recipes?.tools?.let { addAll(it) }
        addAll(shopping.tools)
        add(
            AiTool(
                "activate_scene", "Eine Szene aus dem Katalog aktivieren.",
                properties = mapOf("scene_id" to mapOf("type" to "string")),
                required = listOf("scene_id"),
            ),
        )
        add(
            AiTool(
                "timer",
                "Küchentimer: starten (seconds nötig, optional name wie „Nudeln“), Restzeit abfragen, pausieren, fortsetzen oder beenden.",
                properties = mapOf(
                    "action" to mapOf("type" to "string", "enum" to listOf("start", "status", "pause", "resume", "cancel")),
                    "seconds" to mapOf("type" to "integer", "description" to "Dauer in Sekunden, nur bei start"),
                    "name" to mapOf("type" to "string", "description" to "Name des Timers, optional"),
                    "all" to mapOf("type" to "boolean", "description" to "Bei cancel: alle Timer beenden"),
                ),
                required = listOf("action"),
            ),
        )
        add(
            AiTool(
                "vacuum",
                "Saugroboter: start (ohne room_ids die ganze Wohnung, mit room_ids nur diese Räume, auch mehrere), pause, " +
                    "return (zur Ladestation) oder locate. Standard ist immer nur Saugen. mop=true nur, wenn ausdrücklich Wischen " +
                    "verlangt wird; HeimDash fragt dann selbst nach, weil der Mopp lange trocknen muss.",
                properties = mapOf(
                    "action" to mapOf("type" to "string", "enum" to listOf("start", "pause", "return", "locate")),
                    "vacuum_id" to mapOf("type" to "string", "description" to "Geräte-ID des Saugroboters; weglassen, wenn es nur einen gibt"),
                    "room_ids" to mapOf(
                        "type" to "array", "items" to mapOf("type" to "string"),
                        "description" to "Raum-IDs des Saugers aus dem Katalog (\"Räume des Saugers\"), nicht die Haus-Räume",
                    ),
                    "mop" to mapOf("type" to "boolean", "description" to "Wischen statt nur Saugen; nur auf ausdrücklichen Wunsch"),
                ),
                required = listOf("action"),
            ),
        )
        add(
            AiTool(
                "get_weather",
                "Wetter jetzt, heute und die nächsten Tage. Ohne place am Ort des Tablets, mit place für einen anderen Ort.",
                properties = mapOf("place" to mapOf("type" to "string", "description" to "Ortsname, z. B. „Stuttgart“; weglassen für hier")),
            ),
        )
        add(
            AiTool(
                ShowImage.Name,
                "Zeigt unter der Antwort ein großes Bild, wenn es die Antwort anschaulicher macht (Tier, Bauwerk, Person, Ort, Gericht). " +
                    "image_url: direkte https-Adresse eines Bildes; oder page_url: https-Seite (z. B. Wikipedia-Artikel), deren Vorschaubild gezeigt wird. " +
                    "Nur Adressen, die du sicher kennst oder aus der Websuche hast; nie erfinden. Höchstens ein Bild pro Antwort.",
                properties = mapOf(
                    "image_url" to mapOf("type" to "string", "description" to "Direkte Bildadresse (https)"),
                    "page_url" to mapOf("type" to "string", "description" to "Seite mit Vorschaubild, z. B. https://de.wikipedia.org/wiki/Eiffelturm"),
                    "caption" to mapOf("type" to "string", "description" to "Kurz, was zu sehen ist"),
                ),
            ),
        )
        if (music != null) add(
            AiTool(
                "music",
                "Musik auf dem Tablet bzw. über den verbundenen Dienst: abspielen (mit query: Titel, Interpret, Album, Playlist oder Stimmung), pausieren, fortsetzen, weiter, zurück, abfragen, was läuft, oder Lautstärke (volume) setzen.",
                properties = mapOf(
                    "action" to mapOf("type" to "string", "enum" to listOf("play", "pause", "resume", "next", "previous", "status", "volume")),
                    "query" to mapOf("type" to "string", "description" to "Suchbegriff, nur bei play"),
                    "percent" to mapOf("type" to "integer", "minimum" to 0, "maximum" to 100),
                    "change" to mapOf("type" to "integer", "description" to "Relative Lautstärkeänderung in Prozentpunkten"),
                ),
                required = listOf("action"),
            ),
        )
        if (apps.isNotEmpty()) add(
            AiTool(
                "open_app", "Eine App auf dem Tablet öffnen.",
                properties = mapOf("app" to mapOf("type" to "string", "enum" to apps.keys.sorted())),
                required = listOf("app"),
            ),
        )
    }

    /** Räume, Geräte und Szenen mit IDs, ohne Zustände; stabil sortiert, damit er im Cache bleibt. */
    fun catalog(): String = buildString {
        val rooms = home.rooms.filter { it.id != HomeAssistant.NO_ROOM }.sortedBy { it.id }
        appendLine("Haus-Katalog. Nutze in Werkzeugen nur diese IDs.")
        val here = hereRoomId()?.let { id -> rooms.firstOrNull { it.id == id } }
        appendLine("Das Tablet hängt in: ${here?.let { "${it.name} [${it.id}]" } ?: "unbekannt"}")
        for (room in rooms) {
            appendLine("Raum ${room.name} [${room.id}]${aliases(room.aliases)}")
            home.devices.filter { it.roomId == room.id }.sortedBy { it.id }.forEach { appendLine("  - ${deviceLine(it)}") }
        }
        val loose = home.devices.filter { d -> rooms.none { it.id == d.roomId } }.sortedBy { it.id }
        if (loose.isNotEmpty()) {
            appendLine("Ohne Raum:")
            loose.forEach { appendLine("  - ${deviceLine(it)}") }
        }
        if (home.scenes.isNotEmpty()) {
            appendLine("Szenen:")
            home.scenes.sortedBy { it.id }.forEach { appendLine("  - ${it.name} [${it.id}]${aliases(it.aliases)}") }
        }
        extra?.catalog()?.let { appendLine(it) }
    }.trimEnd()

    private fun deviceLine(d: Device) = "${d.name} [${d.id}], ${kindLabel(d.kind)}${colorLabel(d)}${aliases(d.aliases)}${vacuumRooms(d)}"

    /** Räume, die ein Saugroboter einzeln reinigen kann, mit ihren IDs für das Werkzeug `vacuum`. */
    private fun vacuumRooms(d: Device): String {
        val rooms = d.vacuum?.rooms.orEmpty()
        if (d.kind != DeviceKind.Vacuum || rooms.isEmpty()) return ""
        return ", Räume des Saugers: " + rooms.joinToString(", ") { "${it.name} [${it.id}]" }
    }

    private fun colorLabel(d: Device) = when {
        d.kind != DeviceKind.Light -> ""
        d.colorSupport.colors -> ", Farbe"
        d.colorSupport.temperature -> ", Weißtöne"
        else -> ""
    }
    private fun aliases(list: List<String>) = if (list.isEmpty()) "" else ", auch: ${list.joinToString(", ")}"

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
            if (home.scenes.none { it.id == id }) error("Unbekannte Szene „$id“. Nur IDs aus dem Katalog.")
            else command(Command.ActivateScene(id), run)
        }
        "timer" -> timer(call.input).then(run)
        "vacuum" -> vacuum(call.input).then(run)
        "get_weather" -> weather(call.input.optString("place").trim().ifEmpty { null })
        "music" -> music(call.input)
        ShowImage.Name -> ShowImage.execute(call.input)
        "open_app" -> {
            val app = call.input.optString("app")
            if (app !in apps) error("Unbekannte App „$app“.")
            else {
                openApp(app)
                ToolOutcome.Result("${apps.getValue(app)} ist geöffnet.", shown = "${apps.getValue(app)} geöffnet")
            }
        }
        in shopping.names -> shopping.execute(call)
        in recipes?.names.orEmpty() -> recipes!!.execute(call)
        else -> extra?.execute(call) ?: error("Unbekanntes Werkzeug „${call.name}“.")
    }

    private fun error(text: String) = ToolOutcome.Result(text, isError = true)

    private suspend fun weather(place: String?): ToolOutcome {
        val report = runCatching { weather.invoke(place) }.getOrNull()
            ?: return if (place != null) error("Kein Wetter für „$place“ gefunden.") else error("Keine Wetterdaten verfügbar.")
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
        is Outcome.Failed -> ToolOutcome.Result("Nicht ausgeführt: ${outcome.text}", isError = true)
        is Outcome.Confirm -> ToolOutcome.Ask(outcome.question, listOf(Interpretation.Option("Ja", outcome.command)))
        is Outcome.Choose -> ToolOutcome.Ask(outcome.question, outcome.options)
        Outcome.Duplicate -> ToolOutcome.Result("Wurde bereits ausgeführt.")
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
        if (actions.size != 1) return Parsed.Bad("Genau eine Aktion angeben: on, brightness, change, color oder kelvin.")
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
        if (input.has("color") && input.has("kelvin")) return Parsed.Bad("Entweder color oder kelvin, nicht beides.")
        if (input.has("change")) return Parsed.Bad("change lässt sich nicht mit color oder kelvin verbinden; brightness geht.")
        if (input.has("on") && !input.optBoolean("on")) return Parsed.Bad("Ausschalten und Farbe zugleich geht nicht.")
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
        if (ids.any { home.device(it)?.kind != kind }) return error("Unbekanntes Gerät oder falscher Gerätetyp")
        if (rooms.any { id -> home.rooms.none { it.id == id } }) return error("Unbekannter Raum")
        val targets = when {
            ids.isNotEmpty() -> ids
            rooms.isNotEmpty() -> home.devices.filter { it.kind == kind && it.roomId in rooms }.map { it.id }
            else -> home.devices.filter { it.kind == kind && it.roomId == hereRoomId() }.map { it.id }
        }.distinct()
        if (targets.isEmpty()) return error("Kein passendes Gerät gefunden. Bitte Raum oder Gerät nennen.")
        if (home.remote != null && targets.any { !EntityAccess.isAllowed(it) }) return error("Für dieses Tablet nicht freigegeben")
        return try {
            if (kind == DeviceKind.Climate) {
                val temperature = if (input.has("temperature")) input.optDouble("temperature", Double.NaN).toFloat() else null
                val mode = input.optString("mode").ifBlank { null }
                if (temperature == null && mode == null) return error("Temperatur oder Heizmodus fehlt")
                if (temperature != null && (!temperature.isFinite() || temperature !in 5f..30f)) return error("Temperatur muss zwischen 5 und 30 Grad liegen")
                if (mode != null && mode !in setOf("off", "heat", "cool", "auto", "heat_cool", "dry", "fan_only")) return error("Unbekannter Heizmodus")
                home.controlClimate(targets, temperature, mode)
            } else {
                val action = input.optString("action")
                val position = if (input.has("position")) input.optInt("position", -1) else null
                if (action !in setOf("open", "close", "stop", "position")) return error("Unbekannte Rollladenaktion")
                if (action == "position" && (position == null || position !in 0..100)) return error("Öffnungsgrad muss zwischen 0 und 100 liegen")
                // Türen und Tore nie per KI, auch nicht mit Rückfrage: Öffnen geht nur am Tablet ([SecureActions]).
                if (targets.any { home.device(it)?.gate == true }) {
                    return error(if (action == "open" || action == "position") "Nicht ausgeführt: ${de.heimdash.data.SecureActions.voiceRefusal()}" else "Türen und Tore sind per Sprache nicht freigegeben")
                }
                home.controlCovers(targets, action, position)
            }
            val shown = targets.mapNotNull(home::device).joinToString(" · ") {
                "${home.roomName(it.roomId)} ${it.name}: " + if (kind == DeviceKind.Blinds && input.optString("action") == "stop") "gestoppt" else it.statusText()
            }
            ToolOutcome.Result("Ausgeführt: $shown", shown = shown)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { error("Home Assistant hat die Aktion abgelehnt oder nicht bestätigt. Möglicherweise wurde ein Teil bereits ausgeführt; Zustand erneut abfragen.") }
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
        val music = music ?: return error("Musik ist nicht verfügbar.")
        if (!music.available) return error("Kein Musikdienst verbunden. Einrichten unter Einstellungen → Musik.")
        val status = music.status
        return when (input.optString("action")) {
            "play" -> {
                val query = input.optString("query").trim()
                when {
                    query.isNotEmpty() -> music.play(query)
                        ?.let { ToolOutcome.Result("Läuft jetzt: $it", shown = it) }
                        ?: error("Nichts gefunden für „$query“.")
                    status != null -> { music.resume(); ToolOutcome.Result("Wiedergabe läuft.", shown = "Musik läuft") }
                    else -> error("Es ist nichts geladen; query angeben.")
                }
            }
            "pause" -> if (status == null) error("Es läuft keine Musik.") else { music.pause(); ToolOutcome.Result("Pausiert.", shown = "Musik pausiert") }
            "resume" -> if (status == null) error("Es ist nichts geladen; mit play und query starten.") else { music.resume(); ToolOutcome.Result("Wiedergabe läuft.", shown = "Musik läuft") }
            "next" -> if (status == null) error("Es läuft keine Musik.") else { music.next(); ToolOutcome.Result("Nächster Titel.", shown = "Nächster Titel") }
            "previous" -> if (status == null) error("Es läuft keine Musik.") else { music.previous(); ToolOutcome.Result("Vorheriger Titel.", shown = "Vorheriger Titel") }
            "volume" -> {
                if (input.has("percent") && input.has("change")) return error("Nur percent oder change angeben")
                val percent = when {
                    input.has("percent") -> input.optInt("percent", -1)
                    input.has("change") -> {
                        val current = music.volume ?: return error("Aktuelle Lautstärke nicht verfügbar. Absoluten Prozentwert nennen.")
                        val delta = input.optInt("change", 0)
                        if (delta !in -100..100) return error("Änderung muss zwischen -100 und 100 liegen")
                        (current + delta).coerceIn(0, 100)
                    }
                    else -> return ToolOutcome.Result(music.volume?.let { "Lautstärke: $it Prozent" } ?: "Lautstärke nicht verfügbar")
                }
                if (percent !in 0..100) return error("Lautstärke muss zwischen 0 und 100 liegen")
                try {
                    if (music.setVolume(percent)) ToolOutcome.Result("Lautstärke auf $percent Prozent gesetzt.", shown = "Lautstärke · $percent %")
                    else error("Das aktive Ausgabegerät unterstützt keine Lautstärkesteuerung")
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { error("Lautstärke konnte nicht gesetzt werden") }
            }
            "status" -> ToolOutcome.Result(status ?: "Es läuft keine Musik.")
            else -> error("action muss play, pause, resume, next, previous oder status sein.")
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
        appendLine("Ort: ${w.location}")
        appendLine("Jetzt: ${w.temp} °C, ${w.condition.label}, gefühlt ${w.feelsLike} °C, Wind ${w.windSpeed} km/h, Böen ${w.windGust} km/h")
        appendLine("Heute: ${w.low} bis ${w.high} °C. ${w.summary}")
        appendLine("Regen in den nächsten 24 Stunden: ${w.precipNext24} mm")
        w.daily.take(4).forEach {
            appendLine("${it.date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.GERMAN)}: ${it.low} bis ${it.high} °C, ${it.condition.label}, Regenrisiko ${it.precipChance} %")
        }
    }.trimEnd()

    private fun JSONObject.strings(key: String): List<String> {
        val array = optJSONArray(key) ?: JSONArray()
        return (0 until array.length()).map { array.optString(it) }.filter { it.isNotEmpty() }
    }

    private companion object {
        const val MaxTimerSeconds = 24L * 3600

        fun kindLabel(kind: DeviceKind) = when (kind) {
            DeviceKind.Light -> "Licht"
            DeviceKind.Climate -> "Thermostat"
            DeviceKind.Lock -> "Schloss"
            DeviceKind.Blinds -> "Rollladen"
            DeviceKind.Fan -> "Ventilator"
            DeviceKind.Plug -> "Steckdose"
            DeviceKind.Tv -> "Fernseher"
            DeviceKind.Speaker -> "Lautsprecher"
            DeviceKind.Vacuum -> "Saugroboter"
            DeviceKind.Alarm -> "Alarmanlage"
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
        if (image == null && page == null) return ToolOutcome.Result("image_url oder page_url fehlt.", isError = true)
        val bad = listOfNotNull(image, page).firstOrNull { !publicHttps(it) }
        if (bad != null) return ToolOutcome.Result("„$bad“ ist keine öffentliche https-Adresse.", isError = true)
        val caption = input.optString("caption").trim().takeIf { it.isNotEmpty() }?.take(80)
        return ToolOutcome.Result("Bild wird unter der Antwort gezeigt. Nicht beschreiben, dass ein Bild erscheint.", card = AnswerCard.Image(image, page, caption))
    }

    /** https mit Host, der nach einem öffentlichen Namen aussieht; private Ziele sperrt zusätzlich der Lader. */
    fun publicHttps(url: String): Boolean = runCatching {
        val uri = java.net.URI(url)
        val host = uri.host?.lowercase() ?: return false
        uri.scheme == "https" && '.' in host && !host.endsWith(".local") && !host.endsWith(".lan") && !host.endsWith(".home") &&
            !host.endsWith(".internal") && !Regex("""^[0-9.]+$|:""").containsMatchIn(host)
    }.getOrDefault(false)
}
