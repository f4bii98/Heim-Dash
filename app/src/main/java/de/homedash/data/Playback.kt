package de.homedash.data

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.app.NotificationManagerCompat

/** Musik-Apps, die das Widget direkt öffnen kann. Alle melden ihre Wiedergabe über eine MediaSession. */
enum class MusicApp(val label: String, val packageName: String) {
    YouTubeMusic("YouTube Music", "com.google.android.apps.youtube.music"),
    Spotify("Spotify", "com.spotify.music"),
    AppleMusic("Apple Music", "com.apple.android.music"),
}

data class PlaybackInfo(
    val title: String,
    val artist: String,
    val art: ImageBitmap?,
    val playing: Boolean,
    val app: String,
)

/**
 * Nur nötig, damit Android uns die MediaSessions anderer Apps zeigt
 * (Zugriff „Benachrichtigungen lesen“). Benachrichtigungen selbst werden ignoriert.
 */
class MediaListener : NotificationListenerService()

/**
 * Liest und steuert, was auf dem Tablet läuft – egal ob YouTube Music, Spotify oder Apple Music.
 * Der Ton geht dorthin, wo Android ihn hinschickt: Tablet-Lautsprecher oder ein per Bluetooth
 * gekoppelter Lautsprecher wie ein Echo. Cast oder Spotify Connect wird als „Streaming“ angezeigt.
 */
class Playback(private val context: Context) {
    var hasAccess by mutableStateOf(false)
        private set
    var current by mutableStateOf<PlaybackInfo?>(null)
        private set
    var output by mutableStateOf("Tablet")
        private set

    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val listener = ComponentName(context, MediaListener::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var controller: MediaController? = null

    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { pick(it.orEmpty()) }
    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = refresh()
        override fun onMetadataChanged(metadata: MediaMetadata?) = refresh()
        override fun onSessionDestroyed() = pick(activeSessions())
    }
    private val devicesChanged = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = refresh()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = refresh()
    }

    fun start() {
        hasAccess = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
        audio.registerAudioDeviceCallback(devicesChanged, handler)
        if (hasAccess) {
            sessions.addOnActiveSessionsChangedListener(sessionsChanged, listener, handler)
            pick(activeSessions())
        } else {
            refresh()
        }
    }

    fun stop() {
        audio.unregisterAudioDeviceCallback(devicesChanged)
        if (hasAccess) sessions.removeOnActiveSessionsChangedListener(sessionsChanged)
        controller?.unregisterCallback(controllerCallback)
        controller = null
    }

    fun toggle() {
        val c = controller ?: return
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause() else c.transportControls.play()
    }

    fun next() = controller?.transportControls?.skipToNext()

    fun previous() = controller?.transportControls?.skipToPrevious()

    fun isInstalled(app: MusicApp) = context.packageManager.getLaunchIntentForPackage(app.packageName) != null

    /** Öffnet die App, die zuletzt gespielt hat, sonst die erste installierte. */
    fun openPlayer() {
        val pkg = controller?.packageName ?: MusicApp.entries.firstOrNull(::isInstalled)?.packageName ?: MusicApp.YouTubeMusic.packageName
        launch(pkg)
    }

    fun open(app: MusicApp) = launch(app.packageName)

    /** Systemseite, auf der man Home-Dash den Zugriff auf laufende Wiedergaben erlaubt. */
    fun requestAccess() = startActivity(
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, listener.flattenToString()),
    )

    /** Bluetooth-Einstellungen, um z. B. einen Echo zu koppeln („Alexa, koppeln“). */
    fun openBluetooth() = startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))

    private fun launch(pkg: String) {
        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
            ?: Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
        startActivity(intent)
    }

    private fun startActivity(intent: Intent) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
        }
    }

    private fun activeSessions(): List<MediaController> =
        try {
            sessions.getActiveSessions(listener)
        } catch (_: SecurityException) {
            emptyList()
        }

    /** Bevorzugt die Session, die gerade spielt; sonst die zuletzt aktive. */
    private fun pick(list: List<MediaController>) {
        val next = list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list.firstOrNull()
        if (next?.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(controllerCallback)
            controller = next
            next?.registerCallback(controllerCallback, handler)
        }
        refresh()
    }

    private fun refresh() {
        val c = controller
        output = when {
            c?.playbackInfo?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE -> "Streaming"
            else -> audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
                ?.productName?.toString() ?: "Tablet"
        }
        val meta = c?.metadata
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: meta?.description?.title?.toString()
        current = if (c == null || meta == null || title == null) null else PlaybackInfo(
            title = title,
            artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: meta.description?.subtitle?.toString().orEmpty(),
            art = (meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART))?.asImageBitmap(),
            playing = c.playbackState?.state == PlaybackState.STATE_PLAYING,
            app = appLabel(c.packageName),
        )
    }

    private fun appLabel(pkg: String) =
        MusicApp.entries.firstOrNull { it.packageName == pkg }?.label
            ?: runCatching { context.packageManager.run { getApplicationLabel(getApplicationInfo(pkg, 0)).toString() } }.getOrDefault(pkg)
}
