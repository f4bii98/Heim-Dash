package de.heimdash.ui.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import de.heimdash.R
import de.heimdash.identity.voice.SpeakerIdentity
import de.heimdash.ui.components.pressable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.heimdash.assistant.wake.WakeWordEngine
import de.heimdash.data.Profile
import de.heimdash.data.ProfileStore
import de.heimdash.identity.EnrollmentState
import de.heimdash.identity.FaceIdentity
import de.heimdash.identity.FaceModelFile
import de.heimdash.identity.FaceStrictness
import de.heimdash.ui.launcher.ProfileAvatar
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Personen: wer im Haushalt wohnt (anlegen, bearbeiten, löschen, Reihenfolge), dazu Gesichts- und Stimmerkennung
 * mit Kamera, Modellen, Strenge und Einlernen pro Profil. Eine Person öffnet ihre eigene Seite.
 */
@Composable
internal fun PeopleSettings(wake: WakeWordEngine) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val identity = remember { FaceIdentity.of(context) }
    val profiles = remember { ProfileStore.of(context) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var onboarding by remember { mutableStateOf<OnboardingRequest?>(null) }
    onboarding?.let { PersonOnboardingDialog(it, wake, onClose = { onboarding = null }) }
    editing?.let(profiles::byId)?.let { person ->
        BackHandler { editing = null }
        PersonDetail(person, profiles, onOpen = { onboarding = OnboardingRequest(person.id, it) }, onBack = { editing = null })
        return
    }
    HouseholdSection(profiles, onOpen = { editing = it }, onAdd = { onboarding = OnboardingRequest(null) })
    // Nach Rückkehr aus den Android-Einstellungen Kamerafreigabe neu prüfen.
    var checks by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        checks++
        identity.refresh()
        onPauseOrDispose { }
    }
    // Die Vorschau gibt es nur hier: Verlassen der Seite bricht das Einlernen ab.
    DisposableEffect(identity) { onDispose { identity.cancelEnrollment() } }

    val camera = remember(checks) { identity.cameraAllowed() }
    var askedForCamera by remember { mutableStateOf(false) }
    val requestCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        checks++
        identity.refresh()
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

    var downloading by remember { mutableStateOf<Float?>(null) }
    var failed by remember { mutableStateOf(false) }
    var stored by remember { mutableIntStateOf(0) }
    val ready = remember(stored, checks) { identity.model.isReady() }
    fun download(then: () -> Unit = {}) {
        if (downloading != null) return
        failed = false
        downloading = 0f
        scope.launch {
            try {
                identity.model.download { downloading = it }
                stored++
                then()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = true
            } finally {
                downloading = null
            }
        }
    }
    fun withModel(then: () -> Unit) = if (ready) then() else download(then)

    val settings = identity.settings
    Section("Gesichtserkennung") {
        Text(
            "Erkennt auf dem Tablet, wer davorsteht, und wählt das passende Profil. Bei mehreren oder unbekannten " +
                "Personen und wenn niemand da ist, erscheint die Haushaltsansicht. Die Kamera läuft nur, solange " +
                "HeimDash zu sehen ist; oben erscheint dann ein Hinweis.",
            fontSize = 15.sp, color = HdColors.TextSecondary,
        )
        val on = settings.enabled && camera
        Segmented(listOf("Aus", "An"), if (on) 1 else 0, onSelect = { index ->
            val enable = index == 1
            if (enable && !camera) return@Segmented allowCamera()
            if (enable) withModel { identity.update(identity.settings.copy(enabled = true)) }
            else identity.update(settings.copy(enabled = false))
        })
        if (!camera) Text("Braucht die Kamera. Erlaube sie unten unter „Kamera“.", fontSize = 15.sp, color = HdColors.Accent)
        else if (settings.enabled && identity.enrolled.isEmpty()) {
            Text("Noch niemand eingelernt. Lerne unten mindestens eine Person ein.", fontSize = 15.sp, color = HdColors.Accent)
        }
        identity.problem?.let { Text(it, fontSize = 15.sp, color = HdColors.Accent) }
        Text(
            "Eine Bequemlichkeit, keine sichere Anmeldung: Ein Foto kann die Kamera täuschen.",
            fontSize = 13.sp, color = HdColors.TextSecondary,
        )
    }

    Section("Kamera und Modell") {
        StatusRow("Kamera", if (camera) "Erlaubt" else "Nicht erlaubt", ok = camera) {
            if (!camera) PillButton(null, "Erlauben", highlighted = true, onClick = ::allowCamera)
        }
        val progress = downloading
        val (status, ok) = when {
            progress != null -> "Wird geladen … ${(progress * 100).toInt()} %" to null
            ready -> "Auf dem Tablet" to true
            failed -> "Laden fehlgeschlagen" to false
            else -> "Noch nicht geladen (${String.format(Locale.GERMANY, "%.1f MB", FaceModelFile.Bytes / 1_000_000.0)})" to false
        }
        StatusRow("Modell", status, ok) {
            if (!ready) PillButton(null, if (failed) "Erneut laden" else "Laden", highlighted = true, onClick = { download { identity.refresh() } })
        }
        Text(
            "Das Modell SFace aus dem OpenCV Model Zoo (Apache 2.0) wird einmalig von GitHub geladen. Erkannt und " +
                "verglichen wird nur auf dem Tablet, es gehen keine Bilder ins Internet.",
            fontSize = 13.sp, color = HdColors.TextSecondary,
        )
    }

    Section("Genauigkeit") {
        val levels = FaceStrictness.entries
        Segmented(levels.map { it.label }, levels.indexOf(settings.strictness), onSelect = {
            identity.update(settings.copy(strictness = levels[it]))
        })
        Text(
            when (settings.strictness) {
                FaceStrictness.Lenient -> "Erkennt auch bei schlechtem Licht, verwechselt aber eher ähnliche Gesichter."
                FaceStrictness.Normal -> "Ausgewogen. Gewechselt wird erst nach drei sicheren Treffern."
                FaceStrictness.Strict -> "Verwechselt selten, zeigt dafür öfter die Haushaltsansicht."
            },
            fontSize = 15.sp, color = HdColors.TextSecondary,
        )
    }

    Section("Gesichter") {
        if (identity.outdated) {
            Text("Das Gesichtsmodell hat sich geändert. Bitte alle Personen neu einlernen.", fontSize = 15.sp, color = HdColors.Accent)
        }
        val enrollment = identity.enrollment
        if (enrollment != null) {
            val profile = profiles.profiles.firstOrNull { it.id == enrollment.profileId }
            EnrollmentCard(identity, enrollment, profile?.name.orEmpty())
        }
        InsetGroup {
            profiles.profiles.forEachIndexed { i, profile ->
                if (i > 0) GroupDivider(inset = 78.dp)
                PersonRow(
                    profile,
                    samples = identity.enrolled[profile.id],
                    busy = enrollment != null && !enrollment.done,
                    onEnroll = {
                        if (!camera) allowCamera() else withModel { identity.startEnrollment(profile.id) }
                    },
                    onForget = { identity.forget(profile.id) },
                )
            }
        }
        Text(
            "Gespeichert werden nur Merkmale, verschlüsselt auf diesem Tablet, keine Bilder. Löschen entfernt sie sofort.",
            fontSize = 13.sp, color = HdColors.TextSecondary,
        )
    }

    VoiceIdentitySettings(wake, checks)
}

