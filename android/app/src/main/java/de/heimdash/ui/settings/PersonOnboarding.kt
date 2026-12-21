package de.heimdash.ui.settings

import de.heimdash.AppLanguage

import de.heimdash.tr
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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.annotation.DrawableRes
import kotlinx.coroutines.flow.collectLatest
import de.heimdash.data.MusicService
import de.heimdash.data.MusicServices
import de.heimdash.data.spotify.Spotify
import de.heimdash.data.ytmusic.DirectMusic
import de.heimdash.ui.music.MusicServiceIcon
import de.heimdash.ui.music.SpotifyConnect
import de.heimdash.ui.music.YouTubeLogin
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
internal enum class OnboardingStep { Name, Photo, Face, Voice, Music, Calendars, Welcome }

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
 * „Lerne dich kennen“ im Stil der Einrichtung: ein Thema pro Seite, oben Zurück und Fortschritt, unten rechts immer
 * der Knopf zum nächsten Schritt; Wischen blättert. Die Person entsteht mit dem ersten Schritt, alles danach ist freiwillig.
 */
@Composable
private fun PersonOnboarding(request: OnboardingRequest, wake: WakeWordEngine?, onClose: () -> Unit) {
    val context = LocalContext.current
    val store = remember { ProfileStore.of(context) }
    val faces = remember { FaceIdentity.of(context) }
    val speaker = remember { SpeakerIdentity.of(context) }
    val steps = remember(request, wake) { request.steps.filter { it != OnboardingStep.Voice || wake != null } }
    var id by rememberSaveable { mutableStateOf(request.profileId) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var forward by remember { mutableStateOf(true) }
    var musicConnecting by remember { mutableStateOf<MusicService?>(null) }
    val profile = id?.let(store::byId)
    var name by rememberSaveable { mutableStateOf(profile?.name.orEmpty()) }
    var nickname by rememberSaveable { mutableStateOf(profile?.nickname.orEmpty()) }
    // Inzwischen gelöscht: nichts mehr einzulernen.
    LaunchedEffect(profile) { if (id != null && profile == null) onClose() }
    fun goTo(next: Int) {
        if (next > steps.lastIndex) return onClose()
        musicConnecting = null
        forward = next > index
        index = next.coerceAtLeast(0)
    }
    val step = steps[index]
    val accountLogin = step == OnboardingStep.Music && musicConnecting != null
    val single = steps.size == 1
    fun saveName() {
        val current = id?.let(store::byId)
        if (current == null) id = store.add(name, nickname).id
        else store.update(current.copy(name = name, nickname = nickname))
        goTo(index + 1)
    }
    // Rechts unten: „Weiter“, sobald etwas eingerichtet ist, sonst „Überspringen“.
    val done = when (step) {
        OnboardingStep.Name -> name.isNotBlank()
        OnboardingStep.Photo, OnboardingStep.Welcome -> true
        OnboardingStep.Face -> profile != null && profile.id in faces.enrolled
        OnboardingStep.Voice -> profile != null && profile.id in speaker.enrolled
        OnboardingStep.Calendars -> profile?.calendars?.isNotEmpty() == true
        OnboardingStep.Music -> profile != null && (DirectMusic.accountNameFor(profile.id) != null || Spotify.accountNameFor(profile.id) != null)
    }
    val next: (() -> Unit)? = when {
        step == OnboardingStep.Welcome -> onClose
        step == OnboardingStep.Name -> if (done) ::saveName else null
        else -> { { goTo(index + 1) } }
    }
    val nextLabel = when {
        step == OnboardingStep.Welcome || single -> tr(R.string.cmn_done)
        done -> tr(R.string.cmn_next)
        else -> tr(R.string.cmn_skip)
    }
    BackHandler { if (index > 0 && step != OnboardingStep.Welcome) goTo(index - 1) else onClose() }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF14284A), Color(0xFF0B0E14))))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()

    ) {
        if (!accountLogin) Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(300.dp)) {
                if (step != OnboardingStep.Welcome) {
                    TextButton(if (index == 0 || single) tr(R.string.cmn_cancel) else tr(R.string.set_back), back = index > 0 && !single) {
                        if (index == 0 || single) onClose() else goTo(index - 1)
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            if (!single && step != OnboardingStep.Welcome) ProgressDots(count = steps.size - 1, current = index)
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(300.dp))
        }
        AnimatedContent(
            targetState = index,
            transitionSpec = {
                val dir = if (forward) 1 else -1
                (slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) { it / 3 * dir } + fadeIn(tween(220))) togetherWith
                    (slideOutHorizontally(tween(220)) { -it / 3 * dir } + fadeOut(tween(160)))
            },
            label = "onboarding",
            modifier = Modifier.fillMaxSize().padding(top = if (accountLogin) 0.dp else 72.dp, bottom = if (accountLogin) 0.dp else 84.dp),
        ) { shown ->
            val current = id?.let(store::byId)
            when (steps[shown]) {
                OnboardingStep.Name -> NameStep(current, name, nickname, { name = it.take(40) }, { nickname = it.take(24) }, onDone = { if (name.isNotBlank()) saveName() })
                OnboardingStep.Photo -> current?.let { PhotoStep(it, store) }
                OnboardingStep.Face -> current?.let { FaceStep(it) }
                OnboardingStep.Voice -> if (current != null && wake != null) VoiceStep(current, wake)
                OnboardingStep.Calendars -> current?.let { CalendarStep(it, store) }
                OnboardingStep.Music -> current?.let { MusicStep(it, musicConnecting) { musicConnecting = it } }
                OnboardingStep.Welcome -> current?.let { WelcomeStep(it) }
            }
        }
        if (next != null && !accountLogin) {
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 40.dp, bottom = 16.dp)) {
                PrimaryButton(nextLabel, next)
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
private fun NameStep(
    profile: Profile?,
    name: String,
    nickname: String,
    onName: (String) -> Unit,
    onNickname: (String) -> Unit,
    onDone: () -> Unit,
) {
    val draft = (profile ?: Profile("neu", "", ProfileColors.first())).copy(name = name, nickname = nickname)
    SetupPageLayout(
        icon = { ProfileAvatar(draft, 104.dp) },
        title = if (profile == null) tr(R.string.onb_who_are_you) else tr(R.string.onb_your_name),
        description = tr(R.string.onb_name_q),
        primary = null,
        onPrimary = {},
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            LabeledField(tr(R.string.onb_full_name)) { Field(name, onName, tr(R.string.onb_name), KeyboardType.Text) }
            LabeledField(tr(R.string.onb_nickname)) { Field(nickname, onNickname, tr(R.string.cmn_optional), KeyboardType.Text, onDone = onDone) }
            if (name.isNotBlank()) {
                Text(
                    "„${greeting(LocalDateTime.now())}, ${draft.displayName}“",
                    fontSize = 17.sp, color = HdColors.TextSecondary, modifier = Modifier.padding(start = 8.dp, top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun LabeledField(label: String, field: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary, modifier = Modifier.padding(start = 8.dp))
        field()
    }
}

/** Profilbild: erst „Foto“ oder „Farbe“, beim Foto dann Kamera oder Galerie mit Zuschnitt. */
@Composable
private fun PhotoStep(profile: Profile, store: ProfileStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var camera by remember { mutableStateOf(false) }
    var cropping by remember { mutableStateOf<Pair<Bitmap, Boolean>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var mode by rememberSaveable { mutableIntStateOf(if (profile.photo != null) 0 else 1) }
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
        title = tr(R.string.onb_profile_picture),
        description = tr(R.string.onb_picture_text),
        primary = null,
        onPrimary = {},
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(22.dp), horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Segmented(listOf(tr(R.string.onb_photo), tr(R.string.onb_color)), mode, onSelect = { mode = it })
            if (mode == 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PillButton(R.drawable.ic_videocam, tr(R.string.onb_take_photo), highlighted = true, onClick = {
                        cameraAllowed.ensure { camera = true }
                    })
                    PillButton(R.drawable.ic_faces, tr(R.string.onb_gallery), onClick = {
                        failed = false
                        pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    })
                }
                if (failed) Text(tr(R.string.onb_image_failed), fontSize = 15.sp, color = HdColors.Accent)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    ProfileColors.forEach { color ->
                        val selected = profile.photo == null && profile.color == color
                        Box(
                            Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(color)
                                .border(3.dp, if (selected) Color.White else Color.Transparent, CircleShape)
                                .pressable(pressedScale = 0.88f) { store.update(profile.copy(color = color, photo = null)) },
                        )
                    }
                }
            }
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
        de.heimdash.data.PrivacyState.report("photo", de.heimdash.data.PrivacySensor.Camera, tr(R.string.onb_profile_photo), true)
        var disposed = false
        var provider: ProcessCameraProvider? = null
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (disposed) return@addListener
            provider = runCatching { future.get() }.getOrNull()
            runCatching { provider?.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_FRONT_CAMERA, preview, capture) }
                .onFailure { problem = tr(R.string.onb_camera_failed) }
            if (provider == null) problem = tr(R.string.onb_camera_unavailable)
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            disposed = true
            provider?.unbind(preview, capture)
            identity.holdCamera(false)
            de.heimdash.data.PrivacyState.report("photo", de.heimdash.data.PrivacySensor.Camera, tr(R.string.onb_profile_photo), false)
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
                problem = tr(R.string.onb_photo_failed)
            }
        })
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    // Vorschau so groß, dass die Knöpfe darunter immer ganz sichtbar bleiben.
    val box = minOf(420.dp, maxHeight - 140.dp).coerceAtLeast(200.dp)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        AndroidView(
            factory = { ctx ->
                PreviewView(ctx).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    preview.surfaceProvider = surfaceProvider
                }
            },
            modifier = Modifier.size(box).clip(CircleShape).pressable(onClick = ::shoot).border(3.dp, Color.White.copy(alpha = 0.8f), CircleShape),
        )
        problem?.let {
            Spacer(Modifier.height(14.dp))
            Text(it, fontSize = 17.sp, color = HdColors.Accent)
        }
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            PillButton(null, tr(R.string.cmn_cancel), onClick = onCancel)
            PrimaryButton(if (busy) tr(R.string.onb_moment) else tr(R.string.onb_shoot), ::shoot)
        }
    }
    }
}

