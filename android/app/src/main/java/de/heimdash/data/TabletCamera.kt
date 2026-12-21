package de.heimdash.data

import androidx.annotation.StringRes

import de.heimdash.tr
import de.heimdash.R
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.Size
import android.view.Display
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import de.heimdash.identity.FaceIdentity
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** Eine der beiden Kameras des Tablets. */
enum class TabletLens(val id: String, @StringRes val labelRes: Int, val selector: CameraSelector) {
    Front("front", R.string.tcl_front, CameraSelector.DEFAULT_FRONT_CAMERA),
    Back("back", R.string.tcl_back, CameraSelector.DEFAULT_BACK_CAMERA),
    ;

    val label: String get() = tr(labelRes)

    companion object {
        fun byId(id: String) = entries.firstOrNull { it.id == id }
    }
}

/**
 * Front- und Rückkamera des Tablets für Home Assistant (und von dort per HomeKit fürs iPhone).
 *
 * Ein kleiner HTTP-Server im Heimnetz liefert je Kamera ein Standbild (`/front.jpg`, `/back.jpg`) und einen
 * MJPEG-Stream (`/front.mjpg`, `/back.mjpg`). In Home Assistant ist das die Integration „MJPEG IP Camera“.
 *
 * Die Kamera läuft nur, solange jemand wirklich hinschaut: Ein Standbild öffnet sie kurz, ein Stream so lange, wie
 * die Verbindung steht. Einige Sekunden nach der letzten Anfrage geht sie wieder aus. Währenddessen pausiert die
 * Gesichtserkennung, denn sie braucht dieselbe Frontkamera, und der Punkt oben zeigt, dass die Kamera an ist.
 *
 * Jede Anfrage braucht den geheimen Schlüssel (`?k=…`), sonst könnte jeder im WLAN mitschauen. Der Server läuft nur,
 * solange „Kameras für Home Assistant“ an ist.
 */
object TabletCamera {
    private const val Tag = "TabletCamera"
    const val Port = 8767
    private const val Boundary = "heimdashframe"
    /** So lange bleibt die Kamera nach der letzten Anfrage an; Home Assistant fragt Standbilder oft kurz hintereinander. */
    private const val IdleCloseMs = 5_000L
    /** Belichtung und Fokus brauchen nach dem Einschalten einen Moment, frühere Bilder sind oft zu dunkel. */
    private const val WarmupMs = 700L
    /** Standbilder bis zu diesem Alter kommen aus dem Speicher, ohne die Kamera erneut zu öffnen. */
    private const val SnapshotMaxAgeMs = 1_500L
    private const val SnapshotTimeoutMs = 6_000L
    /** Höchstens so lange wartet ein Standbild auf fertige Belichtung; im Dunkeln braucht die Rückkamera rund 3 s. */
    private const val ExposureTimeoutMs = 4_000L
    /** Etwa 8 Bilder pro Sekunde: flüssig genug für einen Blick ins Zimmer, schont Akku und Rechenzeit. */
    private const val FrameIntervalMs = 125L
    /** Sicherheitsgrenze, falls ein Zuschauer vergisst, die Verbindung zu schließen. */
    private const val MaxStreamMs = 30 * 60_000L
    private const val JpegQuality = 75

    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private val clients = Executors.newFixedThreadPool(6) { Thread(it, "HeimDash-Kamera").apply { isDaemon = true } }
    private val analysisExecutor = Executors.newSingleThreadExecutor { Thread(it, "HeimDash-KameraBild") }
    @Volatile private var server: ServerSocket? = null

    var enabled by mutableStateOf(false)
        private set

    var serving by mutableStateOf(false)
        private set

    /** z. B. „192.168.1.42:8767“, solange der Server läuft und das Tablet im WLAN ist. */
    var address by mutableStateOf<String?>(null)
        private set

    /** Welche Kamera gerade an ist, für die Einstellungen; `null`, wenn keine. */
    var activeLens by mutableStateOf<TabletLens?>(null)
        private set

    /** Zuletzt abgerufen, z. B. „Frontkamera · 14:32“. */
    var lastAccess by mutableStateOf<String?>(null)
        private set

