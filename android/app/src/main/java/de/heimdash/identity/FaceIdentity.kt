package de.heimdash.identity

import de.heimdash.tr
import de.heimdash.R
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.util.Range
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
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
import de.heimdash.data.AmbientLight
import de.heimdash.data.DisplayRest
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
 * Die Kamera läuft nur, solange HeimDash sichtbar ist ([setVisible]). Meist im sparsamen Bewegungsmodus: 320×240,
 * etwa 3 Bilder pro Sekunde, nur ein grobes Helligkeitsraster wird mit dem vorigen Bild verglichen. Erst Bewegung,
 * eine Berührung ([nudge]) oder das Sichtbarwerden starten die Gesichtssuche; ist [SearchIdleMs] lang kein Gesicht
 * mehr zu sehen, geht es zurück in den Bewegungsmodus. Der Bewegungsmodus läuft, wenn Gesichtserkennung,
 * Bewegungs-Wecken oder die Helligkeit per Kamera ihn brauchen. Ist der Bildschirm eine Weile abgedunkelt, sucht
 * die Kamera keine Gesichter mehr ([setDimmed]); Bewegung weckt die Anzeige und hebt das wieder auf.
 * Alle Methoden auf dem Hauptthread aufrufen.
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

    /** Wofür die Kamera gerade läuft, für den Datenschutz-Hinweis. */
    var cameraLabel by mutableStateOf(tr(R.string.id_face_recognition))
        private set

    /** Profil, das die Kamera gerade erkannt hat und das noch vor dem Tablet steht; sonst `null`. */
    var present by mutableStateOf<String?>(null)
        private set

    /** Verständlicher Fehler, etwa wenn eine andere App die Kamera belegt. */
    var problem by mutableStateOf<String?>(null)
        private set

    var enrollment by mutableStateOf<EnrollmentState?>(null)
        private set

    private val main = Handler(Looper.getMainLooper())
    private val tracker = IdentityTracker()
    private var householdReset: Runnable? = null
    private var lastSighting: Sighting = Sighting.Nobody
    private var lastSightingAt = Long.MIN_VALUE / 2
    private var visible = false
    private var held = false
    private var lent = false
    private var dimmedPause = false
    private val pauseWhileDimmed = Runnable {
        dimmedPause = true
        refresh()
    }

    /** Gesichtssuche läuft, bis [SearchIdleMs] lang kein Gesicht zu sehen war. */
    private var searching = true
    private var searchSince = 0L
    private var lastFaceAt = 0L

    private enum class Mode { Off, Motion, Recognize, Enroll }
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
        DisplayRest.load(context)
        MainScope().launch { snapshotFlow { DisplayRest.settings }.drop(1).collect { refresh() } }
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
        // Wieder sichtbar: erst einmal nach Gesichtern schauen, statt auf Bewegung zu warten.
        if (visible) {
            searching = true
            searchSince = SystemClock.uptimeMillis()
        }
        refresh()
    }

    /** Kamera kurz abgeben, etwa für ein Profilfoto; die Erkennung pausiert so lange. */
    fun holdCamera(hold: Boolean) {
        held = hold
        refresh()
    }

    /** Profilfoto oder Rezeptkamera haben die Kamera gerade (siehe [holdCamera]). */
    val cameraHeld get() = held

    /** Kamera an die Kameras für Home Assistant verleihen (siehe [de.heimdash.data.TabletCamera]); die Erkennung pausiert so lange. */
    fun lendCamera(lend: Boolean) {
        if (lent == lend) return
        lent = lend
        refresh()
    }

    /** Jemand ist da (Berührung, Wakeword): Gesichter suchen, falls die Erkennung gerade nur auf Bewegung wartet. */
    fun nudge() {
        if (mode == Mode.Recognize) return
        startSearch()
    }

    private fun startSearch() {
        searching = true
        searchSince = SystemClock.uptimeMillis()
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
                !cameraAllowed() -> problem = tr(R.string.id_cam_not_allowed)
                !model.isReady() -> problem = tr(R.string.id_model_missing)
                !visible || held || lent -> problem = tr(R.string.id_cam_busy)
                // Einmal neu binden, falls die Kamera beim Wechsel aus der Fotoaufnahme hängen geblieben ist.
                !enrollRetried -> {
                    enrollRetried = true
                    bind(Mode.Enroll, force = true)
                    main.postDelayed(this, EnrollWatchdogMs)
                }
                else -> problem = tr(R.string.id_cam_no_image)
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
        val camera = cameraAllowed() && visible && !held && !lent
        val ready = camera && model.isReady()
        val recognition = ready && settings.enabled && store.templates.isNotEmpty()
        val display = DisplayRest.settings
        val motion = camera && (recognition || display.motionWake || (display.autoBrightness && !AmbientLight.hasSensor(context)))
        val wanted = when {
            ready && enrollment?.done == false -> Mode.Enroll
            recognition && searching && !dimmedPause -> Mode.Recognize
            motion -> Mode.Motion
            else -> Mode.Off
        }
        if (wanted != Mode.Recognize && present != null && mode == Mode.Recognize) present = null
        bind(wanted)
    }

    private fun templatesChanged() {
        enrolled = store.templates.mapValues { it.value.samples }
        analyzer.templates = store.templates.values.toList()
        refresh()
    }

    @OptIn(ExperimentalCamera2Interop::class)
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
                    if (provider == null) problem = tr(R.string.cmn_cam_unavailable) else refresh()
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
        if (wanted == Mode.Off) {
            // Ohne Kamera weiß HeimDash nicht, wer da ist; beim nächsten Start fängt die Nähe neu an.
            analyzer.resetProximity = true
            Proximity.state = ProximityState()
            return
        }

        // Bewegung braucht nur ein grobes Bild; für Gesichter etwa 640×480.
        val size = if (wanted == Mode.Motion) Size(320, 240) else Size(640, 480)
        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setResolutionStrategy(ResolutionStrategy(size, ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                    .build(),
            )
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .also(::watchExposure)
            .also { builder ->
                // Die Analyse nimmt höchstens alle 200 ms ein Bild; mehr kostet den Kameradienst nur Rechenzeit.
                // Beim Einlernen bleibt die Vorschau flüssig.
                if (wanted != Mode.Enroll) slowestFpsRange(camera)?.let {
                    Camera2Interop.Extender(builder).setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it)
                }
            }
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
            Log.i(Tag, "Kamera: $wanted")
            mode = wanted
            analyzer.mode = wanted
            cameraActive = true
            cameraLabel = if (wanted == Mode.Motion) tr(R.string.id_motion_detection) else tr(R.string.id_face_recognition)
            problem = null
            if (wanted == Mode.Recognize) {
                tracker.restart(SystemClock.uptimeMillis())
                searchSince = SystemClock.uptimeMillis()
            }
            cameraState = bound.cameraInfo.cameraState
            bound.cameraInfo.cameraState.observe(owner) { state ->
                if (state.error != null && mode != Mode.Off) {
                    // Belegt oder entzogen: lieber neutral als eine veraltete Identität.
                    problem = tr(R.string.id_cam_busy_or_unavailable)
                    if (mode == Mode.Recognize) apply(IdentityDecision.Household)
                }
            }
        } catch (e: Exception) {
            Log.w(Tag, "Kamera lässt sich nicht starten", e)
            problem = tr(R.string.onb_camera_failed)
        }
    }

    /** Langsamster Bildratenbereich der Frontkamera, der noch mindestens fünf Bilder pro Sekunde liefert. */
    @OptIn(ExperimentalCamera2Interop::class)
    private fun slowestFpsRange(camera: ProcessCameraProvider): Range<Int>? = runCatching {
        val info = CameraSelector.DEFAULT_FRONT_CAMERA.filter(camera.availableCameraInfos).firstOrNull() ?: return null
        Camera2CameraInfo.from(info).getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?.filter { it.upper >= 5 }
            ?.minWithOrNull(compareBy<Range<Int>>({ it.upper }, { it.lower }))
    }.getOrNull()

    /** Belichtungszeit und ISO jedes Bildes mitlesen; daraus schätzt [AmbientLight] ohne Lichtsensor die Raumhelligkeit. */
    @OptIn(ExperimentalCamera2Interop::class)
    private fun watchExposure(builder: ImageAnalysis.Builder) {
        Camera2Interop.Extender(builder).setSessionCaptureCallback(object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
                val exposure = result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: return
                val iso = result.get(CaptureResult.SENSOR_SENSITIVITY) ?: return
                analyzer.exposureSec = exposure / 1e9f
                analyzer.iso = iso
            }
        })
    }

    private fun onSighting(sighting: Sighting) {
        if (mode != Mode.Recognize) return
        val now = SystemClock.uptimeMillis()
        lastSighting = sighting
        lastSightingAt = now
        if (sighting != Sighting.Nobody) lastFaceAt = now
        if (sighting is Sighting.Known && sighting.profileId == profiles.active.id) {
            householdReset?.let(main::removeCallbacks)
            householdReset = null
        }
        tracker.offer(sighting, now)?.let(::apply)
        // Länger niemand zu sehen: zurück in den Bewegungsmodus. Die Frist liegt über der Abwesenheit des Trackers,
        // die Profilanzeige erhält unabhängig davon ihre längere Nachlaufzeit.
        if (now - maxOf(lastFaceAt, searchSince) > SearchIdleMs) {
            apply(IdentityDecision.Household)
            searching = false
            refresh()
        }
    }

    private fun onMotion() {
        val now = SystemClock.uptimeMillis()
        if (DisplayRest.settings.motionWake) DisplayRest.motion(now)
        if (mode == Mode.Motion) startSearch()
    }

    /** Was die Kamera gerade stabil sieht; für den Identitätskontext eines Gesprächs. */
    fun presence(): FacePresence {
        // Im Bewegungsmodus war seit [SearchIdleMs] kein Gesicht mehr zu sehen.
        if (mode == Mode.Motion && settings.enabled && store.templates.isNotEmpty()) return FacePresence.Nobody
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
        householdReset?.let(main::removeCallbacks)
        householdReset = null
        when (decision) {
            is IdentityDecision.SignIn -> profiles.profiles.firstOrNull { it.id == decision.profileId }?.let {
                profiles.signIn(it, SignInSource.Face)
                present = it.id
            }
            IdentityDecision.Household -> {
                // Niemand mehr (oder jemand anderes) vor dem Tablet: sofort nicht mehr „anwesend“, damit persönliche
                // Inhalte wie die Kalenderkachel gleich wieder sperren. Das Profil selbst wechselt erst später.
                present = null
                val expected = profiles.active.id
                householdReset = Runnable {
                    if (profiles.active.id == expected && profiles.source == SignInSource.Face) {
                        profiles.showHousehold()
                        present = null
                    }
                    householdReset = null
                }.also { main.postDelayed(it, 5 * 60_000L) }
            }
        }
    }

    private fun onEnrollProgress(session: EnrollmentSession, hint: String) {
        val current = enrollment ?: return
        if (current.profileId != session.profileId || analyzer.session !== session) return
        enrollFrames++
        if (problem == tr(R.string.id_cam_no_image)) problem = null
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
        problem = tr(R.string.id_model_load_failed)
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
        @Volatile var exposureSec = 0f
        @Volatile var iso = 0
        @Volatile var resetProximity = false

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
        private val grid = IntArray(GridW * GridH)
        private val previous = IntArray(GridW * GridH)
        private var hasPrevious = false
        private var lastLight = 0L
        private var lastMode = Mode.Off
        private var modeSince = 0L
        /** Anteil der geänderten Rasterfelder im letzten Bild, 0..1. */
        private var motionShare = 0f
        private var lastMotionAt = Long.MIN_VALUE / 2
        private val proximity = ProximityTracker()

        @OptIn(ExperimentalGetImage::class)
        override fun analyze(proxy: ImageProxy) {
            if (!prioritySet) {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                prioritySet = true
            }
            val now = SystemClock.uptimeMillis()
            val current = mode
            val interval = when {
                current == Mode.Motion -> MotionIntervalMs
                current == Mode.Enroll || faceSeen -> FastIntervalMs
                else -> IdleIntervalMs
            }
            if (current == Mode.Off || now - lastRun < interval) {
                proxy.close()
                return
            }
            lastRun = now
            if (current != lastMode) {
                lastMode = current
                hasPrevious = false
                modeSince = now
            }
            try {
                // Bewegung auch während der Gesichtssuche: Sie hält die Anzeige wach.
                val moved = current != Mode.Enroll && sampleGrid(proxy, now)
                if (moved) {
                    lastMotionAt = now
                    main.post { onMotion() }
                }
                if (resetProximity) {
                    resetProximity = false
                    proximity.reset()
                }
                if (current == Mode.Motion) {
                    // Für die Nähe auch hier nach Gesichtern schauen, aber nur kurz nach Bewegung oder solange jemand
                    // nah ist; sonst bleibt der Bewegungsmodus so sparsam wie bisher.
                    val look = now - lastMotionAt <= MotionFaceWindowMs || proximity.state.nearness == Nearness.Near ||
                        proximity.state.approach > 0f
                    val faces = if (look) proxy.image?.let { detect(it, proxy.imageInfo.rotationDegrees) } else null
                    reportProximity(now, faces, proxy, moved)
                    return
                }
                val image = proxy.image ?: return
                val rotation = proxy.imageInfo.rotationDegrees
                val faces = detect(image, rotation)
                if (current == Mode.Recognize) reportProximity(now, faces, proxy, moved)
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
                    Mode.Off, Mode.Motion -> Unit
                }
            } catch (e: Exception) {
                Log.w(Tag, "Bild nicht auswertbar", e)
            } finally {
                proxy.close()
            }
        }

        /**
         * Rastert die Y-Ebene in [GridW]×[GridH] Mittelwerte und vergleicht mit dem vorigen Raster. Ein gemeinsamer
         * Helligkeitssprung (Belichtungsautomatik) wird vorher abgezogen. Meldet nebenbei die Helligkeit an
         * [AmbientLight]. Gibt zurück, ob sich genug Felder geändert haben.
         */
        private fun sampleGrid(proxy: ImageProxy, now: Long): Boolean {
            val plane = proxy.planes[0]
            val buffer = plane.buffer
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride
            val w = proxy.width
            val h = proxy.height
            var total = 0L
            for (gy in 0 until GridH) {
                for (gx in 0 until GridW) {
                    // Je Feld 4×4 Stichproben genügen.
                    var sum = 0
                    for (sy in 0 until 4) {
                        val y = (gy * h + (sy * 2 + 1) * h / 8) / GridH
                        for (sx in 0 until 4) {
                            val x = (gx * w + (sx * 2 + 1) * w / 8) / GridW
                            sum += buffer.get(y.coerceAtMost(h - 1) * rowStride + x.coerceAtMost(w - 1) * pixelStride).toInt() and 0xFF
                        }
                    }
                    val v = sum / 16
                    grid[gy * GridW + gx] = v
                    total += v
                }
            }
            val mean = total.toFloat() / grid.size
            if (now - lastLight >= LightIntervalMs) {
                lastLight = now
                // Threadsicher; glättet selbst und weckt den Hauptthread nur bei einer echten Änderung.
                AmbientLight.fromCamera(mean, exposureSec, iso)
            }
            var moved = false
            if (hasPrevious) {
                var shift = 0
                for (k in grid.indices) shift += grid[k] - previous[k]
                shift /= grid.size
                var changed = 0
                for (k in grid.indices) if (abs(grid[k] - previous[k] - shift) > MotionCellDelta) changed++
                // Gleich nach dem Start regelt die Belichtung noch nach; das ist keine Bewegung.
                val warm = now - modeSince > MotionWarmupMs
                moved = changed >= grid.size * MotionShare && warm
                motionShare = if (warm) changed.toFloat() / grid.size else 0f
            } else {
                motionShare = 0f
            }
            grid.copyInto(previous)
            hasPrevious = true
            return moved
        }

        @OptIn(ExperimentalGetImage::class)
        private fun detect(image: android.media.Image, rotation: Int): List<Face> =
            Tasks.await(detector.process(InputImage.fromMediaImage(image, rotation)), 2, TimeUnit.SECONDS)

        /** Gesichtsgröße und Bewegung an den Nähe-Stand geben; [faces] ist `null`, wenn nicht gesucht wurde. */
        private fun reportProximity(now: Long, faces: List<Face>?, proxy: ImageProxy, moved: Boolean) {
            // Die lange Bildseite bleibt bei jeder Drehung dieselbe; so passen die Schwellen hoch- wie querkant.
            val long = maxOf(proxy.width, proxy.height).toFloat()
            val share = faces?.maxOfOrNull { it.boundingBox.width() }?.let { it / long }
            val before = proximity.state
            val after = proximity.offer(now, share, faces != null, motionShare, moved)
            if (after != before) main.post { Proximity.state = after }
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
                faces.isEmpty() -> tr(R.string.id_no_face)
                faces.size > 1 -> tr(R.string.id_only_one)
                else -> prepare(faces[0], proxy, rotation) ?: run {
                    val model = embedderOrNull() ?: return
                    model.embed(aligner.tensor, embedding)
                    val force = forceNext
                    val accepted = active.offer(embedding, faces[0].headEulerAngleY, now, force)
                    if (force) forceNext = false
                    if (force && !accepted) tr(R.string.id_too_similar)
                    else active.step.hint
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
            if (face.boundingBox.width() < MinFaceWidth) return tr(R.string.id_come_closer)
            if (abs(face.headEulerAngleY) > MaxYaw || abs(face.headEulerAngleX) > MaxPitch || abs(face.headEulerAngleZ) > MaxRoll) {
                return tr(R.string.id_head_straighter)
            }
            val leftEye = face.getLandmark(FaceLandmark.LEFT_EYE)?.position
            val rightEye = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position
            if (leftEye == null || rightEye == null) return tr(R.string.id_eyes_not_found)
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
            if (!aligner.estimate(points, count)) return tr(R.string.id_head_straighter)
            fill(proxy)
            aligner.warp(frame, rotation)
            val light = aligner.brightness()
            if (light < MinBrightness) return tr(R.string.id_too_dark)
            if (light > MaxBrightness) return tr(R.string.id_too_bright)
            if (aligner.sharpness() < MinSharpness) return tr(R.string.id_hold_still)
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
        /** Bewegungsmodus: etwa 3 Bilder pro Sekunde. */
        private const val MotionIntervalMs = 330L
        /** Helligkeit misst die Kamera höchstens einmal pro Sekunde mit (nur ohne Lichtsensor). */
        private const val LightIntervalMs = 1_000L
        /** Ohne Gesicht so lange, bis die Suche in den Bewegungsmodus zurückfällt; länger als die Abwesenheit im Tracker. */
        private const val SearchIdleMs = 20_000L
        // Bewegungsraster: Felder, Schwelle je Feld (0..255) und Anteil geänderter Felder.
        private const val GridW = 32
        private const val GridH = 24
        private const val MotionCellDelta = 14
        private const val MotionShare = 0.025f
        /** So lange nach dem Umschalten der Kamera zählt keine Bewegung. */
        private const val MotionWarmupMs = 2_000L
        /** Im Bewegungsmodus sucht die Nähe so lange nach der letzten Bewegung nach Gesichtern. */
        private const val MotionFaceWindowMs = 5_000L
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
