package de.heimdash.assistant.intent

import de.heimdash.data.LightColor
import de.heimdash.data.VacuumCommand
import java.time.Duration
import kotlin.math.sqrt

/** Was die Sprache sehen darf: Räume, Geräte und Szenen in der Form, die der Resolver braucht. */
data class Catalog(
    val rooms: List<Room>,
    val devices: List<Device>,
    val scenes: List<Scene>,
    /** Raum, in dem das Tablet hängt; Ziel von „Licht an“ ohne Ortsangabe. */
    val hereRoomId: String? = null,
    /** Saugroboter mit den Räumen, die sie einzeln reinigen können. */
    val vacuums: List<Vacuum> = emptyList(),
) {
    /** [rooms]: Segmente des Saugers oder Bereiche aus Home Assistant, je mit ihrer ID für den Sauger. */
    data class Vacuum(val id: String, val name: String, val rooms: List<Room> = emptyList(), val aliases: List<String> = emptyList())
    data class Room(val id: String, val name: String, val aliases: List<String> = emptyList())
    data class Device(
        val id: String,
        val name: String,
        val roomId: String?,
        val isLight: Boolean,
        val aliases: List<String> = emptyList(),
        val kind: Kind = if (isLight) Kind.Light else Kind.Other,
    )

    /** Was die Sprache mit einem Gerät tun kann. [Switch]: Steckdosen, Schalter und Ventilatoren (an/aus). */
    enum class Kind { Light, Cover, Climate, Switch, Lock, Vacuum, Other }
    data class Scene(val id: String, val name: String, val aliases: List<String> = emptyList())
}

/** Ein fertig aufgelöster Befehl, den der ActionDispatcher ausführen kann. */
sealed interface Command {
    /** [name]: z. B. „Pizza“. [replace]: ein laufender Timer gleichen Namens darf ersetzt werden (nach Rückfrage). */
    data class StartTimer(val duration: Duration, val name: String? = null, val replace: Boolean = false) : Command
    /** Ohne [name] und [id] alle bzw. der einzige passende Timer; [id] kommt aus einer Auswahl. */
    data class QueryTimer(val name: String? = null, val id: Long? = null) : Command
    data class PauseTimer(val name: String? = null, val id: Long? = null) : Command
    data class ResumeTimer(val name: String? = null, val id: Long? = null) : Command
    /** Abbrechen bzw. einen klingelnden Timer stoppen; [all]: alle Timer. */
    data class CancelTimer(val name: String? = null, val id: Long? = null, val all: Boolean = false) : Command
    data class SetPower(val deviceIds: List<String>, val on: Boolean) : Command
    data class SetLevel(val deviceIds: List<String>, val percent: Int) : Command
    data class StepLevel(val deviceIds: List<String>, val delta: Int) : Command
    data class ActivateScene(val sceneId: String) : Command
    /** Farbe oder Weißton, optional mit Helligkeit; schaltet ausgeschaltete Lichter ein. Bisher nur über die KI. */
    data class SetColor(val deviceIds: List<String>, val color: LightColor, val percent: Int? = null) : Command
    /**
     * Saugroboter starten, pausieren oder zur Station schicken. [mop]: beim Start wischen statt nur saugen; das geht erst
     * nach Rückfrage ([confirmed]), weil der Mopp danach lange trocknen muss.
     */
    data class Vacuum(val vacuumId: String, val command: VacuumCommand, val mop: Boolean = false, val confirmed: Boolean = false) : Command
    /** Nur diese Räume saugen; [roomIds] sind IDs aus [Catalog.Vacuum.rooms]. [mop]/[confirmed] wie bei [Vacuum]. */
    data class CleanRooms(val vacuumId: String, val roomIds: List<String>, val mop: Boolean = false, val confirmed: Boolean = false) : Command
    /** Wetter am Ort des Tablets; [day]: 0 heute, 1 morgen, 2 übermorgen. */
    data class QueryWeather(val day: Int = 0) : Command
    /** Rollläden: [action] `open`, `close`, `stop` oder `position` mit [position] (100 = offen). */
    data class Cover(val deviceIds: List<String>, val action: String, val position: Int? = null) : Command
    /** Heizung: feste [temperature], relativ [delta] (ab der eingestellten) oder [mode] `heat`/`off`. */
    data class Climate(val deviceIds: List<String>, val temperature: Float? = null, val delta: Float? = null, val mode: String? = null) : Command
    data class QueryClimate(val roomId: String, val humidity: Boolean = false) : Command
    data class Media(val action: MediaAction) : Command
    data class QueryTime(val date: Boolean = false) : Command
    /** „Stopp“, „danke“: nichts ausführen, die Blase schließt sofort. */
    data object Dismiss : Command
}

