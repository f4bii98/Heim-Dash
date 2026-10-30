package de.heimdash.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.RectF
import android.net.Uri
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import de.heimdash.R
import de.heimdash.assistant.wake.WakeWordEngine
import de.heimdash.data.Calendars
import de.heimdash.data.Profile
import de.heimdash.data.ProfileColors
import de.heimdash.data.ProfilePhotos
import de.heimdash.data.ProfileStore
import de.heimdash.identity.FaceIdentity
import de.heimdash.identity.FaceModelFile
import de.heimdash.identity.voice.SpeakerIdentity
import de.heimdash.identity.voice.SpeakerModelFile
import de.heimdash.identity.voice.VoiceEnrollmentState
import de.heimdash.ui.components.LocalReducedMotion
import de.heimdash.ui.components.pressable
import de.heimdash.ui.launcher.ProfileAvatar
import de.heimdash.ui.launcher.greeting
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Schritte von „Lerne dich kennen“. Jeder lässt sich später einzeln aus den Einstellungen der Person aufrufen. */
internal enum class OnboardingStep { Name, Photo, Face, Voice, Calendars, Welcome }

/** Was das Onboarding zeigen soll: für eine neue Person ([profileId] `null`) alle Schritte, sonst einzelne. */
internal data class OnboardingRequest(val profileId: String?, val steps: List<OnboardingStep> = OnboardingStep.entries)

/** Onboarding als Vollbild über allem, damit es aus Einstellungen und Einrichtung gleich aussieht. */
@Composable
internal fun PersonOnboardingDialog(request: OnboardingRequest, wake: WakeWordEngine?, onClose: () -> Unit) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
            dismissOnBackPress = false, dismissOnClickOutside = false,
        ),
    ) {
        PersonOnboarding(request, wake, onClose)
    }
}

/**
 * „Lerne dich kennen“ im Stil der Einrichtung: ein Thema pro Seite, oben Zurück, Fortschritt und Überspringen.
 * Die Person entsteht mit dem ersten Schritt; alles danach ist freiwillig.
 */
@Composable
private fun PersonOnboarding(request: OnboardingRequest, wake: WakeWordEngine?, onClose: () -> Unit) {
    val context = LocalContext.current
    val store = remember { ProfileStore.of(context) }
    val steps = remember(request, wake) { request.steps.filter { it != OnboardingStep.Voice || wake != null } }
    var id by rememberSaveable { mutableStateOf(request.profileId) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var forward by remember { mutableStateOf(true) }
    val profile = id?.let(store::byId)
    // Inzwischen gelöscht: nichts mehr einzulernen.
    LaunchedEffect(profile) { if (id != null && profile == null) onClose() }
    fun goTo(next: Int) {
        if (next > steps.lastIndex) return onClose()
        forward = next > index
        index = next.coerceAtLeast(0)
    }
    val step = steps[index]
    val single = steps.size == 1
    BackHandler { if (index > 0 && step != OnboardingStep.Welcome) goTo(index - 1) else onClose() }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF14284A), Color(0xFF0B0E14))))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding(),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(300.dp)) {
                if (step != OnboardingStep.Welcome) {
                    TextButton(if (index == 0 || single) "Abbrechen" else "Zurück", back = index > 0 && !single) {
                        if (index == 0 || single) onClose() else goTo(index - 1)
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            if (!single && step != OnboardingStep.Welcome) ProgressDots(count = steps.size - 1, current = index)
            Spacer(Modifier.weight(1f))
            Box(Modifier.width(300.dp), contentAlignment = Alignment.CenterEnd) {
                val skippable = step != OnboardingStep.Name && step != OnboardingStep.Welcome && !single
                if (skippable) TextButton("Überspringen", next = true) { goTo(index + 1) }
            }
        }
        AnimatedContent(
            targetState = index,
            transitionSpec = {
                val dir = if (forward) 1 else -1
                (slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) { it / 3 * dir } + fadeIn(tween(220))) togetherWith
                    (slideOutHorizontally(tween(220)) { -it / 3 * dir } + fadeOut(tween(160)))
            },
            label = "onboarding",
            modifier = Modifier.fillMaxSize().padding(top = 72.dp),
        ) { shown ->
            val next = { goTo(shown + 1) }
            val current = id?.let(store::byId)
            when (steps[shown]) {
                OnboardingStep.Name -> NameStep(current, onNext = { name, nickname ->
                    if (current == null) id = store.add(name, nickname).id
                    else store.update(current.copy(name = name, nickname = nickname))
                    next()
                })
                OnboardingStep.Photo -> current?.let { PhotoStep(it, store, onNext = next) }
                OnboardingStep.Face -> current?.let { FaceStep(it, onNext = next) }
                OnboardingStep.Voice -> if (current != null && wake != null) VoiceStep(current, wake, onNext = next)
                OnboardingStep.Calendars -> current?.let { CalendarStep(it, store, onNext = next) }
                OnboardingStep.Welcome -> current?.let { WelcomeStep(it, onDone = onClose) }
            }
        }
    }
}