@Composable
private fun PersonRow(profile: Profile, samples: Int?, busy: Boolean, onEnroll: () -> Unit, onForget: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        ProfileAvatar(profile, 44.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(profile.name, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(
                if (samples != null) "Eingelernt ($samples Aufnahmen)" else "Nicht eingelernt",
                fontSize = 15.sp, color = if (samples != null) HdColors.TileOn else HdColors.TextSecondary,
            )
        }
        if (!busy) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (samples != null) PillButton(null, "Löschen", onClick = onForget)
                PillButton(null, if (samples != null) "Neu einlernen" else "Einlernen", highlighted = samples == null, onClick = onEnroll)
            }
        }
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
                    Text(state.hint, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    Text("${state.count} von ${state.target} Aufnahmen", fontSize = 15.sp, color = HdColors.TextSecondary)
                    val shown by animateFloatAsState(state.count / state.target.toFloat(), label = "enroll")
                    Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(shown).clip(CircleShape).background(HdColors.TileOn))
                    }
                    Text(
                        "Etwa eine Armlänge Abstand und gutes Licht von vorn. Wer meist eine Brille trägt, lernt mit Brille ein.",
                        fontSize = 13.sp, color = HdColors.TextSecondary,
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton(null, if (state.done) "Fertig" else "Abbrechen", highlighted = state.done, onClick = identity::cancelEnrollment)
        }
    }
}