sealed interface Interpretation {
    data class Run(val command: Command) : Interpretation
    /** Mehrdeutig: Der Nutzer wählt eine der [options]; geraten wird nie. */
    data class Clarify(val question: String, val options: List<Option>) : Interpretation
    /**
     * Verstanden, aber nicht möglich oder nichts gefunden. [message] ist für die Anzeige. [unmatched]: Der Satz klang nur nach einem Befehl, es passte aber kein
     * Gerät und keine Szene („Wie hoch ist der Mount Everest“ wegen „hoch“). Mit KI geht so ein Satz an sie.
     */
    data class Refused(val message: String, val unmatched: Boolean = false) : Interpretation
    data class NotUnderstood(val transcript: String) : Interpretation

    data class Option(val label: String, val command: Command)
}

/** Vom erkannten Text zum Befehl: [Normalizer] → [IntentParser] → [EntityResolver]. */
object VoiceCommands {
    fun interpret(transcript: String, catalog: Catalog): Interpretation {
        if (QuickParser.dismissal(Normalizer.name(transcript)) != null) return Interpretation.Run(Command.Dismiss)
        val words = Normalizer.command(transcript)
        // Genau ein Szenenname („Gemütlich“, „Guten Morgen“) ist die Szene, auch wenn er nach einem Befehl klingt.
        catalog.scenes.firstOrNull { scene ->
            (listOf(scene.name) + scene.aliases).any { name -> Normalizer.command(name).let { it.isNotEmpty() && it == words } }
        }?.let { return Interpretation.Run(Command.ActivateScene(it.id)) }
        val intent = IntentParser.parse(words)?.let { spelled(it, transcript) }
            ?: return Interpretation.NotUnderstood(transcript)
        return EntityResolver.resolve(intent, catalog) ?: Interpretation.NotUnderstood(transcript)
    }

    /**
     * Klingt nach mehr, als der lokale Parser sicher kann: mehrere Ziele („Küche und Flur“, „beide Räume“), Stimmungen
     * („gemütlich“, „warm“) oder mehrere Schritte. Der Parser verwirft „und“ als Füllwort; er würde so nur einen Teil
     * ausführen oder das Falsche. Einfache Farben („blau“, „warmweiß“) kann er selbst. Wörter, die in Namen aus dem [catalog] vorkommen („Essen und Trinken“), zählen nicht.
     */
    fun needsAi(transcript: String, catalog: Catalog): Boolean {
        val names = (catalog.rooms.flatMap { listOf(it.name) + it.aliases } + catalog.devices.flatMap { listOf(it.name) + it.aliases } +
            catalog.scenes.flatMap { listOf(it.name) + it.aliases }).flatMap(Normalizer::name).toSet()
        return Normalizer.name(transcript).any { it in Complex && it !in names }
    }

    private val Complex = setOf(
        "und", "sowie", "sowohl", "beide", "beiden", "beides", "ausser", "ausserdem", "dann", "danach", "anschliessend",
        "farben", "bunt",
    )

    /** Timernamen so schreiben, wie sie gesagt wurden: `broetchen` → „Brötchen“. */
    private fun spelled(intent: Intent, transcript: String): Intent = when (intent) {
        is Intent.TimerStart -> intent.copy(name = intent.name?.let { displayName(it, transcript) })
        is Intent.TimerQuery -> intent.copy(name = intent.name?.let { displayName(it, transcript) })
        is Intent.TimerPause -> intent.copy(name = intent.name?.let { displayName(it, transcript) })
        is Intent.TimerResume -> intent.copy(name = intent.name?.let { displayName(it, transcript) })
        is Intent.TimerCancel -> intent.copy(name = intent.name?.let { displayName(it, transcript) })
        else -> intent
    }

