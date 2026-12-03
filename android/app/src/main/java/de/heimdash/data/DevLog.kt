package de.heimdash.data

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import de.heimdash.BuildConfig
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Logs für die Entwicklung: Liest das eigene Logcat (Android erlaubt einer App ihre eigenen Zeilen) dauerhaft mit,
 * schreibt es rotierend nach `filesDir/logs/` und hält Abstürze als eigene Datei fest. Auf Wunsch stellt ein kleiner
 * HTTP-Server im Heimnetz alles bereit, damit man die Logs ohne Kabel vom Mac aus lesen kann (`scripts/tablet-logs.sh`):
 *
 * - `/logs?lines=N` – die letzten N Zeilen (Standard 2000), `/logs/all` alles inklusive der älteren Dateien
 * - `/stream` – live mitlesen (`curl -N`)
 * - `/crashes` – alle festgehaltenen Abstürze
 * - `/info` – Version, Gerät und die wichtigsten Einstellungen als JSON
 * - `/clear` – Logs und Abstürze löschen (nur per POST)
 *
 * Jede Anfrage aus dem WLAN braucht den Schlüssel `k=…` (wie bei der Tablet-Kamera); [address] enthält ihn, damit die
 * in den Einstellungen angezeigte Adresse direkt funktioniert. Nur Anfragen über Loopback (`adb forward`) gehen ohne.
 *
 * In Debug-Builds ist der Server von Anfang an an, in Release-Builds nur nach Einschalten unter System → Entwicklung.
 * Ins Netz geht nichts von selbst: Der Server antwortet nur, wenn jemand im selben WLAN fragt.
 */
object DevLog {
    private const val Tag = "DevLog"
    const val Port = 8765
    private const val ServiceType = "_heimdash._tcp."
    private const val MaxFileBytes = 4L * 1024 * 1024
    private const val KeptFiles = 3
    private const val RecentLines = 400
    private const val KeptCrashes = 20

    private lateinit var app: Context
    private lateinit var dir: File
    private val current get() = File(dir, "heimdash.log")
    private fun rotated(i: Int) = File(dir, "heimdash.$i.log")

    /** Server läuft und ist unter [address] erreichbar. */
    var serving by mutableStateOf(false)
        private set

    /** z. B. „192.168.1.42:8765/?k=…“ (mit Schlüssel), solange der Server läuft und das Tablet im WLAN ist. */
    var address by mutableStateOf<String?>(null)
        private set

    /** Schlüssel für den Log-Server; liegt in den Einstellungen von HeimDash, bleibt über Neustarts gleich. */
    var token = ""
        private set

    /** Schalter in den Einstellungen; in Debug-Builds standardmäßig an. */
    var shareEnabled by mutableStateOf(false)
        private set

