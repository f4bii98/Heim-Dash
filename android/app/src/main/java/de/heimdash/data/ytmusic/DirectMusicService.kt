package de.heimdash.data.ytmusic

import de.heimdash.ui.AppText
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaSession
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSessionService
import de.heimdash.MainActivity
import de.heimdash.R
import kotlinx.coroutines.*

/** Audio belongs to HeimDash. Navigating away from the music screen does not release the player. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
class DirectMusicService : MediaSessionService() {
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaSession
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var resolve: Job? = null
    private var revision = 0
    private var retryUsed = false
    private var playWhenResolved = true

    override fun onCreate() {
        super.onCreate()
        DirectMusic.init(this)
        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this).setNotificationId(NOTIFICATION).setChannelId(CHANNEL).build())
        player = ExoPlayer.Builder(this).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build()
            setHandleAudioBecomingNoisy(true)
            setWakeMode(C.WAKE_MODE_NETWORK)
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) { DirectMusic.playing = isPlaying }
                override fun onPlaybackStateChanged(playbackState: Int) {
                    DirectMusic.loading = playbackState == Player.STATE_BUFFERING || resolve?.isActive == true
                    if (playbackState == Player.STATE_ENDED) DirectMusic.next(automatic = true)
                }
                override fun onPlayerError(error: PlaybackException) {
                    // Resolve a fresh URL once when an expiring or rejected stream fails.
                    if (!retryUsed && error.errorCode in setOf(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)) {
                        retryUsed = true
                        loadCurrent(retry = true, resumeAt = player.currentPosition)
                    } else fail()
                }
            })
        }
        val controls = object : ForwardingPlayer(player) {
            override fun seekToNextMediaItem() = DirectMusic.next()
            override fun seekToNext() = DirectMusic.next()
            override fun seekToPreviousMediaItem() = DirectMusic.previous()
            override fun seekToPrevious() = DirectMusic.previous()
            override fun hasNextMediaItem() = DirectMusic.hasNext
            override fun hasPreviousMediaItem() = DirectMusic.index > 0
            override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon()
                .add(Player.COMMAND_SEEK_TO_NEXT).add(Player.COMMAND_SEEK_TO_PREVIOUS)
                .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM).add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM).build()
        }
        val open = PendingIntent.getActivity(this, 41, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this, controls).setSessionActivity(open).build()
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "YouTube Music", NotificationManager.IMPORTANCE_LOW))
        // Meet the startForegroundService deadline while YouTube resolves the first stream.
        startForeground(NOTIFICATION, Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_music_note)
            .setContentTitle("YouTube Music").setContentText(AppText.get(R.string.music_notif_loading)).setContentIntent(open).build())
        DirectMusic.service = this
        scope.launch {
            while (isActive) {
                DirectMusic.position = player.currentPosition.coerceAtLeast(0)
                DirectMusic.duration = player.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0) ?: 0
                delay(500)
            }
        }
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        loadCurrent()
        return START_NOT_STICKY
    }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        if (controllerInfo.isTrusted || controllerInfo.packageName == packageName) session else null

    internal fun loadCurrent(retry: Boolean = false, resumeAt: Long = 0) {
        val entry = DirectMusic.current ?: return
        val client = DirectMusic.client
        val expected = ++revision
        resolve?.cancel()
        player.stop()
        player.clearMediaItems()
        if (!retry) { retryUsed = false; playWhenResolved = true }
        DirectMusic.loading = true
        DirectMusic.error = null
        resolve = scope.launch {
            try {
                val stream = withTimeout(60_000) { client.stream(entry.id) }
                ensureActive()
                if (revision != expected || client !== DirectMusic.client) return@launch
                val uri = Uri.parse(stream.audioUrl)
                require(YouTubeSafety.isMediaUrl(stream.audioUrl))
                check(stream.sabrBootstrap == null && !stream.requireBoundedRange)
                val headers = stream.headers.filterKeys { it.lowercase() in setOf("user-agent", "accept", "accept-language", "origin", "referer") }
                val data = DefaultHttpDataSource.Factory().setDefaultRequestProperties(headers).setConnectTimeoutMs(15_000).setReadTimeoutMs(20_000)
                val item = MediaItem.Builder().setUri(uri).setMediaId(entry.id).setMediaMetadata(MediaMetadata.Builder()
                    .setTitle(entry.title).setArtist(entry.subtitle).setArtworkUri(entry.artwork?.let(Uri::parse)).build()).build()
                val source = if (stream.mimeType?.contains("mpegurl", ignoreCase = true) == true || uri.path?.contains(".m3u8") == true)
                    HlsMediaSource.Factory(data).createMediaSource(item) else ProgressiveMediaSource.Factory(data).createMediaSource(item)
                player.setMediaSource(source)
                player.seekTo(resumeAt)
                player.prepare()
                player.playWhenReady = playWhenResolved
            } catch (e: TimeoutCancellationException) { if (revision == expected) fail() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (revision == expected) fail() }
            finally { if (revision == expected) { resolve = null; DirectMusic.loading = player.playbackState == Player.STATE_BUFFERING } }
        }
    }
    internal fun pausePlayback() { playWhenResolved = false; player.pause() }
    internal fun resumePlayback() { playWhenResolved = true; player.play() }
    internal fun seek(ms: Long) = player.seekTo(ms)
    internal fun stopPlayback() { revision++; resolve?.cancel(); resolve = null; player.stop(); player.clearMediaItems(); DirectMusic.loading = false }
    private fun fail() {
        player.stop()
        DirectMusic.loading = false
        DirectMusic.error = AppText.get(R.string.music_err_track_failed)
        // No orphan foreground notification after failed initial extraction.
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
    override fun onDestroy() {
        scope.cancel()
        player.release()
        session.release()
        DirectMusic.service = null
        DirectMusic.playing = false; DirectMusic.loading = false
        super.onDestroy()
    }
    private companion object { const val CHANNEL = "direct_youtube_music"; const val NOTIFICATION = 2041 }
}
