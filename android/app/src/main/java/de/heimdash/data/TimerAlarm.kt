package de.heimdash.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.AudioDeviceInfo
import android.media.RingtoneManager
import android.media.AudioTrack
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.VibratorManager
import android.util.Log
import androidx.compose.runtime.snapshotFlow
import de.heimdash.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * Verbindet [Timers] mit Android: Zustand in SharedPreferences, Ablauf pünktlich erkennen, Wecker im System
 * stellen (weckt das Gerät auch im Doze-Modus und startet HeimDash, falls der Prozess beendet wurde),
 * beim Klingeln Ton, Vibration und Bildschirm an.
 */
object TimerAlarm {
    const val ACTION = "de.heimdash.TIMER_ALARM"
    private const val TAG = "TimerAlarm"

    /** Von [MainActivity] gesetzt: Bildschirm einschalten und über der Sperre zeigen, solange es klingelt. */
    var wakeScreen: ((Boolean) -> Unit)? = null

    private var attached: Timers? = null
    private var scope: CoroutineScope? = null
    private var ringer: TimerRinger? = null

    fun attach(context: Context, timers: Timers) {
        detach()
        val app = context.applicationContext
        val prefs = app.getSharedPreferences("timers", Context.MODE_PRIVATE)
        timers.attach(object : TimerStorage {
            override fun load() = prefs.getString("state", null)
            override fun save(data: String) = prefs.edit().putString("state", data).apply()
        })
        attached = timers
        val r = TimerRinger(app).also { ringer = it }
        scope = MainScope().apply {
            // Ablauf unabhängig von Snapshot-Emissionen prüfen, auch bei mehreren gleichen Endzeiten.
            launch {
                while (isActive) {
                    timers.tick()
                    delay(250)
                }
            }
            launch { snapshotFlow { timers.nextEnd() }.distinctUntilChanged().collect { schedule(app, it) } }
            launch {
                snapshotFlow { timers.ringing.isNotEmpty() }.distinctUntilChanged().collect { ringing ->
                    if (ringing) {
                        wake(app)
                        wakeScreen?.invoke(true)
                        r.start()
                    } else {
                        r.stop()
                        wakeScreen?.invoke(false)
                    }
                }
            }
        }
    }

    fun detach(timers: Timers? = null) {
        if (timers != null && timers !== attached) return
        scope?.cancel()
        scope = null
        ringer?.stop()
        ringer = null
        attached = null
    }

    /** Der Systemwecker hat HeimDash geöffnet: sofort prüfen statt auf die nächste Runde zu warten. */
    fun onAlarmIntent(intent: Intent?): Boolean {
        if (intent?.action != ACTION) return false
        attached?.tick()
        return true
    }

    /** Nur den Ton beenden; der Timer bleibt als abgelaufen sichtbar. */
    fun silence() = ringer?.stop()

    private fun schedule(context: Context, at: Instant?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val operation = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).setAction(ACTION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (at == null) {
            alarms.cancel(operation)
            return
        }
        val millis = at.toEpochMilli()
        try {
            if (alarms.canScheduleExactAlarms()) {
                // Als Wecker: weckt auch aus dem Doze-Modus und darf die Activity starten.
                alarms.setAlarmClock(AlarmManager.AlarmClockInfo(millis, operation), operation)
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, operation)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Exakter Wecker nicht erlaubt", e)
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, operation)
        }
    }

    /** Nach Neustart/Update sind AlarmManager-Einträge weg; aus den gespeicherten Endzeiten neu planen. */
    fun restoreSchedule(context: Context) {
        val saved = context.getSharedPreferences("timers", Context.MODE_PRIVATE).getString("state", null).orEmpty()
        schedule(context, nextRestoredAlarm(TimerCodec.decode(saved).first, Instant.now()))
    }

    /** Schaltet einen ausgegangenen Bildschirm kurz ein; danach hält die Activity ihn an. */
    @Suppress("DEPRECATION")
    private fun wake(context: Context) {
        val power = context.getSystemService(PowerManager::class.java)
        if (power.isInteractive) return
        power.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
            "heimdash:timer",
        ).acquire(10_000)
    }
}

/**
 * Alarmton eines abgelaufenen Timers: Weckerlautstärke ([AudioAttributes.USAGE_ALARM]), wiederholt, leise
 * beginnend und ansteigend, dazu Vibration. Musik wird über den Audio-Fokus abgesenkt. Nach [MaxRingMs] ist Ruhe.
 */