    /** Sucht im Gesagten das Wort (oder den Wortanfang, „Pizzatimer“), das normalisiert [key] ergibt. */
    internal fun displayName(key: String, transcript: String): String {
        for (token in transcript.split(Regex("[^\\p{L}\\p{N}]+"))) {
            for (end in token.length downTo 1) {
                val part = token.substring(0, end)
                if (Normalizer.fold(part.lowercase()) == key) return part.replaceFirstChar { it.uppercaseChar() }
            }
        }
        return key.replaceFirstChar { it.uppercaseChar() }
    }
}

/**
 * Findet zu einem [Intent] die gemeinten Räume, Lichter oder Szenen. Vergleicht unscharf, damit Erkennungsfehler
 * und Schreibweisen („Wohnzimmer Lampe“ / „Wohnzimmerlampe“) nicht stören. Lieber nachfragen als falsch schalten.
 */
object EntityResolver {

    fun resolve(intent: Intent, catalog: Catalog): Interpretation? = when (intent) {
        is Intent.TimerStart -> Interpretation.Run(Command.StartTimer(intent.duration, intent.name))
        is Intent.TimerQuery -> Interpretation.Run(Command.QueryTimer(intent.name))
        is Intent.TimerPause -> Interpretation.Run(Command.PauseTimer(intent.name))
        is Intent.TimerResume -> Interpretation.Run(Command.ResumeTimer(intent.name))
        is Intent.TimerCancel -> Interpretation.Run(Command.CancelTimer(intent.name, all = intent.all))
        is Intent.Home -> home(intent, catalog)
        is Intent.Vacuum -> vacuum(intent.action, intent.words, catalog, intent.mop)
        is Intent.Weather -> Interpretation.Run(Command.QueryWeather(intent.day))
        is Intent.Cover -> devices(Catalog.Kind.Cover, intent.words, catalog, "Rollläden", QuickParser::isCoverWord) { ids ->
            when (val a = intent.action) {
                CoverAction.Open -> Command.Cover(ids, "open")
                CoverAction.Close -> Command.Cover(ids, "close")
                CoverAction.Stop -> Command.Cover(ids, "stop")
                is CoverAction.Position -> when (a.percent) {
                    100 -> Command.Cover(ids, "open")
                    0 -> Command.Cover(ids, "close")
                    else -> Command.Cover(ids, "position", a.percent)
                }
            }
        }
        is Intent.Climate -> devices(Catalog.Kind.Climate, intent.words, catalog, "Heizungen", { false }) { ids ->
            when (val a = intent.action) {
                is ClimateAction.Set -> Command.Climate(ids, temperature = a.celsius)
                is ClimateAction.Step -> Command.Climate(ids, delta = a.delta)
                ClimateAction.On -> Command.Climate(ids, mode = "heat")
                ClimateAction.Off -> Command.Climate(ids, mode = "off")
            }
        }
        is Intent.RoomClimate -> roomClimate(intent, catalog)
        is Intent.Media -> Interpretation.Run(Command.Media(intent.action))
        is Intent.Clock -> Interpretation.Run(Command.QueryTime(intent.date))
        Intent.Dismiss -> Interpretation.Run(Command.Dismiss)
    }

    /** Raum aus den Wörtern, sonst der des Tablets; ein unbekanntes Wort geht an die KI. */
    private fun roomClimate(intent: Intent.RoomClimate, catalog: Catalog): Interpretation {
        val words = intent.words.filter { it !in Ignored }
        val room = matchRoom(words, catalog)
        if (room != null && room.second.isNotEmpty() || room == null && words.isNotEmpty()) {
            return Interpretation.Refused("Keinen Raum „${words.joinToString(" ")}“ gefunden", unmatched = true)
        }
        val roomId = room?.first?.id ?: catalog.hereRoomId
            ?: return Interpretation.Refused("In welchem Raum?", unmatched = true)
        return Interpretation.Run(Command.QueryClimate(roomId, intent.humidity))
    }

