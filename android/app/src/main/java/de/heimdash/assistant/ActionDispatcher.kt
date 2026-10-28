package de.heimdash.assistant

import de.heimdash.assistant.intent.Catalog
import de.heimdash.assistant.intent.Command
import de.heimdash.data.DeviceKind
import de.heimdash.data.EntityAccess
import de.heimdash.data.HomeAssistant
import de.heimdash.data.HomeState
import de.heimdash.data.TimerPhase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import java.time.Duration

/**
 * Das Zuhause so, wie die Sprachsteuerung es sieht. [hereRoomId] ist der Raum dieses Tablets.
 * [HomeState] enthält mit Home Assistant nur freigegebene Entitäten (siehe [EntityAccess]); mehr bekommt
 * auch eine KI nicht zu sehen.
 */
fun HomeState.voiceCatalog(hereRoomId: String? = null) = Catalog(
    rooms = rooms.filter { it.id != HomeAssistant.NO_ROOM }.map { Catalog.Room(it.id, it.name, it.aliases) },
    devices = devices.map { Catalog.Device(it.id, it.name, it.roomId.takeIf { r -> r != HomeAssistant.NO_ROOM }, it.kind == DeviceKind.Light, it.aliases) },
    scenes = scenes.map { Catalog.Scene(it.id, it.name, it.aliases) },
    hereRoomId = hereRoomId?.takeIf { id -> rooms.any { it.id == id } },
)

sealed interface Outcome {
    /** Ausgeführt; [text] steht in der Blase, z. B. „Wohnzimmer · 40 %“. [answer]: eine Auskunft statt einer Aktion. */
    data class Done(val text: String, val answer: Boolean = false) : Outcome
    /** Nicht ausgeführt; [text] erklärt warum. */
    data class Failed(val text: String) : Outcome
    /** Erst nach Zustimmung: [command] ausführen, wenn der Nutzer „Ja“ wählt. */
    data class Confirm(val question: String, val command: Command) : Outcome
    /** Diese Anfrage wurde schon ausgeführt. */
    data object Duplicate : Outcome
}

/**
 * Führt aufgelöste Sprachbefehle aus: Licht und Szenen über [HomeState] (Demo oder Home Assistant), Timer über
 * dessen [HomeState.timer]. Meldet Erfolg erst, wenn Home Assistant bestätigt hat, und führt jede Anfrage
 * höchstens einmal aus – auch wenn die Spracherkennung ein Endergebnis doppelt liefert.
 */
class ActionDispatcher(private val home: HomeState) {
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
            Outcome.Failed(if (home.remote == null) "Das hat nicht geklappt" else "Home Assistant hat abgelehnt")
        }
    }

    private suspend fun execute(command: Command): Outcome {
        if (command.entityIds().any(::blocked)) return Outcome.Failed("Für dieses Tablet nicht freigegeben")
        val timer = home.timer
        return when (command) {
            is Command.StartTimer -> {
                if (timer.phase != TimerPhase.Idle && !command.replace) {
                    return Outcome.Confirm("Es läuft noch ein Timer (${spoken(timer.remaining())}). Ersetzen?", command.copy(replace = true))
                }
                timer.start(command.duration)
                Outcome.Done("Timer ${spoken(command.duration)}")
            }
            Command.QueryTimer -> when (timer.phase) {
                TimerPhase.Idle -> Outcome.Done("Es läuft kein Timer", answer = true)
                TimerPhase.Active -> Outcome.Done("Noch ${spoken(timer.remaining())}", answer = true)
                TimerPhase.Paused -> Outcome.Done("Pausiert, noch ${spoken(timer.remaining())}", answer = true)
            }
            Command.PauseTimer -> {
                if (timer.phase != TimerPhase.Active) return Outcome.Failed("Es läuft kein Timer")
                timer.pause()
                Outcome.Done("Timer pausiert")
            }
            Command.ResumeTimer -> {
                if (timer.phase != TimerPhase.Paused) return Outcome.Failed("Kein pausierter Timer")
                timer.resume()
                Outcome.Done("Timer läuft weiter")
            }
            Command.CancelTimer -> {
                if (timer.phase == TimerPhase.Idle) return Outcome.Failed("Es läuft kein Timer")
                timer.cancel()
                Outcome.Done("Timer beendet")
            }
            is Command.SetPower -> {
                home.setLights(command.deviceIds, command.on)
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
            is Command.ActivateScene -> {
                val scene = home.scenes.firstOrNull { it.id == command.sceneId } ?: return Outcome.Failed("Szene nicht gefunden")
                home.activateAndWait(scene)
                Outcome.Done("${scene.name} aktiviert")
            }
        }
    }

    /** Mit Home Assistant darf nur Freigegebenes gesteuert werden; die Demo kennt keine Sperren. */
    private fun blocked(entityId: String) = home.remote != null && !EntityAccess.isAllowed(entityId)

    private fun Command.entityIds(): List<String> = when (this) {
        is Command.SetPower -> deviceIds
        is Command.SetLevel -> deviceIds
        is Command.StepLevel -> deviceIds
        is Command.ActivateScene -> listOf(sceneId)
        else -> emptyList()
    }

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