class TimerRinger(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .build()
    private val scope = MainScope()
    private var job: Job? = null
    private var track: AudioTrack? = null
    private var fallback: MediaPlayer? = null

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            try {
                // Steht der Wecker ganz leise, hört man den Timer nie: dann auf eine mittlere Stufe.
                val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                if (audio.getStreamVolume(AudioManager.STREAM_ALARM) == 0) {
                    audio.setStreamVolume(AudioManager.STREAM_ALARM, (max * 0.6f).toInt().coerceAtLeast(1), 0)
                }
                audio.requestAudioFocus(focus)
                val samples = AlarmSynth.render()
                val t = AudioTrack.Builder()
                    .setAudioAttributes(attributes)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(AlarmSynth.SampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build(),
                    )
                    .setBufferSizeInBytes(samples.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track = t
                val speaker = tabletSpeaker()
                check(t.setPreferredDevice(speaker)) { "Tablet speaker could not be selected" }
                t.write(samples, 0, samples.size)
                t.setLoopPoints(0, samples.size, -1)
                t.setVolume(AlarmSynth.volumeAt(0))
                t.play()
                runCatching { vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400, 1000), 0), attributes) }
                    .onFailure { Log.w("TimerAlarm", "Timer vibration unavailable", it) }
                val started = System.currentTimeMillis()
                while (isActive) {
                    val elapsed = System.currentTimeMillis() - started
                    if (elapsed >= MaxRingMs) break
                    t.setVolume(AlarmSynth.volumeAt(elapsed))
                    delay(250)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("TimerAlarm", "Generated timer sound failed; using system alarm", error)
                release()
                runCatching {
                    audio.requestAudioFocus(focus)
                    val player = MediaPlayer().also { fallback = it }
                    player.setAudioAttributes(attributes)
                    player.setDataSource(context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
                    check(player.setPreferredDevice(tabletSpeaker())) { "Tablet speaker could not be selected" }
                    player.isLooping = true
                    player.prepare()
                    player.start()
                }.onFailure { Log.w("TimerAlarm", "Local fallback alarm unavailable", it) }
                delay(MaxRingMs)
            } finally {
                release()
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        release()
    }

    private fun tabletSpeaker(): AudioDeviceInfo = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        ?: error("No built-in tablet speaker available")

    private fun release() {
        track?.let {
            runCatching { it.stop() }
            it.release()
        }
        track = null
        fallback?.let { runCatching { it.stop() }; it.release() }
        fallback = null
        runCatching { vibrator.cancel() }
        audio.abandonAudioFocusRequest(focus)
    }

    companion object {
        const val MaxRingMs = 120_000L
    }
}

/** Der Alarmton als 16-Bit-Mono-PCM: vier helle Doppelpieptöne, dann Pause. Ohne Android, damit testbar. */
object AlarmSynth {
    const val SampleRate = 44_100
    private const val BeepMs = 90
    private const val GapMs = 60
    private const val PauseMs = 700

    fun render(): ShortArray {
        val beep = SampleRate * BeepMs / 1000
        val gap = SampleRate * GapMs / 1000
        val group = 4 * (beep + gap)
        val total = group + SampleRate * PauseMs / 1000
        val out = ShortArray(total)
        for (n in 0 until 4) {
            val start = n * (beep + gap)
            val freq = if (n % 2 == 0) 2093.0 else 1760.0
            for (i in 0 until beep) {
                val t = i.toDouble() / SampleRate
                // Weicher Ein- und Ausschwung gegen Knacken.
                val env = min(1.0, i / (SampleRate * 0.004)) * min(1.0, (beep - i) / (SampleRate * 0.006)) * exp(-t * 6)
                val v = sin(2 * PI * freq * t) + 0.2 * sin(2 * PI * freq * 2 * t)
                out[start + i] = (v / 1.2 * env * 0.9 * Short.MAX_VALUE).toInt().toShort()
            }
        }
        return out
    }

    /** Lautstärke nach [elapsedMs]: leise beginnen, in 20 Sekunden auf voll. */
    fun volumeAt(elapsedMs: Long): Float = (0.15f + 0.85f * elapsedMs / 20_000f).coerceIn(0.15f, 1f)
}

/** Überfälliges innerhalb der Nachklingelzeit sofort, sonst den nächsten zukünftigen Ablauf planen. */
internal fun nextRestoredAlarm(entries: List<TimerEntry>, now: Instant): Instant? = entries.mapNotNull { entry ->
    when {
        entry.phase == TimerPhase.Paused -> null
        entry.endsAt > now -> entry.endsAt
        java.time.Duration.between(entry.endsAt, now) <= Timers.MissedLimit -> now.plusSeconds(1)
        else -> null
    }
}.minOrNull()

class TimerRestoreReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)) TimerAlarm.restoreSchedule(context)
    }
}