@Composable
private fun TextButton(label: String, back: Boolean = false, next: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.clip(CircleShape).pressable(onClick = onClick).padding(start = if (back) 6.dp else 18.dp, end = if (next) 6.dp else 18.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (back) Icon(painterResource(R.drawable.ic_chevron_left), null, tint = SetupBlue, modifier = Modifier.size(30.dp))
        Text(label, fontSize = 19.sp, color = SetupBlue)
        if (next) Icon(painterResource(R.drawable.ic_chevron_right), null, tint = SetupBlue, modifier = Modifier.size(30.dp))
    }
}

@Composable
private fun NameStep(profile: Profile?, onNext: (name: String, nickname: String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(profile?.name.orEmpty()) }
    var nickname by rememberSaveable { mutableStateOf(profile?.nickname.orEmpty()) }
    val draft = (profile ?: Profile("neu", "", ProfileColors.first())).copy(name = name, nickname = nickname)
    val ready = name.isNotBlank()
    SetupPageLayout(
        icon = { ProfileAvatar(draft, 104.dp) },
        title = if (profile == null) "Wer bist du?" else "Dein Name",
        description = "Und wie soll HeimDash dich nennen?",
        primary = if (ready) "Weiter" else null,
        onPrimary = { onNext(name, nickname) },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Field(name, { name = it.take(40) }, "Name", KeyboardType.Text)
            Field(nickname, { nickname = it.take(24) }, "Spitzname (optional)", KeyboardType.Text, onDone = { if (ready) onNext(name, nickname) })
            if (ready) {
                Text(
                    "„${greeting(LocalDateTime.now())}, ${draft.displayName}“",
                    fontSize = 17.sp, color = HdColors.TextSecondary, modifier = Modifier.padding(start = 8.dp, top = 4.dp),
                )
            }
        }
    }
}

/** Profilbild: Kamera, Galerie oder einfach die Initialen auf einer Farbe. */
@Composable
private fun PhotoStep(profile: Profile, store: ProfileStore, onNext: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var camera by remember { mutableStateOf(false) }
    var cropping by remember { mutableStateOf<Pair<Bitmap, Boolean>?>(null) }
    var failed by remember { mutableStateOf(false) }
    val cameraAllowed = rememberPermission(Manifest.permission.CAMERA)
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bitmap = withContext(Dispatchers.IO) { decodePicked(context, uri) }
            if (bitmap != null) cropping = bitmap to false else failed = true
        }
    }
    fun save(cropped: Bitmap) {
        scope.launch {
            val name = withContext(Dispatchers.IO) { ProfilePhotos.of(context).save(cropped) }
            store.byId(profile.id)?.let { store.update(it.copy(photo = name)) }
        }
    }

    cropping?.let { (bitmap, _) ->
        PhotoCropper(bitmap, onDone = { save(it); cropping = null }, onCancel = { cropping = null })
        return
    }
    if (camera) {
        PhotoCamera(onTaken = { camera = false; cropping = it to true }, onCancel = { camera = false })
        return
    }
    SetupPageLayout(
        icon = { ProfileAvatar(profile, 160.dp) },
        title = "Profilbild",
        description = "Ein Foto oder deine Initialen auf einer Farbe.",
        primary = "Weiter",
        onPrimary = onNext,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PillButton(R.drawable.ic_videocam, "Foto aufnehmen", highlighted = true, onClick = {
                    cameraAllowed.ensure { camera = true }
                })
                PillButton(R.drawable.ic_faces, "Aus Galerie", onClick = {
                    failed = false
                    pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                })
            }
            if (failed) Text("Das Bild ließ sich nicht öffnen.", fontSize = 15.sp, color = HdColors.Accent)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                ProfileColors.forEach { color ->
                    val selected = profile.photo == null && profile.color == color
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(color)
                            .border(3.dp, if (selected) Color.White else Color.Transparent, CircleShape)
                            .pressable(pressedScale = 0.88f) { store.update(profile.copy(color = color, photo = null)) },
                    )
                }
            }
            if (profile.photo != null) PillButton(null, "Foto entfernen", onClick = { store.update(profile.copy(photo = null)) })
        }
    }
}