/** Ausschnitt wählen: Zwei Finger zoomen, einer verschiebt; gespeichert wird genau, was im Kreis liegt. */
@Composable
private fun PhotoCropper(bitmap: Bitmap, onDone: (Bitmap) -> Unit, onCancel: () -> Unit) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    val box = minOf(420.dp, maxHeight - 140.dp).coerceAtLeast(200.dp)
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
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(36.dp)) {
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
        // Vorschau in Avatar-Größe, so wie das Bild später oben rechts erscheint.
        Canvas(Modifier.size(96.dp).clip(CircleShape)) {
            val f = size.minDimension / px
            val s = base * scale * f
            val tl = topLeft() * f
            drawImage(
                image,
                dstOffset = IntOffset(tl.x.roundToInt(), tl.y.roundToInt()),
                dstSize = IntSize((bitmap.width * s).roundToInt(), (bitmap.height * s).roundToInt()),
            )
        }
        }
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            PillButton(null, tr(R.string.cmn_cancel), onClick = onCancel)
            PrimaryButton(tr(R.string.onb_apply), {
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
}

@Composable
private fun FaceStep(profile: Profile) {
    val context = LocalContext.current
    val identity = remember { FaceIdentity.of(context) }
    DisposableEffect(identity) { onDispose { identity.cancelEnrollment() } }
    val cameraAllowed = rememberPermission(Manifest.permission.CAMERA) { identity.refresh() }
    val loader = rememberModelLoader(identity.model::isReady) { identity.model.download(it) }
    val enrollment = identity.enrollment?.takeIf { it.profileId == profile.id }
    val enrolled = profile.id in identity.enrolled
    val (primary, action) = when {
        enrollment != null || enrolled -> null to {}
        loader.progress != null -> tr(R.string.onb_loading_pct, (loader.progress!! * 100).toInt()) to {}
        else -> tr(R.string.onb_enroll_face) to {
            cameraAllowed.ensure { loader.withModel { identity.startEnrollment(profile.id) } }
        }
    }
    SetupPageLayout(
        icon = { IconTile(R.drawable.ic_person, listOf(Color(0xFF5BC8F5), Color(0xFF1E88C7)), 104.dp, done = enrolled) },
        title = tr(R.string.onb_face),
        description = tr(R.string.onb_face_text),
        primary = primary,
        onPrimary = action,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (enrollment != null) EnrollmentCard(identity, enrollment, profile.displayName)
            else if (enrolled) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PillButton(null, tr(R.string.onb_reenroll), onClick = { cameraAllowed.ensure { loader.withModel { identity.startEnrollment(profile.id) } } })
                    PillButton(null, tr(R.string.cmn_delete), onClick = { identity.forget(profile.id) }, destructive = true)
                }
            }
            if (loader.failed) Text(tr(R.string.onb_model_failed), fontSize = 15.sp, color = HdColors.Accent)
            if (!loader.isReady && loader.progress == null && !enrolled) {
                Text(
                    tr(R.string.onb_downloads_once, String.format(AppLanguage.locale, "%.1f MB", FaceModelFile.Bytes / 1_000_000.0)),
                    fontSize = 15.sp, color = HdColors.TextSecondary, textAlign = TextAlign.Center,
                )
            }
            if (enrolled && enrollment == null && !identity.settings.enabled) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(tr(R.string.onb_face_off), fontSize = 15.sp, color = HdColors.TextSecondary)
                    PillButton(null, tr(R.string.onb_turn_on), onClick = { identity.update(identity.settings.copy(enabled = true)) })
                }
            }
        }
    }
}

