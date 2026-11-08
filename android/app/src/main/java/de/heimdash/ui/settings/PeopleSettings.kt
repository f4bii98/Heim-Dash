package de.heimdash.ui.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.heimdash.R
import de.heimdash.assistant.wake.WakeWordEngine
import de.heimdash.data.Profile
import de.heimdash.data.ProfileStore
import de.heimdash.identity.EnrollmentState
import de.heimdash.identity.FaceIdentity
import de.heimdash.identity.FaceModelFile
import de.heimdash.identity.FaceStrictness
import de.heimdash.identity.voice.SpeakerIdentity
import de.heimdash.identity.voice.SpeakerModelFile
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable
import de.heimdash.ui.launcher.ProfileAvatar
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale
import de.heimdash.ui.theme.Inter

/**
 * Personen: oben die Liste des Haushalts, darunter die Schalter für Gesichts- und Stimmerkennung und eingeklappt die
 * Feineinstellungen. Eine Person öffnet ihre eigene Seite; Einlernen läuft im Onboarding-Ablauf.
 */
@Composable
internal fun PeopleSettings(wake: WakeWordEngine) {
    val context = LocalContext.current
    val profiles = remember { ProfileStore.of(context) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var onboarding by remember { mutableStateOf<OnboardingRequest?>(null) }
    onboarding?.let { PersonOnboardingDialog(it, wake, onClose = { onboarding = null }) }
    editing?.let(profiles::byId)?.let { person ->
        BackHandler { editing = null }
        PersonDetail(person, profiles, onOpen = { onboarding = OnboardingRequest(person.id, listOf(it)) }, onBack = { editing = null })
        return
    }
    HouseholdList(profiles, onOpen = { editing = it }, onAdd = { onboarding = OnboardingRequest(null) })
    RecognitionSwitches(wake)
}

@Composable
private fun HouseholdList(profiles: ProfileStore, onOpen: (String) -> Unit, onAdd: () -> Unit) {
    val context = LocalContext.current
    val identity = remember { FaceIdentity.of(context) }
    val speaker = remember { SpeakerIdentity.of(context) }
    PeopleGroup(null, footnote = "Nur auf diesem Tablet gespeichert.") {
        profiles.profiles.forEach { person ->
            Row(
                Modifier.fillMaxWidth().pressable(pressedScale = 0.98f) { onOpen(person.id) }.padding(horizontal = 22.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProfileAvatar(person, 44.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(person.name, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (person.nickname.isNotBlank()) {
                            Text("  ${person.nickname}", fontSize = 17.sp, color = HdColors.TextSecondary, maxLines = 1)
                        }
                    }
                    if (person.fromDemo) Text("Name anpassen", fontSize = 14.sp, color = HdColors.Accent)
                }
                if (person.id in identity.enrolled) StatusIcon(R.drawable.ic_person, "Gesicht eingelernt")
                if (person.id in speaker.enrolled) StatusIcon(R.drawable.ic_mic, "Stimme eingelernt")
                Spacer(Modifier.width(8.dp))
                Icon(painterResource(R.drawable.ic_chevron_right), null, tint = HdColors.TextSecondary, modifier = Modifier.size(20.dp))
            }
            PeopleDivider(inset = 82.dp)
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).pressable(pressedScale = 0.98f, onClick = onAdd).padding(horizontal = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_add), null, tint = SetupBlue, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Text("Person hinzufügen", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = SetupBlue)
        }
    }
}

@Composable
private fun StatusIcon(icon: Int, description: String) {
    Icon(painterResource(icon), contentDescription = description, tint = HdColors.TextSecondary, modifier = Modifier.padding(start = 8.dp).size(20.dp))
}

/** Gesichts- und Stimmerkennung an/aus; Modellzeilen nur, solange etwas zu tun ist. Strenge unter „Erweitert“. */
@Composable
private fun RecognitionSwitches(wake: WakeWordEngine) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val identity = remember { FaceIdentity.of(context) }
    val speaker = remember { SpeakerIdentity.of(context) }
    // Nach Rückkehr aus den Android-Einstellungen Freigaben neu prüfen.
    var checks by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        checks++
        identity.refresh()
        onPauseOrDispose { }
    }
    val camera = remember(checks) { identity.cameraAllowed() }
    val mic = remember(checks) { wake.micAllowed() }
    var askedForCamera by remember { mutableStateOf(false) }
    val requestCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        checks++
        identity.refresh()
    }
    val requestMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        checks++
        wake.refresh()
    }
    fun allowCamera() {
        // Nach einer Ablehnung zeigt Android keinen Dialog mehr; dann zu den App-Einstellungen.
        if (!askedForCamera) {
            askedForCamera = true
            requestCamera.launch(Manifest.permission.CAMERA)
        } else {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    // Modelle: je ein Ladezustand, damit beide Zeilen unabhängig Fortschritt und Fehler zeigen.
    var faceLoading by remember { mutableStateOf<Float?>(null) }
    var faceFailed by remember { mutableStateOf(false) }
    var voiceLoading by remember { mutableStateOf<Float?>(null) }
    var voiceFailed by remember { mutableStateOf(false) }
    var stored by remember { mutableIntStateOf(0) }
    val faceReady = remember(stored, checks) { identity.model.isReady() }
    val voiceReady = remember(stored, checks) { speaker.model.isReady() }
    fun loadFace(then: () -> Unit = {}) {
        if (faceReady) return then()
        if (faceLoading != null) return
        faceFailed = false
        faceLoading = 0f
        scope.launch {
            try {
                identity.model.download { faceLoading = it }
                stored++
                identity.refresh()
                then()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                faceFailed = true
            } finally {
                faceLoading = null
            }
        }
    }
    fun loadVoice(then: () -> Unit = {}) {
        if (voiceReady) return then()
        if (voiceLoading != null) return
        voiceFailed = false
        voiceLoading = 0f
        scope.launch {
            try {
                speaker.model.download { voiceLoading = it }
                stored++
                then()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                voiceFailed = true
            } finally {
                voiceLoading = null
            }
        }
    }

    val settings = identity.settings
    PeopleGroup("Erkennung", footnote = "Modelle: SFace (OpenCV) und 3D-Speaker, Apache 2.0") {
        PeopleToggle(
            "Gesichtserkennung", settings.enabled && camera,
            onChange = { on ->
                when {
                    !on -> identity.update(settings.copy(enabled = false))
                    !camera -> allowCamera()
                    else -> loadFace { identity.update(identity.settings.copy(enabled = true)) }
                }
            },
            value = when {
                !camera -> "Braucht die Kamera"
                identity.problem != null -> identity.problem
                identity.outdated -> "Neu einlernen"
                else -> null
            },
            error = !camera || identity.problem != null || identity.outdated,
        )
        ModelRow(faceLoading, faceFailed, faceReady, needed = settings.enabled, bytes = FaceModelFile.Bytes, onLoad = { loadFace() })
        PeopleDivider()
        PeopleToggle(
            "Stimmerkennung", speaker.enabled && mic,
            onChange = { on ->
                when {
                    !on -> speaker.enable(false)
                    !mic -> requestMic.launch(Manifest.permission.RECORD_AUDIO)
                    else -> loadVoice { speaker.enable(true) }
                }
            },
            value = when {
                !mic -> "Braucht das Mikrofon"
                !wake.settings.enabled -> "Braucht das Wakeword"
                speaker.outdated -> "Neu einlernen"
                else -> null
            },
            error = !mic || !wake.settings.enabled || speaker.outdated,
        )
        ModelRow(voiceLoading, voiceFailed, voiceReady, needed = speaker.enabled, bytes = SpeakerModelFile.Bytes, onLoad = { loadVoice() })
    }

    var advanced by rememberSaveable { mutableStateOf(false) }
    PeopleGroup(null) {
        val turn by animateFloatAsState(if (advanced) 90f else 0f, label = "advanced")
        PeopleLine("Erweitert", onClick = { advanced = !advanced }) {
            Icon(painterResource(R.drawable.ic_chevron_right), null, tint = HdColors.TextSecondary, modifier = Modifier.size(20.dp).rotate(turn))
        }
        AnimatedVisibility(advanced) {
            Column {
                PeopleDivider()
                val levels = FaceStrictness.entries
                PeopleLine("Gesicht: Genauigkeit", onClick = null) {
                    Segmented(levels.map { it.label }, levels.indexOf(settings.strictness), onSelect = {
                        identity.update(identity.settings.copy(strictness = levels[it]))
                    })
                }
            }
        }
    }
}

/** Modellstatus nur bei Bedarf: während des Ladens, nach einem Fehler oder wenn die Erkennung an ist, das Modell aber fehlt. */
@Composable
private fun ModelRow(progress: Float?, failed: Boolean, ready: Boolean, needed: Boolean, bytes: Long, onLoad: () -> Unit) {
    if (ready || (progress == null && !failed && !needed)) return
    PeopleDivider()
    val value = when {
        progress != null -> "Wird geladen … ${(progress * 100).toInt()} %"
        failed -> "Laden fehlgeschlagen"
        else -> "Fehlt (${String.format(Locale.GERMANY, "%.1f MB", bytes / 1_000_000.0)})"
    }
    PeopleLine("Modell", onClick = null) {
        Text(value, fontSize = 17.sp, color = if (progress == null) HdColors.Accent else HdColors.TextSecondary, maxLines = 1)
        if (progress == null) PillButton(null, if (failed) "Erneut laden" else "Laden", highlighted = true, onClick = onLoad)
    }
}

/** Seite einer Person: Bild, Name, Spitzname, Erkennung, Kalender, Haushalt und ganz unten Löschen. */
@Composable
private fun PersonDetail(person: Profile, profiles: ProfileStore, onOpen: (OnboardingStep) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val identity = remember { FaceIdentity.of(context) }
    val speaker = remember { SpeakerIdentity.of(context) }
    var name by remember(person.id) { mutableStateOf(person.name) }
    var nickname by remember(person.id) { mutableStateOf(person.nickname) }
    fun saveNames() {
        if (name.isNotBlank()) profiles.update(person.copy(name = name, nickname = nickname))
    }

    Row(
        Modifier.clip(CircleShape).pressable(onClick = onBack).padding(end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_chevron_left), null, tint = SetupBlue, modifier = Modifier.size(28.dp))
        Text("Personen", fontSize = 18.sp, color = SetupBlue)
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        ProfileAvatar(person, 120.dp, Modifier.pressable(pressedScale = 0.92f) { onOpen(OnboardingStep.Photo) })
        Text(
            "Bild ändern", fontSize = 16.sp, color = SetupBlue,
            modifier = Modifier.clip(CircleShape).pressable { onOpen(OnboardingStep.Photo) }.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }

    PeopleGroup(null) {
        PeopleTextRow("Name", name, "Erforderlich", onValue = { name = it.take(40); saveNames() })
        PeopleDivider()
        PeopleTextRow("Spitzname", nickname, "Optional", onValue = { nickname = it.take(24); saveNames() })
    }

    PeopleGroup(null) {
        val face = person.id in identity.enrolled
        val voice = person.id in speaker.enrolled
        PeopleValue("Gesicht", if (face) "Eingelernt" else "Einlernen", highlight = !face) { onOpen(OnboardingStep.Face) }
        PeopleDivider()
        PeopleValue("Stimme", if (voice) "Eingelernt" else "Einlernen", highlight = !voice) { onOpen(OnboardingStep.Voice) }
        PeopleDivider()
        val count = person.calendars.size
        PeopleValue("Kalender", if (count == 0) "Keine" else count.toString()) { onOpen(OnboardingStep.Calendars) }
        PeopleDivider()
        // Eigene Musikkonten: gelten, sobald diese Person angemeldet ist.
        val music = remember(person.id, de.heimdash.data.ytmusic.DirectMusic.accountName, de.heimdash.data.spotify.Spotify.accountName) {
            listOfNotNull(
                de.heimdash.data.ytmusic.DirectMusic.accountNameFor(person.id)?.let { "YouTube Music" },
                de.heimdash.data.spotify.Spotify.accountNameFor(person.id)?.let { "Spotify" },
            ).joinToString(", ").ifEmpty { "Verbinden" }
        }
        PeopleValue("Musik", music, highlight = music == "Verbinden") { onOpen(OnboardingStep.Music) }
    }

    PeopleGroup(null) {
        PeopleToggle("Hauptperson", person.admin, onChange = { if (it) profiles.makeAdmin(person.id) })
        if (profiles.profiles.size > 1) {
            val index = profiles.profiles.indexOfFirst { it.id == person.id }
            PeopleDivider()
            PeopleLine("Reihenfolge", onClick = null) {
                ArrowButton(R.drawable.ic_expand_less, "Nach oben", enabled = index > 0) { profiles.move(person.id, -1) }
                ArrowButton(R.drawable.ic_expand_more, "Nach unten", enabled = index < profiles.profiles.lastIndex) { profiles.move(person.id, 1) }
            }
        }
    }

    var confirm by remember(person.id) { mutableStateOf(false) }
    PeopleGroup(null) {
        if (!confirm) {
            DangerRow("Person löschen") { confirm = true }
        } else {
            DangerRow("${person.displayName} endgültig löschen") {
                profiles.remove(person.id)
                onBack()
            }
            PeopleDivider()
            PeopleLine("Abbrechen", onClick = { confirm = false }) {}
        }
    }
}

@Composable
private fun ArrowButton(icon: Int, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = if (enabled) 0.16f else 0.06f))
            .then(if (enabled) Modifier.pressable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), description, tint = if (enabled) Color.White else HdColors.TextSecondary.copy(alpha = 0.4f), modifier = Modifier.size(24.dp))
    }
}