    /**
     * Geräte einer Art ([kind]) zu den gesagten Wörtern: Raum („im Bad“) → alle dort, Gerätename → dieses, nichts →
     * Raum des Tablets bzw. das einzige Gerät; „alle“ → alle. [typeWord]: Gattungswörter wie „Rollladen“, die beim
     * Namensvergleich nicht zählen. [build] macht aus den IDs den Befehl.
     */
    private fun devices(
        kind: Catalog.Kind,
        said: List<String>,
        catalog: Catalog,
        what: String,
        typeWord: (String) -> Boolean,
        build: (List<String>) -> Command,
    ): Interpretation {
        val ofKind = catalog.devices.filter { it.kind == kind }
        if (ofKind.isEmpty()) return Interpretation.Refused("Keine $what freigegeben", unmatched = true)
        // „Markise“ ist eine eigene Art Beschattung: dann nur Geräte, die so heißen.
        val all = if (said.any { it.startsWith("markise") }) {
            ofKind.filter { d -> (listOf(d.name) + d.aliases).any { Normalizer.fold(it.lowercase()).contains("markise") } }.ifEmpty { ofKind }
        } else ofKind
        val words = said.filter { it !in Ignored && !(typeWord(it) && it in TypeWords) }
        val everywhere = said.any { it in Everywhere }
        val room = matchRoom(words, catalog)
        val roomId = room?.first?.id ?: if ("hier" in said) catalog.hereRoomId else null
        val rest = room?.second ?: words
        fun run(list: List<Catalog.Device>) = Interpretation.Run(build(list.map { it.id }))
        if (rest.isEmpty()) {
            val here = catalog.hereRoomId
            return when {
                roomId != null -> all.filter { it.roomId == roomId }.ifEmpty { return Interpretation.Refused("Keine $what in ${catalog.roomName(roomId)}") }.let(::run)
                everywhere || all.size == 1 -> run(all)
                here != null && all.any { it.roomId == here } -> run(all.filter { it.roomId == here })
                else -> Interpretation.Clarify(
                    "In welchem Raum?",
                    all.groupBy { it.roomId }.map { (r, list) -> Interpretation.Option(r?.let { catalog.roomName(it) } ?: list.first().name, build(list.map { it.id })) },
                )
            }
        }
        val pool = if (roomId != null) all.filter { it.roomId == roomId } else all
        val ranked = rank(rest, pool) { d ->
            (listOf(d.name) + d.aliases).map { n -> Normalizer.name(n).filterNot { typeWord(it) && it in TypeWords }.joinToString(" ") }.filter { it.isNotBlank() }
                .ifEmpty { listOf(d.name) }
        }
        val top = ranked.firstOrNull()?.takeIf { it.score >= Threshold }
            ?: return Interpretation.Refused("Kein Gerät „${rest.joinToString(" ")}“ gefunden", unmatched = true)
        val close = ranked.filter { it.score >= Threshold && top.score - it.score < Margin }.map { it.item }
        if (close.size == 1) return run(close)
        return Interpretation.Clarify("Welches Gerät?", close.map { d -> Interpretation.Option(label(d, catalog), build(listOf(d.id))) })
    }