/** Liest ein Bild aus dem Photo Picker, höchstens 2048 px, als Software-Bitmap zum Zuschneiden. */
private fun decodePicked(context: Context, uri: Uri): Bitmap? = runCatching {
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val longest = maxOf(info.size.width, info.size.height)
        if (longest > 2048) {
            val f = 2048f / longest
            decoder.setTargetSize((info.size.width * f).roundToInt(), (info.size.height * f).roundToInt())
        }
    }
}.getOrNull()

/**
 * Frontkamera mit runder Vorschau. Die Gesichtserkennung gibt die Kamera so lange ab. Das Foto kommt gespiegelt,
 * also so, wie man sich in der Vorschau gesehen hat.
 */
@Composable
private fun PhotoCamera(onTaken: (Bitmap) -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val identity = remember { FaceIdentity.of(context) }
    val preview = remember { Preview.Builder().build() }
    val capture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setResolutionStrategy(ResolutionStrategy(Size(1280, 960), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                    .build(),
            )
            .build()
    }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) {
        identity.holdCamera(true)
        var disposed = false
        var provider: ProcessCameraProvider? = null
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (disposed) return@addListener
            provider = runCatching { future.get() }.getOrNull()
            runCatching { provider?.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_FRONT_CAMERA, preview, capture) }
                .onFailure { problem = "Kamera lässt sich nicht starten" }
            if (provider == null) problem = "Kamera nicht verfügbar"
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            disposed = true
            provider?.unbind(preview, capture)
            identity.holdCamera(false)
        }
    }
    fun shoot() {
        if (busy) return
        busy = true
        capture.takePicture(ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val rotation = image.imageInfo.rotationDegrees
                val raw = image.toBitmap()
                image.close()
                val matrix = Matrix().apply {
                    postRotate(rotation.toFloat())
                    postScale(-1f, 1f)
                }
                onTaken(Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true))
            }

            override fun onError(exception: ImageCaptureException) {
                busy = false
                problem = "Foto fehlgeschlagen"
            }
        })
    }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        AndroidView(
            factory = { ctx ->
                PreviewView(ctx).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    preview.surfaceProvider = surfaceProvider
                }
            },
            modifier = Modifier.size(420.dp).clip(CircleShape).border(3.dp, Color.White.copy(alpha = 0.8f), CircleShape),
        )
        Spacer(Modifier.height(20.dp))
        Text(problem ?: "Gesicht in den Kreis", fontSize = 19.sp, color = if (problem != null) HdColors.Accent else HdColors.TextSecondary)
        Spacer(Modifier.height(28.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            PillButton(null, "Abbrechen", onClick = onCancel)
            PrimaryButton(if (busy) "Einen Moment …" else "Auslösen", ::shoot)
        }
    }
}