    private val recent = ArrayDeque<String>()
    private val listeners = CopyOnWriteArrayList<LinkedBlockingQueue<String>>()
    private var collector: Thread? = null
    @Volatile private var server: ServerSocket? = null
    private var nsd: NsdManager.RegistrationListener? = null
    private val clients = Executors.newCachedThreadPool { Thread(it, "HeimDash-LogClient").apply { isDaemon = true } }
    private val writeLock = Any()

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        dir = File(app.filesDir, "logs").apply { mkdirs() }
        token = prefs().getString(KeyToken, null) ?: newToken().also { t -> prefs().edit { putString(KeyToken, t) } }
        installCrashHandler()
        pruneCrashes()
        startCollector()
        shareEnabled = prefs().getBoolean(KeyShare, BuildConfig.DEBUG)
        if (shareEnabled) startServer()
    }

    fun setShare(on: Boolean) {
        shareEnabled = on
        prefs().edit { putBoolean(KeyShare, on) }
        if (on) startServer() else stopServer()
    }

    /** Löscht alle Logs und Abstürze. */
    fun clear() {
        synchronized(writeLock) {
            dir.listFiles()?.forEach { it.delete() }
            synchronized(recent) { recent.clear() }
        }
        Log.i(Tag, "Logs gelöscht")
    }

    /** Größe aller gespeicherten Logs, für die Einstellungen. */
    fun storedBytes(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0L

    fun crashCount(): Int = crashFiles().size

    private fun prefs() = app.getSharedPreferences("devlog", Context.MODE_PRIVATE)
    private const val KeyShare = "share"
    private const val KeyToken = "token"

    private fun newToken(): String {
        val alphabet = "abcdefghijkmnpqrstuvwxyz23456789"
        val random = java.security.SecureRandom()
        return (1..20).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
    }

    /** Hält höchstens [KeptCrashes] Absturzberichte, die ältesten gehen zuerst. */
    private fun pruneCrashes() {
        runCatching { crashFiles().dropLast(KeptCrashes).forEach { it.delete() } }
    }

    private fun shareAddress(): String? = localAddress()?.let { "$it:$Port/?k=$token" }

    // ------------------------------------------------------------------ Mitschreiben

    private fun startCollector() {
        if (collector?.isAlive == true) return
        collector = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            append("──── HeimDash ${BuildConfig.VERSION_NAME} (${if (BuildConfig.DEBUG) "debug" else "release"}) gestartet · " +
                "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} · ${now()} ────")
            while (true) {
                try {
                    // Nur dieser Prozess, mit Zeitstempel und Thread. Ohne -d läuft es weiter, solange die App lebt.
                    val logcat = ProcessBuilder("logcat", "-v", "threadtime", "--pid=${Process.myPid()}", "-T", "1")
                        .redirectErrorStream(true).start()
                    BufferedReader(InputStreamReader(logcat.inputStream), 16 * 1024).use { reader ->
                        while (true) append(reader.readLine() ?: break)
                    }
                    logcat.waitFor()
                } catch (e: Exception) {
                    append("DevLog: logcat nicht lesbar: ${e.message}")
                }
                // Endet logcat (etwa nach Löschen des Puffers), kurz warten und neu starten.
                SystemClock.sleep(2_000)
            }
        }, "HeimDash-Logcat").apply {
            isDaemon = true
            start()
        }
    }

    private fun append(line: String) {
        synchronized(writeLock) {
            try {
                val file = current
                if (file.length() > MaxFileBytes) rotate()
                file.appendText(line + "\n")
            } catch (_: Exception) {
            }
        }
        synchronized(recent) {
            recent.addLast(line)
            while (recent.size > RecentLines) recent.removeFirst()
        }
        listeners.forEach { it.offer(line) }
    }

    private fun rotate() {
        rotated(KeptFiles - 1).delete()
        for (i in KeptFiles - 2 downTo 1) rotated(i).takeIf { it.exists() }?.renameTo(rotated(i + 1))
        current.renameTo(rotated(1))
    }

    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                val text = "Absturz ${now()} im Thread ${thread.name}\n" +
                    "HeimDash ${BuildConfig.VERSION_NAME} · ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}\n\n$trace"
                File(dir, "crash-${System.currentTimeMillis()}.txt").writeText(text)
                pruneCrashes()
                append("!!!! ABSTURZ: $error (siehe /crashes)")
            } catch (_: Exception) {
            }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun crashFiles() = dir.listFiles { f -> f.name.startsWith("crash-") }?.sortedBy { it.name }.orEmpty()

    private fun now() = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))

    // ------------------------------------------------------------------ Server im WLAN

    private fun startServer() {
        if (server != null) return
        Thread({
            var own: ServerSocket? = null
            try {
                val socket = ServerSocket(Port)
                own = socket
                synchronized(this) {
                    // Schnell aus und wieder an: Ist der Server inzwischen nicht mehr gewollt, gleich wieder schließen.
                    if (!shareEnabled) { socket.close(); return@Thread }
                    server = socket
                }
                address = shareAddress()
                serving = true
                register()
                Log.i(Tag, "Logs im WLAN unter http://${localAddress() ?: "<tablet>"}:$Port/ (mit Schlüssel)")
                while (!socket.isClosed) {
                    val client = try { socket.accept() } catch (_: Exception) { break }
                    clients.execute { serve(client) }
                }
            } catch (e: Exception) {
                Log.w(Tag, "Log-Server ließ sich nicht starten", e)
            } finally {
                // Nur den eigenen Server austragen; sonst verlöre ein inzwischen neu gestarteter seine Referenz und
                // ließe sich nicht mehr schließen.
                synchronized(this) {
                    if (server === own) { server = null; serving = false }
                }
            }
        }, "HeimDash-LogServer").apply {
            isDaemon = true
            start()
        }
    }

    private fun stopServer() {
        unregister()
        synchronized(this) {
            runCatching { server?.close() }
            server = null
        }
        serving = false
        address = null
    }

    private fun register() {
        val manager = app.getSystemService(NsdManager::class.java) ?: return
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) { Log.w(Tag, "mDNS fehlgeschlagen: $errorCode") }
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
        }
        val info = NsdServiceInfo().apply {
            serviceName = "HeimDash ${Build.MODEL}"
            serviceType = ServiceType
            port = Port
        }
        runCatching { manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }.onSuccess { nsd = listener }
    }

    private fun unregister() {
        val listener = nsd ?: return
        nsd = null
        runCatching { app.getSystemService(NsdManager::class.java)?.unregisterService(listener) }
    }

    /** IPv4 im WLAN; ohne WLAN die erste private Adresse. */
    private fun localAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .sortedBy { if (it.name.startsWith("wlan")) 0 else 1 }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
            ?.hostAddress
    }.getOrNull()

    private fun serve(client: Socket) {
        client.use { socket ->
            socket.soTimeout = 10_000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val requestLine = reader.readLine() ?: return
            // Kopfzeilen überspringen; mehr als den Pfad braucht es nicht.
            while (true) { val l = reader.readLine() ?: break; if (l.isEmpty()) break }
            val method = requestLine.substringBefore(' ')
            val target = requestLine.split(' ').getOrNull(1) ?: "/"
            val path = target.substringBefore('?')
            val query = runCatching {
                target.substringAfter('?', "").split('&').filter { it.contains('=') }
                    .associate { URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
            }.getOrDefault(emptyMap())
            val out = socket.getOutputStream()
            try {
                // Loopback (adb forward) ist schon durch USB-Debugging abgesichert; aus dem WLAN nur mit Schlüssel.
                val local = socket.inetAddress?.isLoopbackAddress == true
                if (!local && !java.security.MessageDigest.isEqual(query["k"].orEmpty().toByteArray(), token.toByteArray())) {
                    respond(out, "text/plain", "Schlüssel fehlt oder ist falsch\n", status = "403 Forbidden")
                    return
                }
                when (path) {
                    "/", "/index.html" -> respond(out, "text/html", index())
                    "/logs" -> respond(out, "text/plain", tail(query["lines"]?.toIntOrNull() ?: 2000))
                    "/logs/all" -> respond(out, "text/plain", all())
                    "/crashes" -> respond(out, "text/plain", crashFiles().joinToString("\n\n") { it.readText() }.ifEmpty { "Keine Abstürze festgehalten.\n" })
                    "/info" -> respond(out, "application/json", info())
                    // Löschen verändert Daten: nur per POST, damit es kein Link oder eingebettetes Bild auslösen kann.
                    "/clear" -> if (method == "POST") { clear(); respond(out, "text/plain", "Gelöscht.\n") }
                        else respond(out, "text/plain", "Nur per POST.\n", status = "405 Method Not Allowed")
                    "/stream" -> stream(socket, out, query["grep"])
                    else -> respond(out, "text/plain", "Unbekannt: $path\n", status = "404 Not Found")
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun respond(out: OutputStream, type: String, body: String, status: String = "200 OK") {
        val bytes = body.toByteArray()
        out.write("HTTP/1.1 $status\r\nContent-Type: $type; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\nCache-Control: no-store\r\n\r\n".toByteArray())
        out.write(bytes)
        out.flush()
    }

    /** Live mitlesen: erst die letzten Zeilen, dann jede neue, bis der Client trennt. [grep] filtert nach Text. */
    private fun stream(socket: Socket, out: OutputStream, grep: String?) {
        socket.soTimeout = 0
        out.write("HTTP/1.1 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\nConnection: close\r\nCache-Control: no-store\r\n\r\n".toByteArray())
        val queue = LinkedBlockingQueue<String>(10_000)
        val backlog = synchronized(recent) { recent.toList() }.takeLast(200)
        listeners += queue
        try {
            fun send(line: String) {
                if (grep == null || line.contains(grep, ignoreCase = true)) out.write((line + "\n").toByteArray())
            }
            backlog.forEach(::send)
            out.flush()
            while (!socket.isClosed) {
                val line = queue.poll(15, TimeUnit.SECONDS)
                if (line == null) {
                    // Lebenszeichen, damit ein getrennter Client auffällt.
                    out.write("\n".toByteArray())
                } else {
                    send(line)
                    while (true) send(queue.poll() ?: break)
                }
                out.flush()
            }
        } finally {
            listeners -= queue
        }
    }

    private fun tail(lines: Int): String {
        val all = (rotated(1).takeIf { it.exists() }?.readLines().orEmpty() + current.takeIf { it.exists() }?.readLines().orEmpty())
        return all.takeLast(lines.coerceIn(1, 100_000)).joinToString("\n", postfix = "\n")
    }

    private fun all(): String = buildString {
        for (i in KeptFiles - 1 downTo 1) rotated(i).takeIf { it.exists() }?.let { append(it.readText()) }
        current.takeIf { it.exists() }?.let { append(it.readText()) }
    }

    /** Zusatzinfos für die Fehlersuche; [extraInfo] liefert Einstellungen aus anderen Teilen der App. */
    @Volatile var extraInfo: () -> Map<String, String> = { emptyMap() }

    private fun info(): String {
        val wifi = runCatching {
            @Suppress("DEPRECATION")
            (app.getSystemService(Context.WIFI_SERVICE) as WifiManager).connectionInfo.rssi.toString()
        }.getOrNull()
        val fields = linkedMapOf(
            "version" to BuildConfig.VERSION_NAME,
            "versionCode" to BuildConfig.VERSION_CODE.toString(),
            "build" to if (BuildConfig.DEBUG) "debug" else "release",
            "device" to "${Build.MANUFACTURER} ${Build.MODEL}",
            "android" to "${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
            "uptimeMinutes" to (SystemClock.elapsedRealtime() / 60_000).toString(),
            "wifiRssi" to (wifi ?: "?"),
            "logBytes" to storedBytes().toString(),
            "crashes" to crashCount().toString(),
        ) + runCatching { extraInfo() }.getOrDefault(emptyMap())
        return fields.entries.joinToString(",\n", "{\n", "\n}\n") { (k, v) -> "  \"$k\": \"${v.replace("\\", "\\\\").replace("\"", "\\\"")}\"" }
    }

    private fun index() = """
        <!doctype html><html lang="de"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width">
        <title>HeimDash Logs</title><style>body{font:16px system-ui;margin:32px;background:#111;color:#eee}a{color:#7cf}</style></head>
        <body><h1>HeimDash ${BuildConfig.VERSION_NAME}</h1><p>${Build.MANUFACTURER} ${Build.MODEL}</p><ul>
        <li><a href="/logs?k=$token">Letzte 2000 Zeilen</a> · <a href="/logs?lines=20000&k=$token">20000</a> · <a href="/logs/all?k=$token">alles</a></li>
        <li><a href="/stream?k=$token">Live mitlesen</a> (<code>curl -N "http://…:$Port/stream?k=…"</code>)</li>
        <li><a href="/crashes?k=$token">Abstürze</a> (${crashCount()})</li>
        <li><a href="/info?k=$token">Info</a></li></ul></body></html>
    """.trimIndent()
}
