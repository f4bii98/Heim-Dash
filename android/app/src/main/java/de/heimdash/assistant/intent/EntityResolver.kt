package de.heimdash.assistant.intent

import de.heimdash.data.LightColor
import java.time.Duration
import kotlin.math.sqrt

/** Was die Sprache sehen darf: Räume, Geräte und Szenen in der Form, die der Resolver braucht. */
data class Catalog(
    val rooms: List<Room>,
    val devices: List<Device>,
    val scenes: List<Scene>,
    /** Raum, in dem das Tablet hängt; Ziel von „Licht an“ ohne Ortsangabe. */
    val hereRoomId: String? = null,
) {
    data class Room(val id: String, val name: String, val aliases: List<String> = emptyList())
    data class Device(
        val id: String,
        val name: String,
        val roomId: String?,
        val isLight: Boolean,
        val aliases: List<String> = emptyList(),
    )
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
        val intent = IntentParser.parse(Normalizer.command(transcript))?.let { spelled(it, transcript) }
            ?: return Interpretation.NotUnderstood(transcript)
        return EntityResolver.resolve(intent, catalog) ?: Interpretation.NotUnderstood(transcript)
    }

    /**
     * Klingt nach mehr, als der lokale Parser sicher kann: mehrere Ziele („Küche und Flur“, „beide Räume“), Farben
     * oder mehrere Schritte. Der Parser verwirft „und“ als Füllwort und kennt keine Farben; er würde so nur einen Teil
     * ausführen oder das Falsche. Wörter, die in Namen aus dem [catalog] vorkommen („Essen und Trinken“), zählen nicht.
     */
    fun needsAi(transcript: String, catalog: Catalog): Boolean {
        val names = (catalog.rooms.flatMap { listOf(it.name) + it.aliases } + catalog.devices.flatMap { listOf(it.name) + it.aliases } +
            catalog.scenes.flatMap { listOf(it.name) + it.aliases }).flatMap(Normalizer::name).toSet()
        return Normalizer.name(transcript).any { it in Complex && it !in names }
    }

    private val Complex = setOf(
        "und", "sowie", "sowohl", "beide", "beiden", "beides", "ausser", "ausserdem", "dann", "danach", "anschliessend",
        "rot", "rote", "roten", "orange", "gelb", "gelbe", "gruen", "gruene", "blau", "blaue", "blauen", "lila", "violett",
        "pink", "rosa", "tuerkis", "weiss", "warmweiss", "kaltweiss", "farbe", "farben", "bunt", "gemuetlich", "warm", "kalt",
    )

    /** Timernamen so schreiben, wie sie gesagt wurden: `broetchen` → „Brötchen“. */
    private fun spelled(intent: Intent, transcript: String): Intent = when (intent) {
        is Intent.TimerStart -> intent.copy(name = intent.name?.let { displayName(it, transcript) })
        is Intent.TimerQuery -> intent.copy(name = intent.name?.let { displayName(it, transcript) })
        is Intent.TimerPause -> intent.copy(name = intent.name?.let { displayName(it, transcript) })
        is Intent.TimerResume -> intent.copy(name = intent.name?.let { displayName(it, transcript) })
        is Intent.TimerCancel -> intent.copy(name = intent.name?.let { displayName(it, transcript) })
        is Intent.Home -> intent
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
    }

    private fun home(intent: Intent.Home, catalog: Catalog): Interpretation? {
        val words = intent.words.filter { it !in Ignored }
        val everywhere = intent.words.any { it in Everywhere }
        val here = "hier" in intent.words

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
        "helligkeit", "dimmen", "prozent",
    )
}