/** Ausschnitt wählen: Zwei Finger zoomen, einer verschiebt; gespeichert wird genau, was im Kreis liegt. */
@Composable
private fun PhotoCropper(bitmap: Bitmap, onDone: (Bitmap) -> Unit, onCancel: () -> Unit) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val box = 420.dp
    val px = with(LocalDensity.current) { box.toPx() }
    val base = px / min(bitmap.width, bitmap.height)
    var scale by remember(bitmap) { mutableFloatStateOf(1f) }
    var offset by remember(bitmap) { mutableStateOf(Offset.Zero) }
    fun clamp(o: Offset, s: Float): Offset {
        val maxX = (bitmap.width * base * s - px) / 2
        val maxY = (bitmap.height * base * s - px) / 2
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }
    fun topLeft(): Offset {
        val s = base * scale
        return Offset((px - bitmap.width * s) / 2 + offset.x, (px - bitmap.height * s) / 2 + offset.y)
    }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Canvas(
            Modifier
                .size(box)
                .clip(RoundedCornerShape(28.dp))
                .pointerInput(bitmap) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 4f)
                        offset = clamp(offset + pan, scale)
                    }
                },
        ) {
            val s = base * scale
            val tl = topLeft()
            drawImage(
                image,
                dstOffset = IntOffset(tl.x.roundToInt(), tl.y.roundToInt()),
                dstSize = IntSize((bitmap.width * s).roundToInt(), (bitmap.height * s).roundToInt()),
            )
            // Außerhalb des Kreises abdunkeln.
            val mask = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(Offset.Zero, size))
                addOval(Rect(Offset.Zero, size))
            }
            drawPath(mask, Color.Black.copy(alpha = 0.6f))
            drawCircle(Color.White.copy(alpha = 0.85f), size.minDimension / 2 - 1.5.dp.toPx(), style = Stroke(3.dp.toPx()))
        }
        Spacer(Modifier.height(20.dp))
        Text("Verschieben und zoomen", fontSize = 19.sp, color = HdColors.TextSecondary)
        Spacer(Modifier.height(28.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            PillButton(null, "Abbrechen", onClick = onCancel)
            PrimaryButton("Übernehmen", {
                val s = base * scale
                val tl = topLeft()
                val left = -tl.x / s / bitmap.width
                val top = -tl.y / s / bitmap.height
                val side = px / s
                onDone(ProfilePhotos.crop(bitmap, RectF(left, top, left + side / bitmap.width, top + side / bitmap.height)))
            })
        }
    }
}

@Composable
private fun FaceStep(profile: Profile, onNext: () -> Unit) {
    val context = LocalContext.current
    val identity = remember { FaceIdentity.of(context) }
    DisposableEffect(identity) { onDispose { identity.cancelEnrollment() } }
    val cameraAllowed = rememberPermission(Manifest.permission.CAMERA) { identity.refresh() }
    val loader = rememberModelLoader(identity.model::isReady) { identity.model.download(it) }
    val enrollment = identity.enrollment?.takeIf { it.profileId == profile.id }
    val enrolled = profile.id in identity.enrolled
    val (primary, action) = when {
        enrollment?.done == true -> "Weiter" to { identity.cancelEnrollment(); onNext() }
        enrollment != null -> null to {}
        loader.progress != null -> "Wird geladen … ${(loader.progress!! * 100).toInt()} %" to {}
        enrolled -> "Weiter" to onNext
        else -> "Gesicht einlernen" to {
            cameraAllowed.ensure { loader.withModel { identity.startEnrollment(profile.id) } }
        }
    }
    SetupPageLayout(
        icon = { IconTile(R.drawable.ic_person, listOf(Color(0xFF5BC8F5), Color(0xFF1E88C7)), 104.dp, done = enrolled) },
        title = "Gesicht",
        description = "Dann erkennt HeimDash dich und zeigt deine Ansicht.",
        primary = primary,
        onPrimary = action,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (enrollment != null) EnrollmentCard(identity, enrollment, profile.displayName)
            else if (enrolled) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PillButton(null, "Neu einlernen", onClick = { cameraAllowed.ensure { loader.withModel { identity.startEnrollment(profile.id) } } })
                    PillButton(null, "Löschen", onClick = { identity.forget(profile.id) })
                }
            }
            if (loader.failed) Text("Modell ließ sich nicht laden.", fontSize = 15.sp, color = HdColors.Accent)
            if (!loader.isReady && loader.progress == null && !enrolled) {
                Text(
                    "Lädt einmalig ${String.format(Locale.GERMANY, "%.1f MB", FaceModelFile.Bytes / 1_000_000.0)}.",
                    fontSize = 15.sp, color = HdColors.TextSecondary, textAlign = TextAlign.Center,
                )
            }
            if (enrolled && enrollment == null && !identity.settings.enabled) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Gesichtserkennung ist aus.", fontSize = 15.sp, color = HdColors.TextSecondary)
                    PillButton(null, "Einschalten", onClick = { identity.update(identity.settings.copy(enabled = true)) })
                }
            }
        }
    }
}