/** Alle Personen in ihrer Reihenfolge; antippen öffnet die Person. */
@Composable
private fun HouseholdSection(profiles: ProfileStore, onOpen: (String) -> Unit, onAdd: () -> Unit) {
    val context = LocalContext.current
    val identity = remember { FaceIdentity.of(context) }
    val speaker = remember { SpeakerIdentity.of(context) }
    Section("Haushalt") {
        if (profiles.profiles.isEmpty()) {
            Text("Noch niemand angelegt.", fontSize = 15.sp, color = HdColors.TextSecondary)
        } else {
            InsetGroup {
                profiles.profiles.forEachIndexed { i, person ->
                    if (i > 0) GroupDivider(inset = 84.dp)
                    Row(
                        Modifier.fillMaxWidth().pressable(pressedScale = 0.98f) { onOpen(person.id) }.padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ProfileAvatar(person, 50.dp)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(person.name, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                personSummary(person, person.id in identity.enrolled, person.id in speaker.enrolled),
                                fontSize = 15.sp, color = if (person.fromDemo) HdColors.Accent else HdColors.TextSecondary,
                            )
                        }
                        Icon(painterResource(R.drawable.ic_chevron_right), null, tint = HdColors.TextSecondary, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
        Row { PillButton(R.drawable.ic_add, "Person hinzufügen", highlighted = true, onClick = onAdd) }
    }
}

private fun personSummary(person: Profile, face: Boolean, voice: Boolean): String {
    if (person.fromDemo) return "Beispielname, bitte anpassen"
    return listOfNotNull(
        "Hauptperson".takeIf { person.admin },
        person.nickname.takeIf { it.isNotBlank() }?.let { "„$it“" },
        "Gesicht".takeIf { face },
        "Stimme".takeIf { voice },
    ).joinToString(" · ").ifEmpty { "Noch nichts eingelernt" }
}

/** Seite einer Person: Name, Bild, Erkennung, Kalender, Rolle, Reihenfolge und Löschen. */
@Composable
private fun PersonDetail(person: Profile, profiles: ProfileStore, onOpen: (List<OnboardingStep>) -> Unit, onBack: () -> Unit) {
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
        Text("Alle Personen", fontSize = 18.sp, color = SetupBlue)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        ProfileAvatar(person, 96.dp, Modifier.pressable(pressedScale = 0.92f) { onOpen(listOf(OnboardingStep.Photo)) })
        Spacer(Modifier.width(22.dp))
        Column(Modifier.weight(1f)) {
            Text(person.displayName, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            if (person.admin) Text("Hauptperson", fontSize = 16.sp, color = HdColors.TextSecondary)
        }
        PillButton(null, "Bild ändern", onClick = { onOpen(listOf(OnboardingStep.Photo)) })
    }

    Section("Name") {
        Field(name, { name = it.take(40); saveNames() }, "Name", KeyboardType.Text)
        Field(nickname, { nickname = it.take(24); saveNames() }, "Spitzname (optional)", KeyboardType.Text)
        Text("So spricht HeimDash dich an, etwa in der Begrüßung.", fontSize = 13.sp, color = HdColors.TextSecondary)
    }

    Section("Erkennung") {
        val face = identity.enrolled[person.id]
        val voice = speaker.enrolled[person.id]
        RecognitionRow("Gesicht", face != null, onTeach = { onOpen(listOf(OnboardingStep.Face)) }, onForget = { identity.forget(person.id) })
        RecognitionRow("Stimme", voice != null, onTeach = { onOpen(listOf(OnboardingStep.Voice)) }, onForget = { speaker.forget(person.id) })
    }

    Section("Kalender") {
        val count = person.calendars.size
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (count == 0) "Keine eigenen Kalender" else if (count == 1) "1 eigener Kalender" else "$count eigene Kalender",
                fontSize = 17.sp, modifier = Modifier.weight(1f),
            )
            PillButton(null, "Auswählen", onClick = { onOpen(listOf(OnboardingStep.Calendars)) })
        }
    }

    Section("Haushalt") {
        val index = profiles.profiles.indexOfFirst { it.id == person.id }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!person.admin) PillButton(null, "Zur Hauptperson machen", onClick = { profiles.makeAdmin(person.id) })
            if (index > 0) PillButton(R.drawable.ic_expand_less, "Nach oben", onClick = { profiles.move(person.id, -1) })
            if (index < profiles.profiles.lastIndex) PillButton(R.drawable.ic_expand_more, "Nach unten", onClick = { profiles.move(person.id, 1) })
        }
        PillButton(null, "Alles noch mal durchgehen", onClick = { onOpen(OnboardingStep.entries.toList()) })
    }

    var confirm by remember(person.id) { mutableStateOf(false) }
    Section(null) {
        if (!confirm) {
            Row { PillButton(null, "Person löschen", onClick = { confirm = true }) }
        } else {
            Text("${person.name} löschen? Bild, Gesicht und Stimme werden mit entfernt.", fontSize = 17.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.clip(CircleShape).background(HdColors.Accent).pressable { profiles.remove(person.id); onBack() }.padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Text("Löschen", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
                PillButton(null, "Abbrechen", onClick = { confirm = false })
            }
        }
    }
}

@Composable
private fun RecognitionRow(label: String, enrolled: Boolean, onTeach: () -> Unit, onForget: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(
                if (enrolled) "Eingelernt" else "Nicht eingelernt",
                fontSize = 15.sp, color = if (enrolled) HdColors.TileOn else HdColors.TextSecondary,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (enrolled) PillButton(null, "Löschen", onClick = onForget)
            PillButton(null, if (enrolled) "Neu einlernen" else "Einlernen", highlighted = !enrolled, onClick = onTeach)
        }
    }
}