/*
 * Zeilen im Stil der iOS-Einstellungen, passend zu den Zeilen der Spracheinstellungen. Bewusst privat und mit
 * eigenem Präfix, damit sie sich beim Zusammenführen nicht mit gleichartigen Komponenten überschneiden.
 */

@Composable
private fun PeopleGroup(title: String?, footnote: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (title != null) Text(title.uppercase(), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary, modifier = Modifier.padding(start = 6.dp))
        Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp)).padding(vertical = 4.dp)) { content() }
        if (footnote != null) Text(footnote, fontSize = 13.sp, color = HdColors.TextSecondary, modifier = Modifier.padding(horizontal = 6.dp))
    }
}

@Composable
private fun PeopleDivider(inset: androidx.compose.ui.unit.Dp = 22.dp) = GroupDivider(inset = inset)

@Composable
private fun PeopleLine(title: String, onClick: (() -> Unit)?, trailing: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .then(if (onClick != null) Modifier.pressable(pressedScale = 0.98f, onClick = onClick) else Modifier)
            .padding(horizontal = 22.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
        trailing()
    }
}

/** Wert mit Pfeil; [highlight] zeigt einen offenen Schritt in Blau. */
@Composable
private fun PeopleValue(title: String, value: String, highlight: Boolean = false, onClick: () -> Unit) =
    PeopleLine(title, onClick) {
        Text(value, fontSize = 17.sp, color = if (highlight) SetupBlue else HdColors.TextSecondary, maxLines = 1)
        Icon(painterResource(R.drawable.ic_chevron_right), null, tint = HdColors.TextSecondary, modifier = Modifier.size(20.dp))
    }

