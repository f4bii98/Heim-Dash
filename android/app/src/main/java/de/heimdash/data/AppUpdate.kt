package de.heimdash.data

import de.heimdash.tr
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import de.heimdash.BuildConfig
import de.heimdash.MainActivity
import de.heimdash.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

data class Release(val version: String, val notes: String, val apkUrl: String)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val progress: Float) : UpdateState
    data object Installing : UpdateState
    data class Failed(val message: String) : UpdateState
}

/**
 * Updates direkt aus den GitHub-Releases: HeimDash fragt das neueste Release ab, lädt die APK
 * und übergibt sie dem Android-Installer. Releases entstehen nur über einen Git-Tag (.github/workflows/release.yml).
 */
object AppUpdate {
    private const val TAG = "AppUpdate"
    private const val LATEST = "https://api.github.com/repos/f4bii98/Heim-Dash/releases/latest"
    private const val CHANNEL = "updates"
    private const val NOTIFICATION_ID = 4711
    private const val CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L

    var state by mutableStateOf<UpdateState>(UpdateState.Idle)
        private set
    /** Zählt Tipps auf die Update-Benachrichtigung; die Oberfläche öffnet dann die Einstellungen. */
    var openRequests by mutableIntStateOf(0)
    val currentVersion: String = BuildConfig.VERSION_NAME

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http = OkHttpClient()
    private lateinit var app: Context
    private var notifiedVersion: String? = null

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        app.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, tr(R.string.upd_channel), NotificationManager.IMPORTANCE_DEFAULT))
        // Ein Wandtablet läuft wochenlang durch, daher regelmäßig im Hintergrund nachsehen.
        scope.launch {
            while (true) {
                check(quiet = true)
                delay(CHECK_INTERVAL_MS)
            }
        }
    }

    fun check(quiet: Boolean = false) {
        if (state is UpdateState.Downloading || state is UpdateState.Installing) return
        scope.launch {
            if (!quiet) state = UpdateState.Checking
            try {
                val release = fetchLatest()
                state = if (release != null && isNewer(release.version, currentVersion)) {
                    notify(release)
                    UpdateState.Available(release)
                } else UpdateState.UpToDate
            } catch (e: Exception) {
                Log.w(TAG, "Update-Prüfung fehlgeschlagen", e)
                if (!quiet) state = UpdateState.Failed(tr(R.string.upd_no_github))
            }
        }
    }

    /** Darf HeimDash Apps installieren? Android fragt das beim ersten Update einmalig ab. */
    fun canInstall(): Boolean = app.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(context: Context) {
        context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}")))
    }

    fun install(release: Release) {
        if (state is UpdateState.Downloading || state is UpdateState.Installing) return
        scope.launch {
            var sessionId = -1
            var committed = false
            try {
                state = UpdateState.Downloading(release, 0f)
                val installer = app.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(app.packageName)
                    // Hat HeimDash sich schon einmal selbst aktualisiert, geht es ohne Rückfrage.
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                sessionId = installer.createSession(params)
                installer.openSession(sessionId).use { session ->
                    http.newCall(Request.Builder().url(release.apkUrl).build()).execute().use { response ->
                        check(response.isSuccessful) { "HTTP ${response.code}" }
                        val body = response.body
                        val total = body.contentLength().takeIf { it > 0 }
                        session.openWrite("HeimDash.apk", 0, total ?: -1).use { out ->
                            body.byteStream().use { input ->
                                val buffer = ByteArray(64 * 1024)
                                var written = 0L
                                while (true) {
                                    val n = input.read(buffer)
                                    if (n < 0) break
                                    out.write(buffer, 0, n)
                                    written += n
                                    if (total != null) state = UpdateState.Downloading(release, written.toFloat() / total)
                                }
                            }
                            session.fsync(out)
                        }
                    }
                    state = UpdateState.Installing
                    val callback = PendingIntent.getBroadcast(
                        app, sessionId, Intent(app, InstallResultReceiver::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                    )
                    session.commit(callback.intentSender)
                    committed = true
                }
            } catch (e: Exception) {
                Log.w(TAG, "Update fehlgeschlagen", e)
                // Halb geschriebene Sitzung verwerfen, sonst bleibt die angefangene APK im Speicher liegen.
                if (sessionId != -1 && !committed) runCatching { app.packageManager.packageInstaller.abandonSession(sessionId) }
                state = UpdateState.Failed(tr(R.string.upd_download_failed))
            }
        }
    }

    internal fun onInstallResult(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let(context::startActivity)
            }
            // Bei Erfolg beendet Android HeimDash und startet die neue Version.
            PackageInstaller.STATUS_SUCCESS -> Unit
            else -> {
                Log.w(TAG, "Installation: $status ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                state = if (status == PackageInstaller.STATUS_FAILURE_ABORTED) UpdateState.Idle.also { check(quiet = true) }
                else UpdateState.Failed(
                    if (status == PackageInstaller.STATUS_FAILURE_CONFLICT) tr(R.string.upd_signature_mismatch)
                    else tr(R.string.upd_install_failed),
                )
            }
        }
    }

    private fun fetchLatest(): Release? {
        val request = Request.Builder().url(LATEST).header("Accept", "application/vnd.github+json").build()
        http.newCall(request).execute().use { response ->
            if (response.code == 404) return null // noch kein Release
            check(response.isSuccessful) { "HTTP ${response.code}" }
            val json = JSONObject(response.body.string())
            val assets = json.getJSONArray("assets")
            val apk = (0 until assets.length()).map(assets::getJSONObject).firstOrNull { it.getString("name").endsWith(".apk") } ?: return null
            return Release(
                version = json.getString("tag_name").removePrefix("v"),
                notes = json.optString("body"),
                apkUrl = apk.getString("browser_download_url"),
            )
        }
    }

    private fun notify(release: Release) {
        if (notifiedVersion == release.version) return
        if (app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        notifiedVersion = release.version
        val open = PendingIntent.getActivity(
            app, 0, Intent(app, MainActivity::class.java).putExtra(EXTRA_OPEN_UPDATE, true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_home)
            .setContentTitle(tr(R.string.upd_notif_title, release.version))
            .setContentText(tr(R.string.upd_notif_text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        app.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    const val EXTRA_OPEN_UPDATE = "de.heimdash.OPEN_UPDATE"

    internal fun isNewer(candidate: String, current: String): Boolean {
        fun parts(v: String) = v.split(".").map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = AppUpdate.onInstallResult(context, intent)
}