@Composable
private fun VoiceStep(profile: Profile, wake: WakeWordEngine) {
    val context = LocalContext.current
    val speaker = remember { SpeakerIdentity.of(context) }
    DisposableEffect(speaker) { onDispose { speaker.cancelEnrollment() } }
    val micAllowed = rememberPermission(Manifest.permission.RECORD_AUDIO) { wake.refresh() }
    val loader = rememberModelLoader(speaker.model::isReady) { speaker.model.download(it) }
    val enrollment = speaker.enrollment?.takeIf { it.profileId == profile.id }
    val enrolled = profile.id in speaker.enrolled
    fun start() = micAllowed.ensure { loader.withModel { speaker.startEnrollment(profile.id, wake) } }
    val (primary, action) = when {
        enrollment != null || enrolled -> null to {}
        loader.progress != null -> tr(R.string.onb_loading_pct, (loader.progress!! * 100).toInt()) to {}
        else -> tr(R.string.onb_enroll_voice) to ::start
    }
    SetupPageLayout(
        icon = { IconTile(R.drawable.ic_mic, listOf(Color(0xFFB98CFF), Color(0xFF6A3DE8)), 104.dp, done = enrolled) },
        title = tr(R.string.onb_voice),
        description = tr(R.string.onb_voice_text),
        primary = primary,
        onPrimary = action,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (enrollment != null) VoiceCard(speaker, enrollment)
            else if (enrolled) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PillButton(null, tr(R.string.onb_reenroll), onClick = ::start)
                    PillButton(null, tr(R.string.cmn_delete), onClick = { speaker.forget(profile.id) }, destructive = true)
                }
            }
            if (loader.failed) Text(tr(R.string.onb_model_failed), fontSize = 15.sp, color = HdColors.Accent)
            if (!loader.isReady && loader.progress == null && !enrolled) {
                Text(
                    tr(R.string.onb_downloads_once, String.format(AppLanguage.locale, "%.1f MB", SpeakerModelFile.Bytes / 1_000_000.0)),
                    fontSize = 15.sp, color = HdColors.TextSecondary, textAlign = TextAlign.Center,
                )
            }
            if (enrolled && enrollment == null && !speaker.enabled) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(tr(R.string.onb_voice_off), fontSize = 15.sp, color = HdColors.TextSecondary)
                    PillButton(null, tr(R.string.onb_turn_on), onClick = { speaker.enable(true) })
                }
            }
        }
    }
}

