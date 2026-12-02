package de.heimdash.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.time.LocalTime

/**
 * Ruhezustand und Helligkeit der Anzeige.
 * - [dimAfterMin]: so lange ohne Berührung oder Bewegung, bis abgedunkelt wird; 0 heißt nie.
 * - [nightBlack] mit [nightFrom]..[nightUntil] (Minuten des Tages): in diesem Fenster wird statt abgedunkelt ganz schwarz.
 *   Der Bildschirm bleibt dabei technisch an, damit eine Berührung weckt; Tap-to-Wake gibt es auf dem Gerät nicht.
 * - [motionWake]: Bewegung vor der Frontkamera zählt wie eine Berührung.
 * - [autoBrightness]: Displayhelligkeit nach dem Umgebungslicht (siehe [AmbientLight]); der Regler verschiebt sie nur.
 * - [sleepScene], [roomScene], [nearScene]: was abgedunkelt, bei Bewegung im Raum und nah am Tablet zu sehen ist.
 */
data class DisplaySettings(
    val dimAfterMin: Int = 1,
    val nightBlack: Boolean = false,
    val nightFrom: Int = 23 * 60,
    val nightUntil: Int = 6 * 60,
    val motionWake: Boolean = true,
    val autoBrightness: Boolean = true,
    val sleepScene: DisplayScene = DisplayScene.Photo,
    val roomScene: DisplayScene = DisplayScene.Photo,
    val nearScene: DisplayScene = DisplayScene.LastFace,
) {
    /** Liegt [time] im Schwarz-Fenster? Das Fenster darf über Mitternacht gehen. */
    fun isNight(time: LocalTime): Boolean {
        if (!nightBlack || nightFrom == nightUntil) return false
        val m = time.hour * 60 + time.minute
        return if (nightFrom < nightUntil) m in nightFrom until nightUntil else m >= nightFrom || m < nightUntil
    }

    companion object {
        val DimChoices = listOf(0, 1, 2, 5, 10, 30)
    }
}

/**
 * Was die Anzeige in einem Zustand zeigt (abgedunkelt, jemand im Raum, jemand nah dran).
 * - [Photo]: eigenes Foto mit Uhr; ohne Fotos wie [LastFace]
 * - [LastFace]: das Face, das zuletzt von Hand gewählt war
 * - [Face]: ein bestimmtes Face aus der Face-Liste
 * - [Apps]: der Startbildschirm mit den Apps; abgedunkelt wie [LastFace]
 */
sealed interface DisplayScene {
    data object Photo : DisplayScene
    data object LastFace : DisplayScene
    data object Apps : DisplayScene
    data class Face(val id: Long) : DisplayScene

    fun encode(): String = when (this) {
        Photo -> "photo"
        LastFace -> "last"
        Apps -> "apps"
        is Face -> "face:$id"
    }

    companion object {
        fun decode(raw: String?): DisplayScene? = when {
            raw == null -> null
            raw == "photo" -> Photo
            raw == "last" -> LastFace
            raw == "apps" -> Apps
            raw.startsWith("face:") -> raw.removePrefix("face:").toLongOrNull()?.let(::Face)
            else -> null
        }
    }
}

/**
 * Gemeinsamer Stand für Ruhezustand und Helligkeit. Die Kamera meldet Bewegung über [motion], die Anzeige setzt
 * daraufhin ihre Ruhe-Zählung zurück. Alle Methoden auf dem Hauptthread aufrufen.
 */
object DisplayRest {
    private const val Prefs = "display"

    var settings by mutableStateOf(DisplaySettings())
        private set

    /** Zeitpunkt (uptimeMillis) der letzten Bewegung vor der Kamera. */
    var motionAt by mutableLongStateOf(0L)
        private set

    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        AmbientLight.load(context)
        val p = context.getSharedPreferences(Prefs, Context.MODE_PRIVATE)
        val d = DisplaySettings()
        settings = DisplaySettings(
            dimAfterMin = p.getInt("dim_after_min", d.dimAfterMin),
            nightBlack = p.getBoolean("night_black", d.nightBlack),
            nightFrom = p.getInt("night_from", d.nightFrom),
            nightUntil = p.getInt("night_until", d.nightUntil),
            motionWake = p.getBoolean("motion_wake", d.motionWake),
            // Neuer Schlüssel: Die Automatik ist seit der Überarbeitung standardmäßig an, auch wenn sie früher aus war.
            autoBrightness = p.getBoolean("auto_brightness_v2", d.autoBrightness),
            sleepScene = DisplayScene.decode(p.getString("scene_sleep", null)) ?: d.sleepScene,
            roomScene = DisplayScene.decode(p.getString("scene_room", null)) ?: d.roomScene,
            nearScene = DisplayScene.decode(p.getString("scene_near", null)) ?: d.nearScene,
        )
    }

    fun update(context: Context, settings: DisplaySettings) {
        this.settings = settings
        context.getSharedPreferences(Prefs, Context.MODE_PRIVATE).edit {
            putInt("dim_after_min", settings.dimAfterMin)
            putBoolean("night_black", settings.nightBlack)
            putInt("night_from", settings.nightFrom)
            putInt("night_until", settings.nightUntil)
            putBoolean("motion_wake", settings.motionWake)
            putBoolean("auto_brightness_v2", settings.autoBrightness)
            putString("scene_sleep", settings.sleepScene.encode())
            putString("scene_room", settings.roomScene.encode())
            putString("scene_near", settings.nearScene.encode())
        }
    }

    fun motion(now: Long) {
        motionAt = now
    }
}

/** Zustand der Anzeige für die Wahl der [DisplayScene]. [Awake]: wach, aber die Kamera sieht niemanden (etwa nach Berührung ohne Kamera). */
enum class DisplayPhase { Sleep, Room, Near, Awake }

/**
 * Welche Szene in [phase] zu zeigen ist. Was gerade nicht geht, fällt auf [DisplayScene.LastFace] zurück: Foto ohne Fotos,
 * ein gelöschtes Face und der Startbildschirm im abgedunkelten Zustand.
 */
fun DisplaySettings.sceneFor(phase: DisplayPhase, hasPhotos: Boolean, faceExists: (Long) -> Boolean): DisplayScene {
    val wanted = when (phase) {
        DisplayPhase.Sleep -> sleepScene
        DisplayPhase.Room -> roomScene
        DisplayPhase.Near -> nearScene
        DisplayPhase.Awake -> DisplayScene.LastFace
    }
    return when {
        wanted == DisplayScene.Photo && !hasPhotos -> DisplayScene.LastFace
        wanted == DisplayScene.Apps && phase == DisplayPhase.Sleep -> DisplayScene.LastFace
        wanted is DisplayScene.Face && !faceExists(wanted.id) -> DisplayScene.LastFace
        else -> wanted
    }
}
