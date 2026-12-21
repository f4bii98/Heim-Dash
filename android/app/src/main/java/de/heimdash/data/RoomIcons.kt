package de.heimdash.data

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import de.heimdash.tr
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import de.heimdash.R
import java.util.Locale

/**
 * Symbol eines Raums auf Kacheln und im Face-Editor. [words]: Teile von Raumnamen, an denen es erkannt wird
 * (klein geschrieben, ohne Umlaute), [mdi]: Symbole aus Home Assistant (`mdi:…` ohne Präfix), die dazu passen.
 * Die Reihenfolge zählt: Spezielles steht vor Allgemeinem, damit „Gäste-WC“ ein WC wird und kein Gästezimmer.
 */
enum class RoomIcon(@StringRes val labelRes: Int, @DrawableRes val icon: Int, val words: List<String>, val mdi: List<String> = emptyList()) {
    Wc(R.string.ri_wc, R.drawable.ic_room_wc, listOf("wc", "toilet", "klo"), listOf("toilet", "human-male-female", "paper-roll")),
    Shower(R.string.ri_shower, R.drawable.ic_room_shower, listOf("dusch", "shower"), listOf("shower", "shower-head")),
    Bath(R.string.ri_bath, R.drawable.ic_room_bath, listOf("bad", "bath", "wellness", "sauna"), listOf("bathtub", "bathtub-outline", "bath", "spa")),
    Kitchen(R.string.ri_kitchen, R.drawable.ic_room_kitchen, listOf("kuche", "kitchen", "kochen"), listOf("stove", "chef-hat", "pot-steam", "fridge", "countertop", "kitchen")),
    Living(R.string.ri_living_room, R.drawable.ic_room_living, listOf("wohn", "living", "stube", "lounge", "kino"), listOf("sofa", "sofa-outline", "sofa-single", "television", "theater")),
    Dining(R.string.ri_dining, R.drawable.ic_room_dining, listOf("essz", "essen", "essbereich", "dining"), listOf("silverware-fork-knife", "table-chair", "silverware")),
    Baby(R.string.ri_baby, R.drawable.ic_room_baby, listOf("baby"), listOf("baby-carriage", "cradle", "baby-face")),
    Kids(R.string.ri_kids_room, R.drawable.ic_room_kids, listOf("kind", "kids", "spiel", "nursery"), listOf("teddy-bear", "toy-brick", "human-child", "puzzle")),
    Guest(R.string.ri_guest_room, R.drawable.ic_room_guest, listOf("gast", "gaste", "guest"), listOf("bed-single", "bed-single-outline")),
    Bedroom(R.string.ri_bedroom, R.drawable.ic_room_bedroom, listOf("schlaf", "bed", "eltern", "ankleide"), listOf("bed", "bed-king", "bed-double", "bed-outline", "bed-empty", "bed-queen")),
    Office(R.string.ri_office, R.drawable.ic_room_office, listOf("buro", "office", "arbeit", "studio", "desk"), listOf("desk", "laptop", "monitor", "briefcase", "chair-rolling", "office-building")),
    Laundry(R.string.ri_laundry_room, R.drawable.ic_room_laundry, listOf("wasch", "laundry", "hauswirtschaft", "hwr", "bugel"), listOf("washing-machine", "tumble-dryer", "iron")),
    Stairs(R.string.ri_stairs, R.drawable.ic_room_stairs, listOf("trepp", "stair"), listOf("stairs", "stairs-up", "stairs-down")),
    Entrance(R.string.ri_entrance, R.drawable.ic_room_entrance, listOf("eingang", "diele", "entr", "windfang", "haustur"), listOf("door", "door-closed", "door-open")),
    Hallway(R.string.ri_hallway, R.drawable.ic_room_hallway, listOf("flur", "gang", "hall", "korridor", "corridor", "galerie"), listOf("floor-plan", "door-sliding")),
    Basement(R.string.ri_basement, R.drawable.ic_room_basement, listOf("keller", "basement", "heizungsraum", "technik"), listOf("home-floor-negative-1", "water-boiler", "home-floor-b")),
    Attic(R.string.ri_attic, R.drawable.ic_room_attic, listOf("dach", "attic", "speicher", "spitzboden"), listOf("home-roof", "roofing", "home-floor-a")),
    Storage(R.string.ri_storage_room, R.drawable.ic_room_storage, listOf("abstell", "vorrat", "storage", "kammer", "lager", "speis"), listOf("package-variant", "archive", "warehouse", "shelf")),
    Garage(R.string.ri_garage, R.drawable.ic_room_garage, listOf("garage", "carport", "stellplatz"), listOf("garage", "garage-variant", "car", "garage-open")),
    Workshop(R.string.ri_workshop, R.drawable.ic_room_workshop, listOf("werkstatt", "hobby", "bastel", "workshop"), listOf("hammer-wrench", "tools", "toolbox")),
    Fitness(R.string.ri_fitness, R.drawable.ic_room_fitness, listOf("fitness", "sport", "gym"), listOf("dumbbell", "weight-lifter")),
    Pool(R.string.ri_pool, R.drawable.ic_room_pool, listOf("pool", "schwimm"), listOf("pool", "swim")),
    Balcony(R.string.ri_balcony, R.drawable.ic_room_balcony, listOf("balkon", "balcony", "loggia"), listOf("balcony")),
    Terrace(R.string.ri_terrace, R.drawable.ic_room_terrace, listOf("terrass", "terrace", "patio", "veranda", "wintergarten"), listOf("deck", "umbrella-beach", "table-furniture")),
    Garden(R.string.ri_garden, R.drawable.ic_room_garden, listOf("garten", "garden", "aussen", "outside", "outdoor", "hof", "einfahrt"), listOf("tree", "flower", "pine-tree", "grass", "home-outline", "nature", "outdoor-lamp")),
    Room(R.string.ri_room, R.drawable.ic_home, emptyList(), listOf("home")),
    ;