/** Ein Satz zum Vorlesen, reagierende Wellen und Aufnahmeknopf; nach dem Satz endet die Aufnahme von selbst. */
@Composable
private fun VoiceCard(speaker: SpeakerIdentity, state: VoiceEnrollmentState) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.09f)).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (state.done) {
            Text(tr(R.string.onb_voice_enrolled), fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            return@Column
        }
        Text(tr(R.string.onb_sentence_of, state.sentence + 1, state.total), fontSize = 15.sp, color = HdColors.TextSecondary)
        Text("„${state.text.orEmpty()}“", fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold)
        VoiceWaves({ speaker.level }, state.recording, Modifier.fillMaxWidth().height(88.dp))
        state.message?.let { Text(it, fontSize = 15.sp, color = HdColors.Accent) }
        when {
            state.recording -> PillButton(null, tr(R.string.onb_done_reading), onClick = speaker::finishRecording)
            state.working -> Text(tr(R.string.onb_evaluating), fontSize = 15.sp, color = HdColors.TextSecondary)
            else -> PillButton(R.drawable.ic_mic, tr(R.string.onb_record), highlighted = true, onClick = speaker::startRecording)
        }
    }
}

/**
 * Drei überlagerte Wellen, deren Höhe dem Mikrofonpegel folgt; in Ruhe atmen sie nur leicht. Pegel und Phase werden
 * erst beim Zeichnen gelesen, die Animation löst also keine Neukomposition aus.
 */