    /**
     * „Sauge die Küche“: Sauger wählen (der einzige, sonst per Name), dann die genannten Räume unter seinen Räumen
     * suchen, auch über die Aliasse der gleichnamigen Räume aus Home Assistant. Ohne Raum reinigt er alles.
     */
    private fun vacuum(action: VacuumAction, said: List<String>, catalog: Catalog, mop: Boolean = false): Interpretation {
        if (catalog.vacuums.isEmpty()) return Interpretation.Refused("Kein Saugroboter freigegeben", unmatched = true)
        val words = said.filter { it !in Ignored && it != "licht" }
        val named = catalog.vacuums.filter { v -> nameWords(v).isNotEmpty() && nameWords(v).all { n -> words.any { similarity(n, it) >= Threshold } } }
        val candidates = named.ifEmpty { catalog.vacuums }
        fun forVacuum(v: Catalog.Vacuum): Interpretation {
            // Spitznamen wie „Robi“ gehören zum Sauger, nicht zu den Räumen.
            val rest = words.filter { w -> nameWords(v).none { similarity(it, w) >= Threshold } && w !in IntentParser.VacuumNicknames }
            return when (action) {
                VacuumAction.Pause -> Interpretation.Run(Command.Vacuum(v.id, VacuumCommand.Pause))
                VacuumAction.Return -> Interpretation.Run(Command.Vacuum(v.id, VacuumCommand.Return))
                VacuumAction.Clean -> {
                    if (rest.isEmpty()) return Interpretation.Run(Command.Vacuum(v.id, VacuumCommand.Start, mop = mop))
                    if (v.rooms.isEmpty()) return Interpretation.Refused("${v.name} kann keine einzelnen Räume reinigen")
                    val (rooms, unknown) = vacuumRooms(rest, v, catalog)
                    when {
                        // „Sauge die ganze Wohnung“: alles.
                        rooms.isEmpty() && unknown.all { it in WholeHome } -> Interpretation.Run(Command.Vacuum(v.id, VacuumCommand.Start, mop = mop))
                        unknown.any { it !in WholeHome } ->
                            Interpretation.Refused("${v.name} kennt keinen Raum „${unknown.filter { it !in WholeHome }.joinToString(" ")}“", unmatched = true)
                        else -> Interpretation.Run(Command.CleanRooms(v.id, rooms.map { it.id }, mop = mop))
                    }
                }
            }
        }
        candidates.singleOrNull()?.let { return forVacuum(it) }
        val options = candidates.mapNotNull { v -> (forVacuum(v) as? Interpretation.Run)?.let { Interpretation.Option(v.name, it.command) } }
        return when (options.size) {
            0 -> forVacuum(candidates.first())
            // Nur einer kennt den Raum: der ist gemeint.
            1 -> Interpretation.Run(options.single().command)
            else -> Interpretation.Clarify("Welcher Saugroboter?", options)
        }
    }

    private fun nameWords(v: Catalog.Vacuum) =
        (listOf(v.name) + v.aliases).flatMap(Normalizer::name).filter { it !in Ignored && it !in VacuumNameWords }.distinct()

    /** Räume des Saugers in [words], in gesagter Reihenfolge, und die Wörter, die keinem Raum gehören. */
    private fun vacuumRooms(words: List<String>, vacuum: Catalog.Vacuum, catalog: Catalog): Pair<List<Catalog.Room>, List<String>> {
        // Jeder Raum des Saugers mit allen Namen: eigener Name und Aliasse des passenden HA-Raums.
        val names = vacuum.rooms.associateWith { r ->
            val house = catalog.rooms.filter { h -> h.id == r.id || similarity(key(h.name), key(r.name)) >= Threshold }
            val all = (listOf(r.name) + r.aliases + house.flatMap { listOf(it.name) + it.aliases })
            val keys = all.map(::key).filter { it.isNotEmpty() }
            // „Vickys Klo“ heißt auch nur „Klo“; dazu gängige Gleichnamige („Bad“ ↔ „Badezimmer“).
            val last = all.mapNotNull { n -> Normalizer.name(n).filter { it !in Ignored }.takeIf { it.size > 1 }?.last() }.filter { it.length >= 3 }
            (keys + last + (keys + last).flatMap { RoomSynonyms[it].orEmpty() }).distinct()
        }
        val rest = words.toMutableList()
        val found = mutableListOf<Pair<Int, Catalog.Room>>()
        val order = words.indices.toMutableList()
        while (true) {
            var best: Triple<Catalog.Room, Double, IntRange>? = null
            for ((room, keys) in names) {
                if (found.any { it.second == room }) continue
                for (start in rest.indices) for (end in start until minOf(rest.size, start + 3)) {
                    val heard = rest.subList(start, end + 1).joinToString("")
                    val score = keys.maxOf { similarity(it, heard) }
                    if (score >= Threshold && score > (best?.second ?: 0.0)) best = Triple(room, score, start..end)
                }
            }
            val (room, _, span) = best ?: break
            found += order[span.first] to room
            for (i in span.reversed()) { rest.removeAt(i); order.removeAt(i) }
        }
        return found.sortedBy { it.first }.map { it.second } to rest
    }

    private fun key(name: String) = Normalizer.name(name).filter { it !in Ignored }.joinToString("")