    val label: String get() = tr(labelRes)

    companion object {
        /** Aus dem Raumnamen geraten; [Room], wenn nichts passt. */
        fun guess(name: String): RoomIcon {
            val n = name.lowercase(Locale.GERMAN)
                .replace("ä", "a").replace("ö", "o").replace("ü", "u").replace("ß", "ss")
            // „Badezimmer“ und „Bad“ ja, „Badminton“ eher nicht; deshalb nur am Wortanfang.
            val words = n.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
            return entries.firstOrNull { icon -> icon.words.any { w -> words.any { it.startsWith(w) } || (w.length >= 4 && n.contains(w)) } } ?: RoomIcon.Room
        }

        /** Aus dem Symbol, das der Raum in Home Assistant hat (`mdi:sofa`); null, wenn keins passt. */
        fun fromMdi(icon: String?): RoomIcon? {
            val name = icon?.removePrefix("mdi:")?.takeIf { it.isNotBlank() } ?: return null
            return entries.firstOrNull { name in it.mdi }
        }

        /**
         * Gewähltes Symbol vor dem aus Home Assistant vor dem geratenen. Das allgemeine Haus aus Home Assistant
         * („mdi:home“ ist oft nur der Standard) zählt nicht, solange der Name etwas Besseres hergibt.
         */
        fun resolve(name: String, haIcon: String?, chosen: RoomIcon?): RoomIcon =
            chosen ?: fromMdi(haIcon)?.takeIf { it != RoomIcon.Room } ?: guess(name)
    }
}

/** Selbst gewählte Raumsymbole je Raum-ID; gelten auf allen Faces. */
object RoomIcons {
    private var prefs: android.content.SharedPreferences? = null

    var chosen by mutableStateOf<Map<String, RoomIcon>>(emptyMap())
        private set

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("room_icons", Context.MODE_PRIVATE)
        prefs = p
        chosen = p.all.mapNotNull { (id, v) -> RoomIcon.entries.firstOrNull { it.name == v }?.let { id to it } }.toMap()
    }

    /** `null` setzt auf automatisch zurück. */
    fun choose(roomId: String, icon: RoomIcon?) {
        chosen = if (icon == null) chosen - roomId else chosen + (roomId to icon)
        prefs?.edit { if (icon == null) remove(roomId) else putString(roomId, icon.name) }
    }

    fun of(room: de.heimdash.data.Room?): RoomIcon =
        if (room == null) RoomIcon.Room else RoomIcon.resolve(room.name, room.icon, chosen[room.id])
}