@Composable
private fun VoiceWaves(level: () -> Float, active: Boolean, modifier: Modifier) {
    val phase = rememberInfiniteTransition(label = "waves").animateFloat(
        0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "phase",
    )
    val amplitude = remember { Animatable(0f) }
    LaunchedEffect(active) {
        snapshotFlow { if (active) level() else 0f }.collectLatest { amplitude.animateTo(it, spring(dampingRatio = 0.7f, stiffness = 320f)) }
    }
    val path = remember { Path() }
    val waves = remember {
        listOf(
            Triple(Color(0xFFB98CFF), 1.6f, 1.0f),
            Triple(Color(0xFF6AB8FF), 2.3f, -1.4f),
            Triple(Color(0xFFFF8AC8), 3.1f, 1.9f),
        )
    }
    Canvas(modifier) {
        val a = 0.06f + 0.94f * amplitude.value.coerceIn(0f, 1f)
        val p = phase.value
        val mid = size.height / 2
        val step = 3.dp.toPx()
        waves.forEachIndexed { k, (color, frequency, speed) ->
            path.reset()
            var x = 0f
            while (x <= size.width) {
                val t = x / size.width
                // An den Rändern flach, in der Mitte am höchsten.
                val envelope = sin(Math.PI * t).toFloat()
                val y = mid + envelope * a * mid * (0.95f - 0.2f * k) * sin(t * frequency * 2 * Math.PI.toFloat() + p * speed + k)
                if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                x += step
            }
            drawPath(path, color.copy(alpha = 0.85f - 0.2f * k), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

/** Welche Kalender nur dieser Person gehören; sie erscheinen nur, wenn sie angemeldet ist. */
@Composable
private fun CalendarStep(profile: Profile, store: ProfileStore) {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { Calendars.refresh() }
    LifecycleResumeEffect(Unit) {
        Calendars.refresh()
        onPauseOrDispose { }
    }
    val calendars = remember(Calendars.accounts, Calendars.haCalendars, Calendars.subscriptions) { Calendars.allCalendars }
    SetupPageLayout(
        icon = { IconTile(R.drawable.ic_calendar_month, listOf(Color(0xFFFF6B6B), Color(0xFFE0313B)), 104.dp, done = profile.calendars.isNotEmpty()) },
        title = tr(R.string.onb_your_calendars),
        description = tr(R.string.onb_calendars_text),
        primary = null,
        onPrimary = {},
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr(R.string.onb_calendar_note), fontSize = 15.sp, color = HdColors.TextSecondary)
            PillButton(R.drawable.ic_add, tr(R.string.onb_add_calendar_account), onClick = {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_ADD_ACCOUNT).putExtra(Settings.EXTRA_AUTHORITIES, arrayOf(android.provider.CalendarContract.AUTHORITY)))
                }
            }, highlighted = true)
            if (!Calendars.granted) PillButton(null, tr(R.string.onb_allow_calendar), onClick = { permission.launch(Manifest.permission.READ_CALENDAR) })
            else PillButton(null, tr(R.string.onb_sync_calendars), onClick = Calendars::syncNow)
        }
        Spacer(Modifier.height(16.dp))
        if (calendars.isEmpty()) {
            Text(tr(R.string.onb_no_calendars), fontSize = 17.sp, color = HdColors.TextSecondary, textAlign = TextAlign.Center)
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
                        if (owner != null) Text(tr(R.string.onb_belongs_to, owner.displayName), fontSize = 14.sp, color = HdColors.TextSecondary)
                    }
                    if (mine) CheckBadge(size = 26.dp) else Box(Modifier.size(26.dp).border(2.dp, Color.White.copy(alpha = 0.3f), CircleShape))
                }
            }
        }
    }
}