    var token by mutableStateOf("")
        private set

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        val prefs = prefs()
        token = prefs.getString(KeyToken, null) ?: newTokenValue().also { prefs.edit { putString(KeyToken, it) } }
        enabled = prefs.getBoolean(KeyEnabled, false)
        if (enabled) start()
    }

    fun updateEnabled(on: Boolean) {
        enabled = on
        prefs().edit { putBoolean(KeyEnabled, on) }
        if (on) start() else stop()
    }

    /** Neuer Schlüssel: Die Kameras in Home Assistant brauchen danach die neuen Adressen. */
    fun renewKey() {
        token = newTokenValue()
        prefs().edit { putString(KeyToken, token) }
    }

    fun refreshAddress() {
        if (serving) address = localAddress()?.let { "$it:$Port" }
    }

    fun snapshotUrl(lens: TabletLens) = address?.let { "http://$it/${lens.id}.jpg?k=$token" }
    fun streamUrl(lens: TabletLens) = address?.let { "http://$it/${lens.id}.mjpg?k=$token" }

    private fun prefs() = app.getSharedPreferences("tabletcamera", Context.MODE_PRIVATE)
    private const val KeyEnabled = "enabled"
    private const val KeyToken = "token"

    private fun newTokenValue(): String {
        val alphabet = "abcdefghijkmnpqrstuvwxyz23456789"
        val random = SecureRandom()
        return (1..20).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
    }

    // ------------------------------------------------------------------ Server

    private fun start() {
        if (server != null) return
        Thread({
            var own: ServerSocket? = null
            try {
                val socket = ServerSocket(Port)
                own = socket
                synchronized(this) {
                    // Schnell aus und wieder an: Ist der Server inzwischen nicht mehr gewollt, gleich wieder schließen.
                    if (!enabled) { socket.close(); return@Thread }
                    server = socket
                }
                address = localAddress()?.let { "$it:$Port" }
                serving = true
                Log.i(Tag, "Kameras unter http://${address ?: "<tablet>:$Port"}/")
                while (!socket.isClosed) {
                    val client = try { socket.accept() } catch (_: Exception) { break }
                    clients.execute { serve(client) }
                }
            } catch (e: Exception) {
                Log.w(Tag, "Kamera-Server ließ sich nicht starten", e)
            } finally {
                // Nur den eigenen Server austragen; sonst verlöre ein inzwischen neu gestarteter seine Referenz und
                // ließe sich nicht mehr schließen.
                synchronized(this) {
                    if (server === own) { server = null; serving = false }
                }
            }
        }, "HeimDash-KameraServer").apply {
            isDaemon = true
            start()
        }
    }

    private fun stop() {
        synchronized(this) {
            runCatching { server?.close() }
            server = null
        }
        serving = false
        address = null
        main.post { Feed.closeNow() }
    }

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
            socket.soTimeout = 15_000
            socket.tcpNoDelay = true
            val out = socket.getOutputStream()
            try {
                val request = DropHttp.readHead(socket.getInputStream().buffered()) ?: return
                if (request.method != "GET" && request.method != "HEAD") return respond(out, "405 Method Not Allowed", "text/plain", "Nur GET".toByteArray())
                if (request.query["k"] != token) return respond(out, "403 Forbidden", "text/plain", "Schlüssel fehlt oder ist falsch".toByteArray())
                val name = request.path.trimStart('/')
                val lens = TabletLens.byId(name.substringBefore('.'))
                when {
                    name.isEmpty() -> respond(out, "200 OK", "text/plain; charset=utf-8", info().toByteArray())
                    lens != null && name.endsWith(".jpg") -> snapshot(out, lens)
                    lens != null && name.endsWith(".mjpg") -> stream(out, lens)
                    else -> respond(out, "404 Not Found", "text/plain", "Unbekannt".toByteArray())
                }
            } catch (e: Exception) {
                Log.d(Tag, "Verbindung beendet: ${e.message}")
            } catch (e: Throwable) {
                // Nie den Startbildschirm mitreißen, nur weil eine Kamera-Anfrage scheitert.
                Log.w(Tag, "Kamera-Anfrage fehlgeschlagen", e)
            }
        }
    }

    private fun info() = buildString {
        appendLine("HeimDash-Kameras")
        TabletLens.entries.forEach { appendLine("${it.label}: /${it.id}.jpg (Standbild), /${it.id}.mjpg (Stream)") }
    }

    private fun noted(lens: TabletLens) {
        val time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
        main.post { lastAccess = "${lens.label} · $time" }
    }

    private fun snapshot(out: OutputStream, lens: TabletLens) {
        noted(lens)
        Feed.latest(lens, SnapshotMaxAgeMs)?.let { return respond(out, "200 OK", "image/jpeg", it) }
        Feed.acquire(lens)
        try {
            // Lieber ein fertig belichtetes Bild; findet die Kamera keine Belichtung (sehr dunkel), dann das neueste.
            val frame = Feed.awaitFrame(lens, after = 0L, timeoutMs = ExposureTimeoutMs, exposed = true)
                ?: Feed.awaitFrame(lens, after = 0L, timeoutMs = SnapshotTimeoutMs - ExposureTimeoutMs)
            if (frame == null) respond(out, "503 Service Unavailable", "text/plain", (Feed.problem ?: "Kein Bild").toByteArray())
            else respond(out, "200 OK", "image/jpeg", frame.jpeg)
        } finally {
            Feed.release()
        }
    }

    private fun stream(out: OutputStream, lens: TabletLens) {
        noted(lens)
        Feed.acquire(lens)
        try {
            out.write(
                ("HTTP/1.1 200 OK\r\nContent-Type: multipart/x-mixed-replace; boundary=$Boundary\r\n" +
                    "Cache-Control: no-cache, no-store\r\nPragma: no-cache\r\nConnection: close\r\n\r\n").toByteArray(),
            )
            val started = SystemClock.uptimeMillis()
            var last = 0L
            while (SystemClock.uptimeMillis() - started < MaxStreamMs) {
                val frame = Feed.awaitFrame(lens, after = last, timeoutMs = SnapshotTimeoutMs) ?: break
                last = frame.at
                out.write("--$Boundary\r\nContent-Type: image/jpeg\r\nContent-Length: ${frame.jpeg.size}\r\n\r\n".toByteArray())
                out.write(frame.jpeg)
                out.write("\r\n".toByteArray())
                out.flush()
            }
        } finally {
            Feed.release()
        }
    }

    private fun respond(out: OutputStream, status: String, type: String, body: ByteArray) {
        out.write(
            ("HTTP/1.1 $status\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\n" +
                "Cache-Control: no-cache, no-store\r\nConnection: close\r\n\r\n").toByteArray(),
        )
        out.write(body)
        out.flush()
    }

    // ------------------------------------------------------------------ Kamera

    /** [exposed]: Die automatische Belichtung hatte sich schon eingestellt. */
    private class Frame(val lens: TabletLens, val at: Long, val jpeg: ByteArray, val exposed: Boolean)

    /**
     * Die eine Kamera, die gerade läuft. Zähler [users]: Standbild-Anfragen und offene Streams. Steht er auf null,
     * geht die Kamera nach [IdleCloseMs] aus. Fragt jemand die andere Kamera an, schaltet sie um; Streams der vorigen
     * Kamera enden dann, weil von ihr keine Bilder mehr kommen.
     */
    private object Feed {
        private val lock = ReentrantLock()
        private val newFrame = lock.newCondition()
        private var frame: Frame? = null
        @Volatile var problem: String? = null

        // Nur auf dem Haupt-Thread:
        private var provider: ProcessCameraProvider? = null
        private var analysis: ImageAnalysis? = null
        private var lens: TabletLens? = null
        private var wanted: TabletLens? = null
        private var users = 0
        private var boundAt = 0L
        // Erst auf dem Haupt-Thread anlegen: LifecycleRegistry verlangt ihn, Feed selbst entsteht im Server-Thread.
        private val owner by lazy(LazyThreadSafetyMode.NONE) { MainOwner() }

        private class MainOwner : LifecycleOwner {
            val registry = LifecycleRegistry(this).apply { currentState = Lifecycle.State.RESUMED }
            override val lifecycle: Lifecycle get() = registry
        }
        private val closeIdle = Runnable { if (users == 0) closeNow() }

        @Volatile private var lastEncoded = 0L
        @Volatile private var aeConverged = false

        fun latest(lens: TabletLens, maxAgeMs: Long): ByteArray? = lock.withLock {
            frame?.takeIf { it.lens == lens && it.exposed && SystemClock.uptimeMillis() - it.at <= maxAgeMs }?.jpeg
        }

        fun acquire(lens: TabletLens) = main.post {
            users++
            main.removeCallbacks(closeIdle)
            wanted = lens
            if (this.lens != lens) bind(lens)
        }

        fun release() = main.post {
            users = (users - 1).coerceAtLeast(0)
            if (users == 0) main.postDelayed(closeIdle, IdleCloseMs)
        }

        /** Wartet auf ein Bild von [lens], das nach [after] entstand. `null` bei Zeitüberschreitung. */
        fun awaitFrame(lens: TabletLens, after: Long, timeoutMs: Long, exposed: Boolean = false): Frame? = lock.withLock {
            var remaining = TimeUnit.MILLISECONDS.toNanos(timeoutMs)
            fun match() = frame?.takeIf { it.lens == lens && it.at > after && (it.exposed || !exposed) }
            var found = match()
            while (found == null && remaining > 0L) {
                remaining = newFrame.awaitNanos(remaining)
                found = match()
            }
            found
        }

        @OptIn(ExperimentalCamera2Interop::class)
        private fun bind(target: TabletLens) {
            val camera = provider
            if (camera == null) {
                val future = ProcessCameraProvider.getInstance(app)
                future.addListener({
                    provider = runCatching { future.get() }.getOrNull()
                    if (provider == null) problem = tr(R.string.cmn_cam_unavailable)
                    else wanted?.takeIf { users > 0 }?.let(::bind)
                }, ContextCompat.getMainExecutor(app))
                return
            }
            unbindOwn(camera)
            val faces = FaceIdentity.of(app)
            if (faces.cameraHeld) {
                // Profilfoto oder Rezeptkamera hat die Kamera gerade; nicht dazwischenfunken.
                problem = tr(R.string.id_cam_busy)
                return
            }
            if (!camera.hasCamera(target.selector)) {
                problem = tr(R.string.tc_not_here, target.label)
                return
            }
            // Gesichtserkennung gibt die Frontkamera ab; auch für die Rückkamera, denn viele Tablets können nicht beide.
            faces.lendCamera(true)
            val rotation = app.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: 0
            val useCase = ImageAnalysis.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setResolutionStrategy(ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                        .build(),
                )
                .setTargetRotation(rotation)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .also(::watchExposure)
                .build()
            aeConverged = false
            useCase.setAnalyzer(analysisExecutor) { image -> image.use { encode(target, it) } }
            try {
                camera.bindToLifecycle(owner, target.selector, useCase)
                analysis = useCase
                lens = target
                boundAt = SystemClock.uptimeMillis()
                problem = null
                activeLens = target
                PrivacyState.report(PrivacyKey, PrivacySensor.Camera, tr(R.string.tc_privacy, target.label), true)
                Log.i(Tag, "${target.label} an")
            } catch (e: Exception) {
                Log.w(Tag, "${target.label} lässt sich nicht starten", e)
                problem = tr(R.string.tc_cant_start, target.label)
                faces.lendCamera(false)
            }
        }

        @OptIn(ExperimentalCamera2Interop::class)
        private fun watchExposure(builder: ImageAnalysis.Builder) {
            Camera2Interop.Extender(builder).setSessionCaptureCallback(object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
                    val state = result.get(CaptureResult.CONTROL_AE_STATE) ?: return
                    if (aeConverged) return
                    aeConverged = state == CaptureResult.CONTROL_AE_STATE_CONVERGED ||
                        state == CaptureResult.CONTROL_AE_STATE_FLASH_REQUIRED ||
                        state == CaptureResult.CONTROL_AE_STATE_LOCKED
                }
            })
        }

        private fun encode(target: TabletLens, image: ImageProxy) {
            val now = SystemClock.uptimeMillis()
            if (now - boundAt < WarmupMs || now - lastEncoded < FrameIntervalMs) return
            lastEncoded = now
            val raw = image.toBitmap()
            val degrees = image.imageInfo.rotationDegrees
            val bitmap = if (degrees == 0) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
            val bytes = ByteArrayOutputStream(160 * 1024).also { bitmap.compress(Bitmap.CompressFormat.JPEG, JpegQuality, it) }.toByteArray()
            if (bitmap !== raw) bitmap.recycle()
            raw.recycle()
            lock.withLock {
                frame = Frame(target, now, bytes, aeConverged)
                newFrame.signalAll()
            }
        }

        fun closeNow() {
            main.removeCallbacks(closeIdle)
            val camera = provider ?: return
            if (lens == null) return
            unbindOwn(camera)
            FaceIdentity.of(app).lendCamera(false)
        }

        private fun unbindOwn(camera: ProcessCameraProvider) {
            analysis?.let {
                it.clearAnalyzer()
                camera.unbind(it)
                Log.i(Tag, "${lens?.label} aus")
            }
            analysis = null
            lens = null
            activeLens = null
            PrivacyState.report(PrivacyKey, PrivacySensor.Camera, "", false)
        }

        private const val PrivacyKey = "ha-camera"
    }
}