    private fun home(intent: Intent.Home, catalog: Catalog): Interpretation? {
        val words = intent.words.filter { it !in Ignored }
        val everywhere = intent.words.any { it in Everywhere }
        val here = "hier" in intent.words

        // „Robbi starten“, „Robbi aus“: ein Saugroboter beim Namen genannt.
        val vacuumAction = when (intent.action) {
            HomeAction.On, HomeAction.Activate -> VacuumAction.Clean
            HomeAction.Off -> VacuumAction.Return
            else -> null
        }
        if (vacuumAction != null && words.isNotEmpty()) {
            catalog.vacuums.firstOrNull { v -> nameWords(v).isNotEmpty() && words.all { w -> nameWords(v).any { similarity(it, w) >= Threshold } } }
                ?.let { return vacuum(vacuumAction, words, catalog.copy(vacuums = listOf(it))) }
        }

        // Szenen zuerst: „Filmabend“, „Gute Nacht an“, „Szene Kochen“
        if (intent.action in SceneActions) {
            val scene = best(words, catalog.scenes) { listOf(it.name) + it.aliases }
            if (scene != null && scene.score >= Threshold && "licht" !in words) {
                return Interpretation.Run(Command.ActivateScene(scene.item.id))
            }
            if (intent.action == HomeAction.Activate) {
                return Interpretation.Refused("Keine Szene „${words.joinToString(" ")}“ gefunden", unmatched = true)
            }
            if (intent.action == HomeAction.None) return null
        }

        // Raum herauslösen, Rest ist der Gerätename.
        val room = matchRoom(words, catalog)
        val roomId = room?.first?.id ?: if (here) catalog.hereRoomId else null
        val rest = (room?.second ?: words).filter { it != "licht" }

        if (rest.isEmpty()) {
            return when {
                roomId != null -> lightsIn(roomId, catalog, intent.action)
                everywhere -> house(catalog, intent.action)
                catalog.hereRoomId != null -> lightsIn(catalog.hereRoomId, catalog, intent.action)
                else -> Interpretation.Clarify(
                    "In welchem Raum?",
                    catalog.rooms.filter { r -> catalog.devices.any { it.isLight && it.roomId == r.id } }
                        .mapNotNull { r -> command(catalog.devices.filter { it.isLight && it.roomId == r.id }, intent.action)?.let { Interpretation.Option(r.name, it) } },
                )
            }
        }

        val pool = if (roomId != null) catalog.devices.filter { it.roomId == roomId } else catalog.devices
        val ranked = rank(rest, pool) { listOf(it.name) + it.aliases }
        val top = ranked.firstOrNull()?.takeIf { it.score >= Threshold }
            ?: return Interpretation.Refused(
                if (roomId != null) "Kein „${rest.joinToString(" ")}“ in ${catalog.roomName(roomId)} gefunden"
                else "Kein Gerät „${rest.joinToString(" ")}“ gefunden",
                unmatched = roomId == null,
            )
        val close = ranked.filter { it.score >= Threshold && top.score - it.score < Margin }.map { it.item }
        val chosen = when {
            close.size == 1 -> close
            // Gleich benannte Geräte in mehreren Räumen: das hier im Raum nehmen.
            catalog.hereRoomId != null && close.count { it.roomId == catalog.hereRoomId } == 1 -> close.filter { it.roomId == catalog.hereRoomId }
            else -> {
                val options = close.mapNotNull { d -> command(listOf(d), intent.action)?.let { Interpretation.Option(label(d, catalog), it) } }
                return Interpretation.Clarify("Welches Gerät?", options)
            }
        }
        val device = chosen.single()
        if (device.kind == Catalog.Kind.Switch && (intent.action == HomeAction.On || intent.action == HomeAction.Off)) {
            return Interpretation.Run(Command.SetPower(listOf(device.id), intent.action == HomeAction.On))
        }
        // Schlösser nie per Sprache, keine PIN per Stimme: Aufschließen geht nur am Tablet ([SecureActions]).
        if (device.kind == Catalog.Kind.Lock) return Interpretation.Refused(de.heimdash.data.SecureActions.voiceRefusal())
        if (!device.isLight) return Interpretation.Refused("${device.name} kann ich per Sprache noch nicht steuern")
        return command(chosen, intent.action)?.let(Interpretation::Run)
    }

    private fun lightsIn(roomId: String, catalog: Catalog, action: HomeAction): Interpretation {
        val lights = catalog.devices.filter { it.isLight && it.roomId == roomId }
        if (lights.isEmpty()) return Interpretation.Refused("Keine Lichter in ${catalog.roomName(roomId)}")
        return command(lights, action)?.let(Interpretation::Run) ?: Interpretation.Refused("Das kann ich noch nicht")
    }