/**
 * Musikkonten dieser Person. Solange der Schritt offen ist, zeigen und speichern die Dienste das Konto dieser Person;
 * danach gilt wieder das Konto der angemeldeten.
 */
@Composable
private fun MusicStep(profile: Profile, connecting: MusicService?, onConnecting: (MusicService?) -> Unit) {
    DisposableEffect(profile.id) {
        MusicServices.switchTo(profile.id)
        onDispose { MusicServices.followActive() }
    }
    when (connecting) {
        MusicService.YouTubeMusic -> return YouTubeLogin(onDone = { onConnecting(null) }, Modifier.fillMaxSize().padding(horizontal = 24.dp))
        MusicService.Spotify -> return SpotifyConnect(onDone = { onConnecting(null) }, Modifier.fillMaxSize().padding(horizontal = 32.dp))
        MusicService.MusicAssistant, null -> Unit
    }
    // Music Assistant gehört dem ganzen Haushalt und hat kein Konto pro Person.
    val personal = MusicService.entries.filter { it != MusicService.MusicAssistant }
    SetupPageLayout(
        icon = { IconTile(R.drawable.ic_music_note, musicColors, 104.dp, done = personal.any { it.connected }) },
        title = tr(R.string.onb_your_music),
        description = tr(R.string.onb_music_text),
        primary = null,
        onPrimary = {},
    ) {
        InsetGroup {
            personal.forEachIndexed { i, service ->
                if (i > 0) GroupDivider(inset = 84.dp)
                MusicServiceRow(service, onConnect = { onConnecting(service) })
            }
        }
    }
}

/** Was eine Person eingerichtet hat, für den Abschluss. */
private class SetUpItem(val label: String, val color: Color, val icon: @Composable () -> Unit)

/**
 * Abschluss: Das Profilbild ploppt in der Mitte auf, dann erscheint ringsum nacheinander, was eingerichtet wurde
 * (Gesicht, Stimme, Kalender, Musik), jeweils mit einer Leitung zur Mitte.
 */
