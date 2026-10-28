package de.heimdash.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.assistant.wake.WakeWordEngine
import de.heimdash.data.ProfileStore
import de.heimdash.identity.voice.SpeakerIdentity
import de.heimdash.identity.voice.SpeakerModelFile
import de.heimdash.identity.voice.VoiceEnrollmentState
import de.heimdash.ui.launcher.ProfileAvatar
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale

/** Stimmerkennung: Schalter, Modell und Einlernen pro Profil mit vorgegebenen Sätzen und Pegelanzeige. */
@Composable
internal fun VoiceIdentitySettings(wake: WakeWordEngine, checks: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val speaker = remember { SpeakerIdentity.of(context) }
    val profiles = remember { ProfileStore.of(context) }
    // Die Aufnahme gibt es nur hier: Verlassen der Seite bricht das Einlernen ab und gibt das Mikrofon frei.
    DisposableEffect(speaker) { onDispose { speaker.cancelEnrollment() } }
    val mic = remember(checks) { wake.micAllowed() }

    var downloading by remember { mutableStateOf<Float?>(null) }
    var failed by remember { mutableStateOf(false) }
    var stored by remember { mutableIntStateOf(0) }
    val ready = remember(stored, checks) { speaker.model.isReady() }
    fun withModel(then: () -> Unit) {
        if (ready) return then()
        if (downloading != null) return
        failed = false
        downloading = 0f
        scope.launch {
            try {
                speaker.model.download { downloading = it }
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

    Section("Stimmerkennung") {
        Text(
            "Erkennt beim Wakeword an der Stimme, wer spricht. Ein erkanntes Gesicht hat Vorrang; ohne Gesicht " +
                "entscheidet die Stimme nur bei einem sicheren Treffer, sonst fragt HeimDash nach dem Profil.",
            fontSize = 15.sp, color = HdColors.TextSecondary,
        )
        val on = speaker.enabled && mic
        Segmented(listOf("Aus", "An"), if (on) 1 else 0, onSelect = { index ->
            val enable = index == 1
            if (enable && !mic) return@Segmented
            if (enable) withModel { speaker.enable(true) } else speaker.enable(false)
        })
        when {
            !mic -> Text("Braucht das Mikrofon. Erlaube es unter „Sprache“.", fontSize = 15.sp, color = HdColors.Accent)
            !wake.settings.enabled -> Text("Wirkt nur mit eingeschaltetem Wakeword (unter „Sprache“).", fontSize = 15.sp, color = HdColors.Accent)
            speaker.enabled && speaker.enrolled.isEmpty() -> Text("Noch keine Stimme eingelernt.", fontSize = 15.sp, color = HdColors.Accent)
        }
        val progress = downloading
        val (status, ok) = when {
            progress != null -> "Wird geladen … ${(progress * 100).toInt()} %" to null
            ready -> "Auf dem Tablet" to true
            failed -> "Laden fehlgeschlagen" to false
            else -> "Noch nicht geladen (${String.format(Locale.GERMANY, "%.1f MB", SpeakerModelFile.Bytes / 1_000_000.0)})" to false
        }
        StatusRow("Modell", status, ok) {
            if (!ready) PillButton(null, if (failed) "Erneut laden" else "Laden", highlighted = true, onClick = { withModel { } })
        }
        Text(
            "Sprechermodell ERes2Net von 3D-Speaker (Apache 2.0) in der Fassung von sherpa-onnx, einmalig von GitHub " +
                "geladen. Ausgewertet werden nur die etwa 2 s um das Wakeword, auf dem Tablet; Audio wird nicht gespeichert.",
            fontSize = 13.sp, color = HdColors.TextSecondary,
        )
    }

    Section("Stimmen") {
        if (speaker.outdated) {
            Text("Das Sprechermodell hat sich geändert. Bitte alle Stimmen neu einlernen.", fontSize = 15.sp, color = HdColors.Accent)
        }
        val enrollment = speaker.enrollment
        if (enrollment != null) {
            val name = profiles.profiles.firstOrNull { it.id == enrollment.profileId }?.name.orEmpty()
            VoiceEnrollmentCard(speaker, enrollment, name)
        }
        InsetGroup {
            profiles.profiles.forEachIndexed { i, profile ->
                if (i > 0) GroupDivider(inset = 78.dp)
                val samples = speaker.enrolled[profile.id]
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    ProfileAvatar(profile, 44.dp)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(profile.name, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (samples != null) "Stimme eingelernt" else "Stimme nicht eingelernt",
                            fontSize = 15.sp, color = if (samples != null) HdColors.TileOn else HdColors.TextSecondary,
                        )
                    }
                    if (enrollment == null || enrollment.done) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (samples != null) PillButton(null, "Löschen", onClick = { speaker.forget(profile.id) })
                            PillButton(
                                null, if (samples != null) "Neu einlernen" else "Einlernen", highlighted = samples == null,
                                onClick = { if (mic) withModel { speaker.startEnrollment(profile.id, wake) } },
                            )
                        }
                    }
                }
            }
        }
        Text(
            "Gespeichert werden nur Merkmale der Stimme, verschlüsselt auf diesem Tablet, keine Aufnahmen. " +
                "Eine Bequemlichkeit, keine sichere Anmeldung: Eine Aufnahme der Stimme kann täuschen.",
            fontSize = 13.sp, color = HdColors.TextSecondary,
        )
    }
}

/** Vorgegebener Satz, Pegel und Aufnahmeknopf; nach dem letzten Satz ist die Stimme eingelernt. */
@Composable
private fun VoiceEnrollmentCard(speaker: SpeakerIdentity, state: VoiceEnrollmentState, name: String) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.09f)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(if (state.done) "Stimme von $name ist eingelernt" else "Stimme von $name einlernen", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        if (!state.done) {
            Text("Satz ${state.sentence + 1} von ${state.total}. Normal laut vorlesen, etwa eine Armlänge entfernt:", fontSize = 15.sp, color = HdColors.TextSecondary)
            Text("„${state.text.orEmpty()}“", fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            val shown by animateFloatAsState(if (state.recording) speaker.level else 0f, label = "voiceLevel")
            Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(shown).clip(CircleShape).background(HdColors.TileOn))
            }
            state.message?.let { Text(it, fontSize = 15.sp, color = HdColors.Accent) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            when {
                state.done -> PillButton(null, "Fertig", highlighted = true, onClick = speaker::cancelEnrollment)
                state.recording -> PillButton(null, "Fertig gelesen", highlighted = true, onClick = speaker::finishRecording)
                state.working -> Text("Wird ausgewertet …", fontSize = 15.sp, color = HdColors.TextSecondary)
                else -> PillButton(null, "Aufnehmen", highlighted = true, onClick = speaker::startRecording)
            }
            if (!state.done) PillButton(null, "Abbrechen", onClick = speaker::cancelEnrollment)
        }
    }
}