@Composable
private fun PeopleToggle(title: String, checked: Boolean, onChange: (Boolean) -> Unit, value: String? = null, error: Boolean = false) =
    PeopleLine(title, onClick = { onChange(!checked) }) {
        if (value != null) Text(value, fontSize = 17.sp, color = if (error) HdColors.Accent else HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val track by animateColorAsState(if (checked) HdColors.Lock else Color.White.copy(alpha = 0.18f), label = "switchTrack")
        val knob by animateDpAsState(if (checked) 22.dp else 2.dp, label = "switchKnob")
        Box(Modifier.width(52.dp).clip(CircleShape).background(track).padding(vertical = 2.dp)) {
            Box(Modifier.offset(x = knob).size(28.dp).clip(CircleShape).background(Color.White))
        }
    }

/** Titel links, Eingabe rechtsbündig wie in den iOS-Kontakten. */
@Composable
private fun PeopleTextRow(title: String, value: String, placeholder: String, onValue: (String) -> Unit) =
    PeopleLine(title, onClick = null) {
        BasicTextField(
            value = value,
            onValueChange = onValue,
            singleLine = true,
            textStyle = TextStyle(fontFamily = Inter, color = Color.White, fontSize = 18.sp, textAlign = TextAlign.End),
            cursorBrush = SolidColor(Color.White),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
            modifier = Modifier.weight(2f),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterEnd) {
                    if (value.isEmpty()) Text(placeholder, fontSize = 18.sp, color = HdColors.TextSecondary.copy(alpha = 0.6f))
                    inner()
                }
            },
        )
    }

