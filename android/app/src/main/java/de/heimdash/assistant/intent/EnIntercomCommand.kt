package de.heimdash.assistant.intent

/**
 * „Make an announcement in the kitchen“, „Intercom to everyone“, „Broadcast“: öffnet das Gegensprechen; Gegenstück zu
 * [IntercomCommand]. Nur wenn der Satz damit anfängt (nach Füllwörtern wie „make an“), damit „What is an announcement?“
 * weiter zur KI geht.
 */
object EnIntercomCommand {
    fun parse(transcript: String, rooms: List<Catalog.Room> = emptyList()): IntercomCommand.Request? {
        val words = EnNormalizer.name(transcript).dropWhile { it in Lead }
        val first = words.firstOrNull() ?: return null
        if (!first.startsWith("announce") && first !in Triggers) return null
        val rest = words.drop(1).filter { it !in Glue }
        if (rest.isEmpty()) return IntercomCommand.Request()
        val room = rooms.firstOrNull { room ->
            (listOf(room.name) + room.aliases).any { name ->
                val key = EnNormalizer.name(name)
                key.isNotEmpty() && rest.windowed(key.size).any { it == key }
            }
        }
        return IntercomCommand.Request(room?.id)
    }

    private val Lead = setOf(
        "hey", "please", "make", "start", "begin", "do", "send", "a", "an", "new", "can", "could", "you", "i", "want", "would", "like",
        "to", "open", "let", "us", "me", "lets", "now", "just", "turn", "on", "the", "set", "up", "put",
    )
    private val Triggers = setOf("intercom", "broadcast", "announcement", "announcements", "paging", "page")
    private val Glue = setOf(
        "in", "to", "at", "on", "the", "everyone", "everywhere", "all", "rooms", "whole", "house", "home", "entire", "please", "for", "into",
        "throughout", "every", "room", "of", "over", "across", "mode", "a", "an",
    )
}