@Composable
private fun VoiceStep(profile: Profile, wake: WakeWordEngine, onNext: () -> Unit) {
    val context = LocalContext.current
    val speaker = remember { SpeakerIdentity.of(context) }
    DisposableEffect(speaker) { onDispose { speaker.cancelEnrollment() } }
    val micAllowed = rememberPermission(Manifest.permission.RECORD_AUDIO) { wake.refresh() }
    val loader = rememberModelLoader(speaker.model::isReady) { speaker.model.download(it) }
    val enrollment = speaker.enrollment?.takeIf { it.profileId == profile.id }
    val enrolled = profile.id in speaker.enrolled
    fun start() = micAllowed.ensure { loader.withModel { speaker.startEnrollment(profile.id, wake) } }
    val (primary, action) = when {
        enrollment?.done == true -> "Weiter" to { speaker.cancelEnrollment(); onNext() }
        enrollment != null -> null to {}
        loader.progress != null -> "Wird geladen … ${(loader.progress!! * 100).toInt()} %" to {}
        enrolled -> "Weiter" to onNext
        else -> "Stimme einlernen" to ::start
    }
    SetupPageLayout(
        icon = { IconTile(R.drawable.ic_mic, listOf(Color(0xFFB98CFF), Color(0xFF6A3DE8)), 104.dp, done = enrolled) },
        title = "Stimme",
        description = "Damit HeimDash beim Wakeword weiß, wer spricht.",
        primary = primary,
        onPrimary = action,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (enrollment != null) VoiceCard(speaker, enrollment)
            else if (enrolled) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PillButton(null, "Neu einlernen", onClick = ::start)
                    PillButton(null, "Löschen", onClick = { speaker.forget(profile.id) })
                }
            }
            if (loader.failed) Text("Modell ließ sich nicht laden.", fontSize = 15.sp, color = HdColors.Accent)
            if (!loader.isReady && loader.progress == null && !enrolled) {
                Text(
                    "Lädt einmalig ${String.format(Locale.GERMANY, "%.1f MB", SpeakerModelFile.Bytes / 1_000_000.0)}.",
                    fontSize = 15.sp, color = HdColors.TextSecondary, textAlign = TextAlign.Center,
                )
            }
            if (enrolled && enrollment == null && !speaker.enabled) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Stimmerkennung ist aus.", fontSize = 15.sp, color = HdColors.TextSecondary)
                    PillButton(null, "Einschalten", onClick = { speaker.enable(true) })
                }
            }
        }
    }
}

/** Ein Satz zum Vorlesen, Pegel und Aufnahmeknopf; dieselben Abläufe wie in den Einstellungen. */
@Composable
private fun VoiceCard(speaker: SpeakerIdentity, state: VoiceEnrollmentState) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.09f)).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (state.done) {
            Text("Stimme eingelernt", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            return@Column
        }
        Text("Satz ${state.sentence + 1} von ${state.total}, normal laut:", fontSize = 15.sp, color = HdColors.TextSecondary)
        Text("„${state.text.orEmpty()}“", fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
        val shown by animateFloatAsState(if (state.recording) speaker.level else 0f, label = "voiceLevel")
        Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(shown).clip(CircleShape).background(HdColors.TileOn))
        }
        state.message?.let { Text(it, fontSize = 15.sp, color = HdColors.Accent) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            when {
                state.recording -> PillButton(null, "Fertig gelesen", highlighted = true, onClick = speaker::finishRecording)
                state.working -> Text("Wird ausgewertet …", fontSize = 15.sp, color = HdColors.TextSecondary)
                else -> PillButton(R.drawable.ic_mic, "Aufnehmen", highlighted = true, onClick = speaker::startRecording)
            }
            PillButton(null, "Abbrechen", onClick = speaker::cancelEnrollment)
        }
    }
}

/** Welche Kalender nur dieser Person gehören; sie erscheinen nur, wenn sie angemeldet ist. */
@Composable
private fun CalendarStep(profile: Profile, store: ProfileStore, onNext: () -> Unit) {
    val calendars = remember(Calendars.accounts, Calendars.haCalendars) { Calendars.accounts.flatMap { it.calendars } + Calendars.haCalendars }
    SetupPageLayout(
        icon = { IconTile(R.drawable.ic_calendar_month, listOf(Color(0xFFFF6B6B), Color(0xFFE0313B)), 104.dp, done = profile.calendars.isNotEmpty()) },
        title = "Deine Kalender",
        description = "Nur sichtbar, wenn du angemeldet bist.",
        primary = "Weiter",
        onPrimary = onNext,
    ) {
        if (calendars.isEmpty()) {
            Text("Noch keine Kalender verbunden.", fontSize = 17.sp, color = HdColors.TextSecondary, textAlign = TextAlign.Center)
            return@SetupPageLayout
        }
        InsetGroup {
            calendars.forEachIndexed { i, source ->
                if (i > 0) GroupDivider(inset = 50.dp)
                val mine = source.id in profile.calendars
                val owner = store.profiles.firstOrNull { it.id != profile.id && source.id in it.calendars }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .pressable(pressedScale = 0.98f) { store.assignCalendar(source.id, if (mine) null else profile.id) }
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(14.dp).clip(CircleShape).background(source.color))
                    Spacer(Modifier.width(18.dp))
                    Column(Modifier.weight(1f)) {
                        Text(source.name, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        if (owner != null) Text("Gehört ${owner.displayName}", fontSize = 14.sp, color = HdColors.TextSecondary)
                    }
                    if (mine) CheckBadge(size = 26.dp) else Box(Modifier.size(26.dp).border(2.dp, Color.White.copy(alpha = 0.3f), CircleShape))
                }
            }
        }
    }
}