    /** Ganzes Haus: Ausschalten ist üblich, Einschalten selten gewollt, deshalb dort nachfragen. */
    private fun house(catalog: Catalog, action: HomeAction): Interpretation {
        val lights = catalog.devices.filter { it.isLight }
        if (lights.isEmpty()) return Interpretation.Refused("Keine Lichter gefunden")
        val command = command(lights, action) ?: return Interpretation.Refused("Das kann ich noch nicht")
        if (action == HomeAction.Off) return Interpretation.Run(command)
        val options = buildList {
            add(Interpretation.Option("Ganzes Haus", command))
            catalog.hereRoomId?.let { here ->
                command(lights.filter { it.roomId == here }, action)?.let { add(Interpretation.Option("Nur ${catalog.roomName(here)}", it)) }
            }
        }
        return Interpretation.Clarify("Wirklich alle Lichter?", options)
    }

    private fun command(devices: List<Catalog.Device>, action: HomeAction): Command? {
        val ids = devices.filter { it.isLight }.map { it.id }.ifEmpty { return null }
        return when (action) {
            HomeAction.On -> Command.SetPower(ids, true)
            HomeAction.Off -> Command.SetPower(ids, false)
            is HomeAction.Level -> Command.SetLevel(ids, action.percent)
            is HomeAction.Step -> Command.StepLevel(ids, action.delta)
            is HomeAction.Color -> Command.SetColor(ids, action.color.color, action.percent)
            HomeAction.Activate, HomeAction.None -> null
        }
    }

    /** Bester Raum, der als zusammenhängende Wortfolge vorkommt, und die Wörter ohne ihn. */
    private fun matchRoom(words: List<String>, catalog: Catalog): Pair<Catalog.Room, List<String>>? {
        var best: Triple<Catalog.Room, Double, IntRange>? = null
        for (room in catalog.rooms) {
            for (name in listOf(room.name) + room.aliases) {
                val joined = Normalizer.name(name).filter { it !in Ignored }.joinToString("")
                if (joined.isEmpty()) continue
                // Auch über mehrere gesagte Wörter, falls die Erkennung trennt: „Kinder Zimmer“.
                for (start in words.indices) {
                    for (end in start until minOf(words.size, start + 3)) {
                        val score = similarity(joined, words.subList(start, end + 1).joinToString(""))
                        if (score >= Threshold && score > (best?.second ?: 0.0)) best = Triple(room, score, start..end)
                    }
                }
            }
        }
        return best?.let { (room, _, span) -> room to words.filterIndexed { i, _ -> i !in span } }
    }

    private class Scored<T>(val item: T, val score: Double)

    private fun <T> best(words: List<String>, items: List<T>, names: (T) -> List<String>) = rank(words, items, names).firstOrNull()

    /**
     * Wie gut passen die gesagten Wörter zu einem Namen? Jedes Namenswort braucht ein ähnliches gesagtes Wort und
     * umgekehrt; der schwächere Wert zählt. Zusätzlich zusammengeschrieben vergleichen („steh lampe“ = „stehlampe“).
     */
    private fun <T> rank(words: List<String>, items: List<T>, names: (T) -> List<String>): List<Scored<T>> {
        if (words.isEmpty()) return emptyList()
        return items.map { item ->
            val score = names(item).maxOf { name ->
                val tokens = Normalizer.name(name).filter { it !in Ignored && it != "licht" }
                val spoken = words.filter { it != "licht" }
                if (tokens.isEmpty() || spoken.isEmpty()) 0.0 else {
                    val nameCovered = tokens.map { t -> spoken.maxOf { similarity(t, it) } }.average()
                    val spokenCovered = spoken.map { s -> tokens.maxOf { similarity(s, it) } }.average()
                    maxOf(minOf(nameCovered, spokenCovered), similarity(tokens.joinToString(""), spoken.joinToString("")))
                }
            }
            Scored(item, score)
        }.sortedByDescending { it.score }
    }

    private fun label(device: Catalog.Device, catalog: Catalog) =
        device.roomId?.let { "${device.name} · ${catalog.roomName(it)}" } ?: device.name

