package de.heimdash.data

import android.app.*
import android.Manifest
import android.content.pm.PackageManager
import android.content.Context
import android.content.Intent
import android.media.*
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import de.heimdash.MainActivity
import de.heimdash.R
import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.UUID

/** Audio sink for authenticated HA commands. Receives no Google credentials and stores no stream URLs. */
object TabletAudio {
    private lateinit var context: Context
    private lateinit var prefs: android.content.SharedPreferences
    lateinit var id: String
        private set
    var enabled by mutableStateOf(false)
        internal set
    var connected by mutableStateOf(false)
        internal set
    var error by mutableStateOf<String?>(null)
        internal set
    internal var service: TabletAudioService? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var reportJob: Job? = null
    private var retryJob: Job? = null
    private const val REPORT_FAILED = "Zustand konnte nicht an Home Assistant gemeldet werden. Neuer Versuch läuft."

    fun init(context: Context) {
        if (this::context.isInitialized) return
        this.context = context.applicationContext
        prefs = context.getSharedPreferences("tablet_audio", Context.MODE_PRIVATE)
        id = prefs.getString("id", null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("id", it).apply() }
    }
    fun start() {
        if (!HomeAssistant.configured) { error = "Verbinde zuerst Home Assistant in den Einstellungen."; return }
        runCatching { ContextCompat.startForegroundService(context, Intent(context, TabletAudioService::class.java)) }
            .onSuccess { prefs.edit().putBoolean("enabled", true).apply() }
            .onFailure { error = "Tablet-Wiedergabe konnte nicht gestartet werden." }
    }
    fun restore() { if (prefs.getBoolean("enabled", false) && !enabled && HomeAssistant.configured) start() }
    fun stop() {
        if (!this::context.isInitialized) return
        prefs.edit().putBoolean("enabled", false).apply()
        context.stopService(Intent(context, TabletAudioService::class.java))
        HomeAssistant.retainMusicReceiver(false)
        connected = false
    }
    internal fun connectionError() {
        connected = false
        error = "Tablet nicht verbunden. HeimDash Tablet Player in Home Assistant installieren und mit dieser Tablet-ID einrichten."
        // Später erneut abonnieren, etwa wenn HA die alte Verbindung erst noch abbauen musste oder die Integration
        // inzwischen eingerichtet ist. Ohne diesen Versuch bliebe der Player bis zum nächsten Neustart tot.
        if (retryJob?.isActive == true) return
        retryJob = scope.launch {
            delay(30_000)
            if (enabled && !connected) HomeAssistant.retainMusicReceiver(true)
        }
    }
    internal fun connectionLost() {
        connected = false
        service?.stopAudio()
    }
    internal fun handle(command: JSONObject) {
        if (enabled) service?.handle(command)
    }
    internal fun report() {
        if (!connected) return
        val data = service?.snapshot() ?: return
        reportJob?.cancel()
        reportJob = scope.launch {
            try {
                HomeAssistant.musicRequest(data.put("type", "heimdash_player/state").put("tablet_id", id))
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                // Ein einzelner Fehlschlag (kurzer Aussetzer) trennt nicht: das Abo bleibt, es wird erneut gemeldet.
                // Bricht die Verbindung wirklich ab, setzt HomeAssistant über connectionLost() zurück.
                error = REPORT_FAILED
                delay(5_000)
                if (connected) { if (error == REPORT_FAILED) error = null; report() }
            }
        }
    }
}