/** Abschluss: Der Avatar ploppt auf, bunte Punkte fliegen nach außen, dann die Begrüßung mit Spitzname. */
@Composable
private fun WelcomeStep(profile: Profile, onDone: () -> Unit) {
    val reduced = LocalReducedMotion.current
    val pop = remember { Animatable(if (reduced) 1f else 0f) }
    val burst = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (reduced) return@LaunchedEffect
        launch { pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 260f)) }
        delay(120)
        burst.animateTo(1f, tween(1200, easing = FastOutSlowInEasing))
    }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(380.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val b = burst.value
                if (b >= 1f) return@Canvas
                val r = size.minDimension / 2
                drawCircle(profile.color.copy(alpha = 0.5f * (1f - b)), r * (0.3f + 0.65f * b), style = Stroke(3.dp.toPx()))
                repeat(18) { i ->
                    val a = Math.toRadians(i * 20.0 + 10.0 * (i % 2))
                    val d = r * (0.3f + (0.55f + 0.15f * (i % 3)) * b)
                    val dot = Offset(center.x + d * cos(a).toFloat(), center.y + d * sin(a).toFloat())
                    drawCircle(ProfileColors[i % ProfileColors.size].copy(alpha = 1f - b), (6.dp.toPx()) * (1f - 0.5f * b), dot)
                }
            }
            ProfileAvatar(profile, 180.dp, Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value })
        }
        Text("${greeting(LocalDateTime.now())}, ${profile.displayName}!", fontSize = 40.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Text("HeimDash kennt dich jetzt.", fontSize = 19.sp, color = HdColors.TextSecondary)
        Spacer(Modifier.height(36.dp))
        PrimaryButton("Fertig", onDone, wide = true)
    }
}

/** Systemfreigabe mit erneuter Prüfung bei Rückkehr; nach einer Ablehnung führt [ensure] in die App-Einstellungen. */
private class PermissionGate(private val allowed: () -> Boolean, private val request: () -> Unit) {
    fun ensure(then: () -> Unit) = if (allowed()) then() else request()
}

@Composable
private fun rememberPermission(permission: String, onChanged: () -> Unit = {}): PermissionGate {
    val context = LocalContext.current
    var asked by remember { mutableStateOf(false) }
    var checks by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        checks++
        onPauseOrDispose { }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        checks++
        onChanged()
    }
    return remember(checks) {
        PermissionGate(
            allowed = { ContextCompat.checkSelfPermission(context, permission) == android.content.pm.PackageManager.PERMISSION_GRANTED },
            request = {
                if (!asked) {
                    asked = true
                    launcher.launch(permission)
                } else {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            },
        )
    }
}

/** Lädt ein Erkennungsmodell bei Bedarf einmalig und macht danach weiter. */
private class ModelLoader(private val scope: CoroutineScope, private val ready: () -> Boolean, private val download: suspend ((Float) -> Unit) -> Unit) {
    var progress by mutableStateOf<Float?>(null)
        private set
    var failed by mutableStateOf(false)
        private set
    private var stored by mutableIntStateOf(0)
    val isReady: Boolean get() = stored >= 0 && ready()

    fun withModel(then: () -> Unit) {
        if (ready()) return then()
        if (progress != null) return
        failed = false
        progress = 0f
        scope.launch {
            try {
                download { progress = it }
                stored++
                then()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = true
            } finally {
                progress = null
            }
        }
    }
}

@Composable
private fun rememberModelLoader(ready: () -> Boolean, download: suspend ((Float) -> Unit) -> Unit): ModelLoader {
    val scope = rememberCoroutineScope()
    return remember { ModelLoader(scope, ready, download) }
}
