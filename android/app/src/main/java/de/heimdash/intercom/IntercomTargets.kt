package de.heimdash.intercom

import de.heimdash.tr
import de.heimdash.R
import de.heimdash.data.Device
import de.heimdash.data.DeviceKind
import de.heimdash.data.HaMusicPlayer
import de.heimdash.data.Room

/** Ein Lautsprecher, der eine Durchsage abspielen kann. [tablet]: ein anderes HeimDash-Tablet (HeimDash Tablet Player). */
data class IntercomSpeaker(
    val entityId: String,
    val name: String,
    val roomId: String?,
    val tablet: Boolean = false,
    /** Kann Ansagen über laufende Musik legen (`announce`), statt sie zu ersetzen. */
    val announce: Boolean = false,
)

/** Wohin die Durchsage geht: alle, ein Raum oder ein einzelner Lautsprecher. */
sealed interface IntercomTarget {
    val label: String

    data object Everywhere : IntercomTarget {
        override val label = tr(R.string.ict_all)
    }
    data class Room(val id: String, val name: String) : IntercomTarget {
        override val label get() = name
    }
    data class Speaker(val speaker: IntercomSpeaker) : IntercomTarget {
        override val label get() = speaker.name
    }
}

/** Auswahl im Menü „An alle ⌄“: erst alle, dann Räume mit Lautsprechern, dann einzelne Lautsprecher. */
data class IntercomChoices(val speakers: List<IntercomSpeaker>, val rooms: List<IntercomTarget.Room>) {
    val targets: List<IntercomTarget> get() =
        if (speakers.isEmpty()) emptyList()
        else listOf(IntercomTarget.Everywhere) + rooms + speakers.map(IntercomTarget::Speaker)

    /** Die Lautsprecher, die [target] meint. */
    fun resolve(target: IntercomTarget): List<IntercomSpeaker> = when (target) {
        IntercomTarget.Everywhere -> speakers
        is IntercomTarget.Room -> speakers.filter { it.roomId == target.id }
        is IntercomTarget.Speaker -> speakers.filter { it.entityId == target.speaker.entityId }
    }

    /** Das Ziel zur Vorwahl; was es nicht (mehr) gibt, wird „An alle“. */
    fun target(preset: Intercom.Preset): IntercomTarget = when (preset) {
        Intercom.Preset.Everywhere -> IntercomTarget.Everywhere
        is Intercom.Preset.Room -> rooms.firstOrNull { it.id == preset.roomId } ?: IntercomTarget.Everywhere
        is Intercom.Preset.Speaker -> speakers.firstOrNull { it.entityId == preset.entityId }?.let(IntercomTarget::Speaker) ?: IntercomTarget.Everywhere
    }

    companion object {
        /** HA-Merkmal `MEDIA_ANNOUNCE` von `media_player`. */
        private const val AnnounceFeature = 1 shl 20
        /** HA-Merkmal `PLAY_MEDIA`. */
        private const val PlayMediaFeature = 512

        /**
         * Lautsprecher aus den `media_player`-Entitäten von Home Assistant. Weg fallen: nicht erreichbare, Fernseher,
         * Player ohne `play_media` und Dienste, die keine Audiodateien abspielen (YouTube-Music-Steuerung, Alexa), sowie
         * dieses Tablet selbst ([ownTabletId]). Den Raum liefert das passende Gerät aus [devices].
         */
        fun from(players: List<HaMusicPlayer>, devices: List<Device>, rooms: List<Room>, ownTabletId: String? = null): IntercomChoices {
            val byId = devices.associateBy { it.id }
            val speakers = players.asSequence()
                .filter { it.available && it.platform !in NoAudioPlatforms }
                .filter { it.supports(PlayMediaFeature) }
                .filter { byId[it.id]?.kind != DeviceKind.Tv && it.attributes.optString("device_class") != "tv" }
                .filter { ownTabletId == null || it.platform != TabletPlatform || !ownTablet(it, ownTabletId) }
                .map { p ->
                    IntercomSpeaker(
                        entityId = p.id,
                        name = p.name,
                        roomId = byId[p.id]?.roomId?.takeIf { id -> rooms.any { it.id == id } },
                        tablet = p.platform == TabletPlatform,
                        announce = p.supports(AnnounceFeature),
                    )
                }
                .sortedWith(compareBy({ it.tablet }, { it.name.lowercase() }))
                .toList()
            val roomTargets = rooms.filter { r -> speakers.any { it.roomId == r.id } }.map { IntercomTarget.Room(it.id, it.name) }
            return IntercomChoices(speakers, roomTargets)
        }

        const val TabletPlatform = "heimdash_player"
        private val NoAudioPlatforms = setOf("ytube_music_player", "alexa_devices", "alexa_media")

        /**
         * Dieses Tablet erkennt man am Attribut `tablet_id`, sobald der Tablet Player es meldet; bis dahin erscheint es
         * mit in der Liste (es spielt die eigene Durchsage dann einfach mit).
         */
        private fun ownTablet(p: HaMusicPlayer, ownTabletId: String) = p.attributes.optString("tablet_id") == ownTabletId
    }
}