    private fun Catalog.roomName(id: String) = rooms.firstOrNull { it.id == id }?.name ?: id

    /** Jaro-Winkler: 1 = gleich. Verzeiht vertauschte und fehlende Buchstaben, bevorzugt gleichen Wortanfang. */
    internal fun similarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val window = (maxOf(a.length, b.length) / 2 - 1).coerceAtLeast(0)
        val aMatched = BooleanArray(a.length)
        val bMatched = BooleanArray(b.length)
        var matches = 0
        for (i in a.indices) {
            for (j in maxOf(0, i - window)..minOf(b.length - 1, i + window)) {
                if (bMatched[j] || a[i] != b[j]) continue
                aMatched[i] = true; bMatched[j] = true; matches++; break
            }
        }
        if (matches == 0) return 0.0
        var transpositions = 0
        var k = 0
        for (i in a.indices) {
            if (!aMatched[i]) continue
            while (!bMatched[k]) k++
            if (a[i] != b[k]) transpositions++
            k++
        }
        val m = matches.toDouble()
        val jaro = (m / a.length + m / b.length + (m - transpositions / 2.0) / m) / 3
        val prefix = a.zip(b).take(4).takeWhile { (x, y) -> x == y }.size
        val score = jaro + prefix * 0.1 * (1 - jaro)
        // Gleicher Anfang allein reicht nicht: „Party“ ist nicht „Partymodus“.
        val (short, long) = minOf(a.length, b.length) to maxOf(a.length, b.length)
        return if (long - short > 3) score * sqrt(short.toDouble() / long) else score
    }

    private const val Threshold = 0.88
    private const val Margin = 0.04

    private val SceneActions = setOf(HomeAction.Activate, HomeAction.On, HomeAction.None)
    private val Everywhere = setOf("alle", "allen", "alles", "ueberall", "saemtliche", "haus", "wohnung")
    /** Wörter ohne Bedeutung für die Zielsuche. */
    private val Ignored = setOf(
        "im", "in", "ins", "auf", "am", "von", "vom", "zu", "zum", "zur", "fuer", "bei", "beim", "mit",
        "ein", "eine", "einen", "einer", "einem", "alle", "allen", "alles", "saemtliche", "ueberall", "hier",
        "ganz", "ganze", "ganzen", "ganzes", "etwas", "bisschen", "wenig", "noch", "wieder", "komplett", "haus", "wohnung",
        "helligkeit", "dimmen", "prozent", "es", "farbe",
    )
    /** Gattungswörter in Rollladennamen („Rollladen Terrasse“), die beim Namensvergleich nicht zählen. */
    private val TypeWords = setOf(
        "rollladen", "rolladen", "rolllaeden", "rollaeden", "rollo", "rollos", "jalousie", "jalousien", "markise", "markisen",
        "beschattung", "raffstore",
    )
    /** Gattungswörter in Saugernamen („Saugroboter Robbi“), die kein Erkennungsmerkmal sind. */
    private val VacuumNameWords = setOf("saugroboter", "staubsauger", "sauger", "roboter", "robot", "vacuum")

    /** „Die ganze Wohnung“, „überall“: kein einzelner Raum. */
    private val WholeHome = setOf("ganze", "ganzen", "wohnung", "haus", "ueberall", "alles", "alle", "raeume", "komplett", "einmal", "durch")

    /** Gleichnamige Räume, in beide Richtungen; Schlüssel wie aus [key] (ohne Umlaute, zusammengeschrieben). */
    private val RoomSynonyms: Map<String, List<String>> = listOf(
        listOf("bad", "badezimmer", "badzimmer"),
        listOf("klo", "toilette", "wc", "gaesteklo", "gaeste wc"),
        listOf("waschkammer", "waschraum", "waschkueche", "hauswirtschaftsraum"),
        listOf("buero", "arbeitszimmer"),
        listOf("wohnzimmer", "stube"),
        listOf("flur", "diele", "gang"),
        listOf("eingang", "eingangsbereich", "windfang"),
        listOf("esszimmer", "essbereich"),
        listOf("schlafzimmer", "schlafraum"),
        listOf("kinderzimmer", "kinder zimmer"),
    ).flatMap { group -> group.map { it.replace(" ", "") }.let { g -> g.map { k -> k to (g - k) } } }.toMap()
}
