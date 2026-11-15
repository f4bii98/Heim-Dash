package de.heimdash.assistant.intent

/**
 * „Durchsage“, „Mach eine Durchsage in der Küche“, „Gegensprechen an alle“: öffnet das Gegensprechen. Nur wenn der
 * Satz damit anfängt (nach Füllwörtern wie „mach eine“), damit „Was ist eine Durchsage?“ weiter zur KI geht.
 */
object IntercomCommand {
    /** Erkannter Befehl; [roomId]: genannter Raum aus dem Katalog, sonst `null` (an alle). */
    data class Request(val roomId: String? = null)

    fun parse(transcript: String, rooms: List<Catalog.Room> = emptyList()): Request? {
        val words = Normalizer.name(transcript).dropWhile { it in Lead }
        val first = words.firstOrNull() ?: return null
        if (!first.startsWith("durchsage") && first !in Triggers) return null
        val rest = words.drop(1).filter { it !in Glue }
        if (rest.isEmpty()) return Request()
        val room = rooms.firstOrNull { room ->
            (listOf(room.name) + room.aliases).any { name ->
                val key = Normalizer.name(name)
                key.isNotEmpty() && rest.windowed(key.size).any { it == key }
            }
        }
        return Request(room?.id)
    }

    private val Lead = setOf("hey", "bitte", "mach", "mache", "machen", "starte", "start", "starten", "neue", "eine", "ein", "einen", "sende", "schick")
    private val Triggers = setOf("gegensprechen", "gegensprechanlage", "sprechanlage", "intercom")
    private val Glue = setOf("an", "in", "im", "ins", "in", "die", "der", "den", "dem", "das", "zu", "zum", "zur", "alle", "ueberall", "bitte", "haus", "ganze", "ganzen")
}
