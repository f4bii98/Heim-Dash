package de.heimdash.identity

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.LiveData
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import de.heimdash.data.ProfileStore
import de.heimdash.data.SignInSource
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** Gesamtschalter und Strenge; gespeichert als Text-Paare wie die Wakeword-Einstellungen. */
data class FaceSettings(val enabled: Boolean = false, val strictness: FaceStrictness = FaceStrictness.Normal) {
    fun save(put: (key: String, value: String) -> Unit) {
        put(KeyEnabled, enabled.toString())
        put(KeyStrictness, strictness.name)
    }

    companion object {
        private const val KeyEnabled = "face_enabled"
        private const val KeyStrictness = "face_strictness"

        fun load(get: (key: String) -> String?): FaceSettings {
            val default = FaceSettings()
            return FaceSettings(
                enabled = get(KeyEnabled)?.toBooleanStrictOrNull() ?: default.enabled,
                strictness = get(KeyStrictness)?.let { name -> FaceStrictness.entries.firstOrNull { it.name == name } } ?: default.strictness,
            )
        }
    }
}

/** Stand beim Einlernen eines Profils. */
data class EnrollmentState(val profileId: String, val count: Int, val target: Int, val hint: String, val done: Boolean = false)

/**
 * Lokale Gesichtserkennung: CameraX liefert etwa 640×480, ML Kit findet Gesichter und Augen, [FaceAligner] richtet
 * aus, SFace erzeugt den Merkmalsvektor, [FaceMatcher] vergleicht mit den Vorlagen und [IdentityTracker] entscheidet
 * stabil über das Profil. Bilder bleiben im Speicher der Kamera und werden nach jedem Bild verworfen; nichts verlässt
 * das Gerät, gespeichert werden nur verschlüsselte Vektoren.
 *
 * Die Kamera läuft nur, solange HeimDash sichtbar ist ([setVisible]), die Erkennung eingeschaltet ist und Vorlagen
 * existieren. Ist der Bildschirm eine Weile abgedunkelt, pausiert sie ([setDimmed]); Berührung oder Wakeword heben das
 * Abdunkeln und damit die Pause auf. Alle Methoden auf dem Hauptthread aufrufen.
 */