class TabletAudioService : Service() {
    private var player: MediaPlayer? = null
    private lateinit var session: MediaSession
    private lateinit var audio: AudioManager
    private lateinit var focus: AudioFocusRequest
    private var prepared = false
    private var state = "idle"
    private var title = "HeimDash"
    private var volume = 1f
    private var failed = false
    private var playWhenReady = true
    private var resumeAfterFocus = false
    private val handler = Handler(Looper.getMainLooper())
    // Nur während der Wiedergabe regelmäßig melden; im Leerlauf/Pause genügt die Meldung bei jeder Änderung (publish).
    private var ticking = false
    private val tick = object : Runnable {
        override fun run() {
            if (state != "playing") { ticking = false; return }
            TabletAudio.report(); handler.postDelayed(this, 5000)
        }
    }
    private fun updateTick() {
        if (state == "playing" && !ticking) { ticking = true; handler.postDelayed(tick, 5000) }
        else if (state != "playing" && ticking) { ticking = false; handler.removeCallbacks(tick) }
    }
    override fun onCreate() {
        super.onCreate()
        HomeAssistant.init(this)
        audio = getSystemService(AudioManager::class.java)
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setOnAudioFocusChangeListener({ change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_GAIN -> { if (resumeAfterFocus) play(); resumeAfterFocus = false; player?.setVolume(volume, volume) }
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> player?.setVolume(volume * 0.2f, volume * 0.2f)
                    else -> { resumeAfterFocus = change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT && state == "playing"; pause() }
                }
            }, handler).build()
        session = MediaSession(this, "HeimDash Tablet Audio").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = play()
                override fun onPause() = pause()
                override fun onStop() = stopAudio()
                override fun onSeekTo(pos: Long) = seek(pos)
            })
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Tablet-Wiedergabe", NotificationManager.IMPORTANCE_LOW))
        startForeground(NOTIFICATION, notification())
        TabletAudio.service = this
        TabletAudio.enabled = true
        TabletAudio.error = null
        HomeAssistant.retainMusicReceiver(true)
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Explicit retry also covers pairing the HA integration after the first connection attempt.
        if (intent?.action == "stop") { TabletAudio.stop(); return START_NOT_STICKY }
        HomeAssistant.retainMusicReceiver(true)
        return START_NOT_STICKY
    }
    override fun onBind(intent: Intent?) = null
    internal fun handle(command: JSONObject) {
        runCatching {
            when (command.optString("action")) {
                "play_media" -> load(command.getString("url"), command.optString("title"))
                "play" -> play()
                "pause" -> pause()
                "stop" -> stopAudio()
                "seek" -> seek((command.getDouble("position") * 1000).toLong())
                "volume" -> { volume = command.getDouble("volume").toFloat().coerceIn(0f, 1f); player?.setVolume(volume, volume); publish() }
            }
        }.onFailure { playbackError() }
    }
    private fun load(url: String, name: String) {
        val uri = Uri.parse(url)
        require(uri.scheme in listOf("http", "https") && !uri.host.isNullOrBlank() && uri.userInfo == null)
        releasePlayer()
        failed = false
        title = name.ifBlank { HaMusic.selected?.title ?: "HeimDash" }
        state = "buffering"
        playWhenReady = true
        val next = MediaPlayer()
        player = next
        next.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
        next.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
        next.setVolume(volume, volume)
        next.setOnPreparedListener {
            if (player !== it) return@setOnPreparedListener
            prepared = true
            if (playWhenReady) play() else { state = "paused"; publish() }
        }
        next.setOnCompletionListener { if (player === it) { state = "idle"; audio.abandonAudioFocusRequest(focus); publish() } }
        next.setOnErrorListener { mp, _, _ -> if (player === mp) playbackError(); true }
        next.setDataSource(this, uri)
        next.prepareAsync()
        session.isActive = true
        publish()
    }
    private fun play() {
        playWhenReady = true
        if (!prepared) return
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            state = "paused"; TabletAudio.error = "Ein anderer Player verwendet gerade den Ton."; publish(); return
        }
        player?.start()
        state = "playing"
        publish()
    }
    private fun pause() {
        playWhenReady = false
        if (prepared && state == "playing") player?.pause()
        if (player != null) state = if (prepared) "paused" else "buffering"
        publish()
    }
    private fun seek(ms: Long) {
        if (prepared) player?.let { it.seekTo(ms.coerceIn(0, it.duration.toLong()), MediaPlayer.SEEK_CLOSEST) }
        publish()
    }
    internal fun stopAudio() {
        releasePlayer()
        state = "idle"
        if (::audio.isInitialized) audio.abandonAudioFocusRequest(focus)
        if (::session.isInitialized) publish()
    }
    private fun releasePlayer() { player?.release(); player = null; prepared = false }
    private fun playbackError() {
        failed = true
        TabletAudio.error = "Audiostream konnte nicht abgespielt werden. Bitte einen Titel erneut starten."
        stopAudio()
    }
    internal fun snapshot(): JSONObject = JSONObject().put("state", state).put("position", if (prepared) (player?.currentPosition ?: 0) / 1000.0 else 0.0)
        .put("duration", if (prepared) (player?.duration ?: 0).coerceAtLeast(0) / 1000.0 else 0.0)
        .put("volume", volume.toDouble()).put("title", title).put("error", failed)
    private fun publish() {
        val data = snapshot()
        val status = when (state) { "playing" -> PlaybackState.STATE_PLAYING; "paused" -> PlaybackState.STATE_PAUSED; "buffering" -> PlaybackState.STATE_BUFFERING; else -> PlaybackState.STATE_STOPPED }
        session.setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or PlaybackState.ACTION_SEEK_TO)
            .setState(status, (data.getDouble("position") * 1000).toLong(), if (state == "playing") 1f else 0f).build())
        session.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).putLong(MediaMetadata.METADATA_KEY_DURATION, (data.getDouble("duration") * 1000).toLong()).build())
        if (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification())
        }
        updateTick()
        TabletAudio.report()
    }
    private fun notification(): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getService(this, 1, Intent(this, TabletAudioService::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_music_note).setContentTitle(if (state == "idle") "HeimDash Tablet-Wiedergabe" else title)
            .setContentText(if (state == "idle") "Bereit für Musik aus Home Assistant" else "Wiedergabe auf diesem Tablet")
            .setContentIntent(open).setOngoing(true).addAction(Notification.Action.Builder(null, "Beenden", stop).build()).build()
    }
    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        ticking = false
        TabletAudio.connected = false
        TabletAudio.enabled = false
        TabletAudio.service = null
        HomeAssistant.retainMusicReceiver(false)
        releasePlayer()
        audio.abandonAudioFocusRequest(focus)
        session.release()
        super.onDestroy()
    }
    private companion object { const val CHANNEL = "tablet_audio"; const val NOTIFICATION = 2001 }
}