@Composable
private fun DangerRow(title: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).pressable(pressedScale = 0.98f, onClick = onClick).padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = HdColors.Accent)
    }
}

/** Kameravorschau, Fortschritt und Hinweis; die Vorschau gibt es nur, solange eingelernt wird. */
@Composable
internal fun EnrollmentCard(identity: FaceIdentity, state: EnrollmentState, name: String) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.09f)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(if (state.done) "$name ist eingelernt" else "$name einlernen", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        if (!state.done) {
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                AndroidView(
                    factory = { ctx ->
                        PreviewView(ctx).apply {
                            // TextureView, damit die runden Ecken auch die Vorschau beschneiden.
                            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                            identity.attachPreview(surfaceProvider)
                        }
                    },
                    onRelease = { identity.attachPreview(null) },
                    modifier = Modifier.width(260.dp).aspectRatio(3f / 4f).clip(RoundedCornerShape(20.dp)),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val problem = identity.problem
                    Text(problem ?: state.hint, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = if (problem != null) HdColors.Accent else Color.Unspecified)
                    Text("${state.count} von ${state.target} Aufnahmen", fontSize = 15.sp, color = HdColors.TextSecondary)
                    val shown by animateFloatAsState(state.count / state.target.toFloat(), label = "enroll")
                    Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(shown).clip(CircleShape).background(HdColors.TileOn))
                    }
                    Text(
                        "Die Kamera nimmt automatisch auf. Kopf langsam leicht bewegen. Etwa eine Armlänge Abstand und Licht von vorn.",
                        fontSize = 13.sp, color = HdColors.TextSecondary,
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!state.done) {
                // Von Hand auslösen, falls die Automatik keine passende Kopfhaltung findet.
                if (identity.problem != null) PillButton(null, "Erneut versuchen", highlighted = true, onClick = { identity.startEnrollment(state.profileId) })
                else PillButton(R.drawable.ic_videocam, "Zusätzliche Aufnahme", highlighted = true, onClick = identity::captureNow)
            }
            PillButton(null, if (state.done) "Fertig" else "Abbrechen", highlighted = state.done, onClick = identity::cancelEnrollment)
        }
    }
}