class FaceIdentity private constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences("faces", Context.MODE_PRIVATE)
    private val profiles = ProfileStore.of(context)
    val model = FaceModelStore(context)
    private val store = FaceTemplateStore(
        object : SealedStorage {
            private val secrets = PersonTemplates.faceSecrets(context)
            override fun load() = secrets.load()
            override fun save(plain: String) = secrets.save(plain)
            override fun clear() = secrets.clear()
        },
        FaceModelFile.Version,
    )

    var settings by mutableStateOf(FaceSettings.load { prefs.getString(it, null) })
        private set

    /** Eingelernte Profile mit Anzahl der Aufnahmen. */
    var enrolled by mutableStateOf(store.templates.mapValues { it.value.samples })
        private set

    /** Gespeicherte Vorlagen stammten von einem anderen Modell und wurden verworfen. */
    val outdated get() = store.outdated

    /** Die Kamera läuft gerade; dann zeigt HeimDash einen Hinweis. */
    var cameraActive by mutableStateOf(false)
        private set

    /** Verständlicher Fehler, etwa wenn eine andere App die Kamera belegt. */
    var problem by mutableStateOf<String?>(null)
        private set

    var enrollment by mutableStateOf<EnrollmentState?>(null)
        private set

    private val main = Handler(Looper.getMainLooper())
    private val tracker = IdentityTracker()
    private var lastSighting: Sighting = Sighting.Nobody
    private var lastSightingAt = Long.MIN_VALUE / 2
    private var visible = false
    private var held = false
    private var dimmedPause = false
    private val pauseWhileDimmed = Runnable {
        dimmedPause = true
        refresh()
    }

    private enum class Mode { Off, Recognize, Enroll }
    private var mode = Mode.Off
    private var provider: ProcessCameraProvider? = null
    private var providerRequested = false
    private var previewSurface: Preview.SurfaceProvider? = null
    private var cameraState: LiveData<CameraState>? = null
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "HeimDash-Gesicht") }
    private val analyzer = Analyzer()
    private val owner = object : LifecycleOwner {
        val registry = LifecycleRegistry(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
    }

    init {
        // Von Hand gewählt: die Kamera schaltet nicht um, bis die Person gegangen ist. Der erste Wert ist der
        // gespeicherte Stand beim Start und zählt nicht als Wahl.
        MainScope().launch {
            snapshotFlow { profiles.active to profiles.source }.drop(1).collect { (profile, source) ->
                if (source == SignInSource.Manual) tracker.manual(profile.id, SystemClock.uptimeMillis())
            }
        }
    }

    fun cameraAllowed() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    fun update(settings: FaceSettings) {
        this.settings = settings
        prefs.edit { settings.save { key, value -> putString(key, value) } }
        analyzer.matcher = FaceMatcher(settings.strictness.threshold)
        refresh()
    }

    fun setVisible(visible: Boolean) {
        this.visible = visible
        refresh()
    }

    /** Kamera kurz abgeben, etwa für ein Profilfoto; die Erkennung pausiert so lange. */
    fun holdCamera(hold: Boolean) {
        held = hold
        refresh()
    }

    fun setDimmed(dimmed: Boolean) {
        main.removeCallbacks(pauseWhileDimmed)
        if (dimmed) main.postDelayed(pauseWhileDimmed, PauseWhenDimmedMs) else dimmedPause = false
        refresh()
    }

    /** Einlernen für [profileId] beginnen; die Kameravorschau kommt über [attachPreview]. */
    fun startEnrollment(profileId: String) {
        analyzer.session = EnrollmentSession(profileId)
        enrollment = EnrollmentState(profileId, 0, EnrollmentSession.DefaultTarget, EnrollStep.Frontal.hint)
        problem = null
        enrollFrames = 0
        enrollRetried = false
        main.removeCallbacks(enrollWatchdog)
        main.postDelayed(enrollWatchdog, EnrollWatchdogMs)
        refresh()
    }

    fun cancelEnrollment() {
        main.removeCallbacks(enrollWatchdog)
        analyzer.session = null
        enrollment = null
        refresh()
    }

    /** Das nächste brauchbare Gesicht übernehmen, auch wenn Kopfhaltung oder Abstand zur letzten Aufnahme nicht passen. */
    fun captureNow() {
        analyzer.forceNext = true
    }

    /** Ausgewertete Bilder seit Beginn des Einlernens; bleibt es bei 0, kommt kein Bild an. */
    private var enrollFrames = 0
    private var enrollRetried = false
    private val enrollWatchdog = object : Runnable {
        override fun run() {
            val current = enrollment ?: return
            if (current.done || enrollFrames > 0) return
            when {
                !cameraAllowed() -> problem = "Kamera ist nicht freigegeben"
                !model.isReady() -> problem = "Gesichtsmodell fehlt"
                !visible || held -> problem = "Kamera ist gerade belegt"
                // Einmal neu binden, falls die Kamera beim Wechsel aus der Fotoaufnahme hängen geblieben ist.
                !enrollRetried -> {
                    enrollRetried = true
                    bind(Mode.Enroll, force = true)
                    main.postDelayed(this, EnrollWatchdogMs)
                }
                else -> problem = "Die Kamera liefert kein Bild"
            }
        }
    }

    /** Vorlage eines Profils löschen. */
    fun forget(profileId: String) {
        if (enrollment?.profileId == profileId) cancelEnrollment()
        store.remove(profileId)
        templatesChanged()
    }

    fun attachPreview(surface: Preview.SurfaceProvider?) {
        previewSurface = surface
        // Mit neuer Vorschau neu binden, damit sie ein Bild bekommt.
        if (mode == Mode.Enroll) bind(Mode.Enroll, force = true)
    }

    /** Prüft alle Bedingungen und startet oder stoppt die Kamera. Auch nach geänderter Kamerafreigabe aufrufen. */
    fun refresh() {
        val ready = cameraAllowed() && model.isReady() && visible && !held
        val wanted = when {
            ready && enrollment?.done == false -> Mode.Enroll
            ready && settings.enabled && !dimmedPause && store.templates.isNotEmpty() -> Mode.Recognize
            else -> Mode.Off
        }
        bind(wanted)
    }

    private fun templatesChanged() {
        enrolled = store.templates.mapValues { it.value.samples }
        analyzer.templates = store.templates.values.toList()
        refresh()
    }

    private fun bind(wanted: Mode, force: Boolean = false) {
        if (wanted == mode && !force) return
        val camera = provider
        if (camera == null) {
            mode = Mode.Off
            if (wanted != Mode.Off && !providerRequested) {
                providerRequested = true
                val future = ProcessCameraProvider.getInstance(context)
                future.addListener({
                    providerRequested = false
                    provider = runCatching { future.get() }.getOrNull()
                    if (provider == null) problem = "Kamera nicht verfügbar" else refresh()
                }, ContextCompat.getMainExecutor(context))
            }
            cameraActive = false
            return
        }
        cameraState?.removeObservers(owner)
        cameraState = null
        camera.unbindAll()
        mode = Mode.Off
        cameraActive = false
        analyzer.mode = Mode.Off
        if (wanted == Mode.Off) return

        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setResolutionStrategy(ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                    .build(),
            )
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .also { it.setAnalyzer(executor, analyzer) }
        val preview = previewSurface?.takeIf { wanted == Mode.Enroll }?.let { surface ->
            Preview.Builder().build().also { it.surfaceProvider = surface }
        }
        try {
            val bound = if (preview != null) {
                camera.bindToLifecycle(owner, CameraSelector.DEFAULT_FRONT_CAMERA, analysis, preview)
            } else {
                camera.bindToLifecycle(owner, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
            }
            mode = wanted
            analyzer.mode = wanted
            cameraActive = true
            problem = null
            if (wanted == Mode.Recognize) tracker.restart(SystemClock.uptimeMillis())
            cameraState = bound.cameraInfo.cameraState
            bound.cameraInfo.cameraState.observe(owner) { state ->
                if (state.error != null && mode != Mode.Off) {
                    // Belegt oder entzogen: lieber neutral als eine veraltete Identität.
                    problem = "Kamera ist belegt oder nicht verfügbar"
                    if (mode == Mode.Recognize) apply(IdentityDecision.Household)
                }
            }
        } catch (e: Exception) {
            Log.w(Tag, "Kamera lässt sich nicht starten", e)
            problem = "Kamera lässt sich nicht starten"
        }
    }

    private fun onSighting(sighting: Sighting) {
        if (mode != Mode.Recognize) return
        val now = SystemClock.uptimeMillis()
        lastSighting = sighting
        lastSightingAt = now
        tracker.offer(sighting, now)?.let(::apply)
    }

    /** Was die Kamera gerade stabil sieht; für den Identitätskontext eines Gesprächs. */
    fun presence(): FacePresence {
        if (mode != Mode.Recognize || SystemClock.uptimeMillis() - lastSightingAt > PresenceMaxAgeMs) return FacePresence.Off
        if (lastSighting == Sighting.Nobody) return FacePresence.Nobody
        return when (val stable = tracker.stable) {
            is Sighting.Known -> FacePresence.Known(stable.profileId)
            Sighting.Several -> FacePresence.Several
            Sighting.Unknown -> FacePresence.Unknown
            else -> FacePresence.Unclear
        }
    }

    private fun apply(decision: IdentityDecision) {
        when (decision) {
            is IdentityDecision.SignIn -> profiles.profiles.firstOrNull { it.id == decision.profileId }?.let { profiles.signIn(it, SignInSource.Face) }
            IdentityDecision.Household -> profiles.showHousehold()
        }
    }

    private fun onEnrollProgress(session: EnrollmentSession, hint: String) {
        val current = enrollment ?: return
        if (current.profileId != session.profileId || analyzer.session !== session) return
        enrollFrames++
        if (problem == "Die Kamera liefert kein Bild") problem = null
        if (session.done) {
            store.put(session.profileId, session.samples())
            analyzer.session = null
            enrollment = current.copy(count = session.count, hint = EnrollStep.Done.hint, done = true)
            templatesChanged()
        } else {
            enrollment = current.copy(count = session.count, hint = hint)
        }
    }

    private fun onModelFailed() {
        problem = "Gesichtsmodell lässt sich nicht laden"
        bind(Mode.Off)
    }

    /**
     * Läuft auf dem Kamera-Thread. Gedrosselt auf etwa 2 Bilder pro Sekunde ohne Gesicht und 5 mit; alle Puffer
     * liegen fest im Objekt.
     */
    private inner class Analyzer : ImageAnalysis.Analyzer {
        @Volatile var mode = Mode.Off
        @Volatile var matcher = FaceMatcher(settings.strictness.threshold)
        @Volatile var templates: List<FaceTemplate> = store.templates.values.toList()
        @Volatile var session: EnrollmentSession? = null
        @Volatile var forceNext = false

        private val detector by lazy {
            FaceDetection.getClient(
                FaceDetectorOptions.Builder()
                    .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                    .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                    .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
                    .setMinFaceSize(0.12f)
                    .build(),
            )
        }
        private var embedder: FaceEmbedder? = null
        private val aligner = FaceAligner()
        private val frame = YuvFrame()
        private val points = FloatArray(10)
        private val embedding = FloatArray(FaceModelFile.Dimensions)
        private var lastRun = 0L
        private var faceSeen = false
        private var lastHint: String? = null
        private var prioritySet = false

        @OptIn(ExperimentalGetImage::class)
        override fun analyze(proxy: ImageProxy) {
            if (!prioritySet) {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                prioritySet = true
            }
            val now = SystemClock.uptimeMillis()
            val current = mode
            val interval = if (current == Mode.Enroll || faceSeen) FastIntervalMs else IdleIntervalMs
            if (current == Mode.Off || now - lastRun < interval) {
                proxy.close()
                return
            }
            lastRun = now
            try {
                val image = proxy.image ?: return
                val rotation = proxy.imageInfo.rotationDegrees
                val faces = Tasks.await(detector.process(InputImage.fromMediaImage(image, rotation)), 2, TimeUnit.SECONDS)
                val sizable = faces.filter { it.boundingBox.width() >= MinFaceWidth * 0.6f }
                faceSeen = sizable.isNotEmpty()
                when (current) {
                    Mode.Recognize -> {
                        val sighting = when {
                            sizable.isEmpty() -> Sighting.Nobody
                            sizable.size > 1 -> Sighting.Several
                            else -> recognize(sizable[0], proxy, rotation)
                        }
                        main.post { onSighting(sighting) }
                    }
                    Mode.Enroll -> enroll(sizable, proxy, rotation, now)
                    Mode.Off -> Unit
                }
            } catch (e: Exception) {
                Log.w(Tag, "Bild nicht auswertbar", e)
            } finally {
                proxy.close()
            }
        }

        private fun recognize(face: Face, proxy: ImageProxy, rotation: Int): Sighting {
            if (prepare(face, proxy, rotation) != null) return Sighting.Unclear
            val model = embedderOrNull() ?: return Sighting.Unclear
            model.embed(aligner.tensor, embedding)
            val match = matcher.match(embedding, templates)
            return match.profileId?.let { Sighting.Known(it) } ?: Sighting.Unknown
        }

        private fun enroll(faces: List<Face>, proxy: ImageProxy, rotation: Int, now: Long) {
            val active = session ?: return
            val hint = when {
                faces.isEmpty() -> "Kein Gesicht zu sehen"
                faces.size > 1 -> "Bitte nur eine Person vor der Kamera"
                else -> prepare(faces[0], proxy, rotation) ?: run {
                    val model = embedderOrNull() ?: return
                    model.embed(aligner.tensor, embedding)
                    val force = forceNext
                    if (active.offer(embedding, faces[0].headEulerAngleY, now, force) && force) forceNext = false
                    active.step.hint
                }
            }
            // Jede neue Sitzung meldet sich mit dem ersten Bild, damit der Watchdog sieht, dass Bilder ankommen.
            if (active !== lastSession || hint != lastHint || active.done || active.count != lastCount) {
                lastSession = active
                lastHint = hint
                lastCount = active.count
                main.post { onEnrollProgress(active, hint) }
            }
        }
        private var lastCount = 0
        private var lastSession: EnrollmentSession? = null

        /** Prüft Qualität, richtet aus und tastet ab. Gibt einen Hinweis zurück, wenn das Gesicht nicht taugt. */
        private fun prepare(face: Face, proxy: ImageProxy, rotation: Int): String? {
            if (face.boundingBox.width() < MinFaceWidth) return "Etwas näher kommen"
            if (abs(face.headEulerAngleY) > MaxYaw || abs(face.headEulerAngleX) > MaxPitch || abs(face.headEulerAngleZ) > MaxRoll) {
                return "Kopf gerader halten"
            }
            val leftEye = face.getLandmark(FaceLandmark.LEFT_EYE)?.position
            val rightEye = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position
            if (leftEye == null || rightEye == null) return "Augen nicht zu erkennen"
            // Nach Bildposition ordnen, nicht nach ML Kits links/rechts: so passt es auch bei gespiegelten Bildern.
            val (a, b) = if (leftEye.x <= rightEye.x) leftEye to rightEye else rightEye to leftEye
            points[0] = a.x; points[1] = a.y; points[2] = b.x; points[3] = b.y
            val nose = face.getLandmark(FaceLandmark.NOSE_BASE)?.position
            val mouthL = face.getLandmark(FaceLandmark.MOUTH_LEFT)?.position
            val mouthR = face.getLandmark(FaceLandmark.MOUTH_RIGHT)?.position
            val count = if (nose != null && mouthL != null && mouthR != null) {
                val (ml, mr) = if (mouthL.x <= mouthR.x) mouthL to mouthR else mouthR to mouthL
                points[4] = nose.x; points[5] = nose.y
                points[6] = ml.x; points[7] = ml.y; points[8] = mr.x; points[9] = mr.y
                5
            } else 2
            if (!aligner.estimate(points, count)) return "Kopf gerader halten"
            fill(proxy)
            aligner.warp(frame, rotation)
            val light = aligner.brightness()
            if (light < MinBrightness) return "Zu dunkel"
            if (light > MaxBrightness) return "Zu hell"
            if (aligner.sharpness() < MinSharpness) return "Kurz stillhalten"
            return null
        }

        private fun fill(proxy: ImageProxy) {
            val planes = proxy.planes
            frame.width = proxy.width
            frame.height = proxy.height
            frame.y = planes[0].buffer
            frame.yRowStride = planes[0].rowStride
            frame.yPixelStride = planes[0].pixelStride
            frame.u = planes[1].buffer
            frame.v = planes[2].buffer
            frame.uvRowStride = planes[1].rowStride
            frame.uvPixelStride = planes[1].pixelStride
        }

        private fun embedderOrNull(): FaceEmbedder? {
            embedder?.let { return it }
            return try {
                FaceEmbedder(model.file).also { embedder = it }
            } catch (e: Exception) {
                Log.w(Tag, "Gesichtsmodell lässt sich nicht laden", e)
                main.post { onModelFailed() }
                null
            }
        }
    }

    companion object {
        private const val Tag = "FaceIdentity"
        private const val IdleIntervalMs = 500L
        private const val FastIntervalMs = 200L
        /** Abgedunkelt so lange, bis die Kamera pausiert. */
        private const val PauseWhenDimmedMs = 2 * 60_000L
        /** Ältere Bilder zählen für den Identitätskontext nicht mehr. */
        private const val PresenceMaxAgeMs = 2_000L
        /** So lange darf das Einlernen ohne ein einziges ausgewertetes Bild laufen. */
        private const val EnrollWatchdogMs = 5_000L

        // Qualitätsgrenzen als Startwerte für ein Bild von etwa 640×480.
        private const val MinFaceWidth = 80
        private const val MaxYaw = 32f
        private const val MaxPitch = 25f
        private const val MaxRoll = 30f
        private const val MinBrightness = 40f
        private const val MaxBrightness = 220f
        private const val MinSharpness = 25f

        @SuppressLint("StaticFieldLeak") // Application-Context
        private var instance: FaceIdentity? = null

        /** Eine Erkennung für die ganze App: Startbildschirm und Einstellungen teilen sich die Kamera. */
        fun of(context: Context): FaceIdentity =
            instance ?: FaceIdentity(context.applicationContext).also { instance = it }
    }
}