@Composable
private fun WelcomeStep(profile: Profile) {
    val context = LocalContext.current
    val reduced = LocalReducedMotion.current
    val items = remember(profile.id) {
        val faces = FaceIdentity.of(context)
        val voices = SpeakerIdentity.of(context)
        val calendars = Calendars.allCalendars.filter { it.id in profile.calendars }
        buildList {
            if (profile.id in faces.enrolled) add(SetUpItem(tr(R.string.onb_face), Color(0xFF1E88C7)) { ItemIcon(R.drawable.ic_person) })
            if (profile.id in voices.enrolled) add(SetUpItem(tr(R.string.onb_voice), Color(0xFF6A3DE8)) { ItemIcon(R.drawable.ic_mic) })
            calendars.forEach { add(SetUpItem(it.name, it.color) { ItemIcon(R.drawable.ic_calendar_month) }) }
            if (DirectMusic.accountNameFor(profile.id) != null) add(SetUpItem("YouTube Music", Color(0xFF2A2A2A)) { MusicServiceIcon(MusicService.YouTubeMusic, 40.dp) })
            if (Spotify.accountNameFor(profile.id) != null) add(SetUpItem("Spotify", Color(0xFF2A2A2A)) { MusicServiceIcon(MusicService.Spotify, 40.dp) })
        }.take(8)
    }
    val pop = remember { Animatable(if (reduced) 1f else 0f) }
    val shown = remember { Animatable(if (reduced) items.size.toFloat() else 0f) }
    LaunchedEffect(Unit) {
        if (reduced) return@LaunchedEffect
        pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 260f))
        shown.animateTo(items.size.toFloat(), tween(380 * items.size, easing = LinearEasing))
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val wide = maxWidth >= 900.dp
        val orbit = minOf(if (wide) maxWidth * 0.5f else maxWidth - 48.dp, maxHeight - if (wide) 24.dp else 180.dp, 560.dp).coerceAtLeast(260.dp)
        val texts = @Composable {
            Column(horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally) {
                Text("${greeting(LocalDateTime.now())}, ${profile.displayName}!", fontSize = 40.sp, fontWeight = FontWeight.Bold, textAlign = if (wide) TextAlign.Start else TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Text(tr(R.string.onb_knows_you), fontSize = 19.sp, color = HdColors.TextSecondary)
            }
        }
        val circle = @Composable { Orbit(profile, items, orbit, pop.value, { shown.value }) }
        if (wide) {
            Row(Modifier.fillMaxSize().padding(horizontal = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { texts() }
                circle()
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                circle()
                Spacer(Modifier.height(16.dp))
                texts()
            }
        }
    }
}

@Composable
private fun ItemIcon(@DrawableRes icon: Int) = Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(30.dp))

@Composable
private fun Orbit(profile: Profile, items: List<SetUpItem>, size: Dp, pop: Float, shown: () -> Float) {
    val ring = size * 0.36f
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        fun angle(i: Int) = Math.toRadians(i * 360.0 / items.size.coerceAtLeast(1) - 90.0)
        Canvas(Modifier.fillMaxSize()) {
            val r = ring.toPx()
            // Leise Welle vom Avatar nach außen, solange noch nichts erscheint.
            drawCircle(profile.color.copy(alpha = 0.35f * (1f - pop * 0.6f)), r * (0.45f + 0.2f * pop), style = Stroke(2.dp.toPx()))
            items.forEachIndexed { i, item ->
                val t = (shown() - i).coerceIn(0f, 1f)
                if (t <= 0f) return@forEachIndexed
                val a = angle(i)
                val end = Offset(center.x + r * cos(a).toFloat() * t, center.y + r * sin(a).toFloat() * t)
                drawLine(item.color.copy(alpha = 0.6f), center, end, 3.dp.toPx(), StrokeCap.Round)
            }
        }
        items.forEachIndexed { i, item ->
            val a = angle(i)
            val visible by remember { derivedStateOf { shown() >= i + 0.6f } }
            val scale by animateFloatAsState(if (visible) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow), label = "item")
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .offset(x = ring * cos(a).toFloat(), y = ring * sin(a).toFloat() + 14.dp)
                    .width(120.dp)
                    .graphicsLayer { scaleX = scale; scaleY = scale; alpha = scale.coerceIn(0f, 1f) },
            ) {
                Box(Modifier.size(60.dp).clip(CircleShape).background(item.color), contentAlignment = Alignment.Center) { item.icon() }
                Spacer(Modifier.height(6.dp))
                Text(item.label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
        ProfileAvatar(profile, size * 0.34f, Modifier.graphicsLayer { scaleX = pop; scaleY = pop })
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
