package de.heimdash.ui.settings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import de.heimdash.R
import de.heimdash.assistant.AndroidVoiceOutput
import de.heimdash.assistant.AssistantCoordinator
import de.heimdash.assistant.FeedbackMode
import de.heimdash.assistant.VoicePrefs
import de.heimdash.assistant.ai.AiAssistant
import de.heimdash.assistant.ai.AiModel
import de.heimdash.assistant.ai.AiPrefs
import de.heimdash.assistant.ai.AiToolbox
import de.heimdash.assistant.ai.AssistantExtensions
import de.heimdash.assistant.ai.DeviceAssistantCalendar
import de.heimdash.assistant.bench.AssistantBench
import de.heimdash.assistant.bench.BenchConfig
import de.heimdash.assistant.bench.BenchLog
import de.heimdash.assistant.bench.BenchMode
import de.heimdash.assistant.bench.BenchPhase
import de.heimdash.assistant.bench.BenchResult
import de.heimdash.assistant.bench.BenchSentences
import de.heimdash.assistant.stt.SherpaModel
import de.heimdash.assistant.stt.SherpaSpeechToText
import de.heimdash.assistant.stt.SpeechEngine
import de.heimdash.assistant.stt.WordMark
import de.heimdash.assistant.stt.WordScore
import de.heimdash.assistant.tts.NaturalVoice
import de.heimdash.assistant.tts.OpenAiTts
import de.heimdash.assistant.tts.PiperTts
import de.heimdash.assistant.tts.PiperVoice
import de.heimdash.assistant.tts.VoiceEngine
import de.heimdash.assistant.wake.WakeWordEngine
import de.heimdash.data.HomeState
import de.heimdash.data.ProfileStore
import de.heimdash.data.WeatherService
import de.heimdash.identity.ConversationIdentity
import de.heimdash.identity.PersonIdentity
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable
import de.heimdash.ui.launcher.AppId
import de.heimdash.ui.music.AssistantMusic
import de.heimdash.ui.theme.HdColors
import java.time.LocalDateTime

private val Good = Color(0xFF4CD486)

/** Eine wählbare Option; nur vorhandene (Modell geladen, Schlüssel da) werden angeboten. */
private class Choice(val label: String, val selected: Boolean, val onClick: () -> Unit)

/**
 * Testlabor für den Sprachassistenten, zum Selbermachen: links die Kombination aus Erkennung, KI und Stimme, rechts
 * Satz für Satz zum Vorlesen. Pro Kombination eine Runde durch alle [BenchSentences]; Aktionen laufen immer als
 * Trockenlauf. Ausgewertet wird nicht hier, sondern später am Mac aus dem Log ([BenchLog], scripts/assistant-bench.py).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AssistantBenchPage(home: HomeState, assistant: AssistantCoordinator, wake: WakeWordEngine, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onClose)
    val sherpa = remember { SherpaSpeechToText.of(context) }
    val piper = remember { PiperTts.of(context) }

    var speech by remember { mutableStateOf(VoicePrefs.speech(context)) }
    var tts by remember { mutableStateOf(VoicePrefs.tts(context)) }
    var aiModel by rememberSaveable { mutableStateOf(if (AiPrefs.hasKey(context)) AiPrefs.model(context) else null) }

    val openAiKey = !AiPrefs.openAiKey(context).isNullOrBlank()
    val anthropicKey = !AiPrefs.key(context).isNullOrBlank()

    // Erkennung und Stimme sind Einzelstücke mit großem Modell; sie folgen den Einstellungen, die hier umgestellt werden.
    fun sttLabel(engine: SpeechEngine, model: SherpaModel) = when (engine) {
        SpeechEngine.Android -> "Android"
        SpeechEngine.HeimDash -> model.label
        SpeechEngine.OpenAi -> "OpenAI"
    }
    fun ttsLabel(engine: VoiceEngine, voice: PiperVoice) = when (engine) {
        VoiceEngine.Android -> "Android"
        VoiceEngine.HeimDash -> if (piper.store.isReady(voice)) voice.label else "Android"
        VoiceEngine.OpenAi -> if (openAiKey) "OpenAI ${tts.openAi.label.substringBefore(" ·")}" else "Android"
    }

    val bench = remember {
        AssistantBench(
            listen = assistant::listenOnly,
            wake = wake,
            home = home,
            scope = scope,
            config = {
                val s = VoicePrefs.speech(context)
                val t = VoicePrefs.tts(context)
                // Fehlt die gewählte Stimme, spricht Android; so steht es dann auch im Log.
                BenchConfig(sttLabel(s.engine, s.model), aiModel, ttsLabel(t.engine, t.piper), BenchMode.LocalFirst, live = false, speak = true)
            },
            identify = { PersonIdentity.resolve(context) },
            ai = { who -> benchAssistant(context, home, aiModel, who) },
            hereRoomId = { VoicePrefs.hereRoom(context) },
            log = BenchLog.of(context),
            makeOutput = { onAudio ->
                AndroidVoiceOutput(
                    context, mode = { FeedbackMode.Speech }, voiceName = { VoicePrefs.voice(context) }, startTone = { false },
                    natural = { attributes -> NaturalVoice({ VoicePrefs.tts(context) }, piper, OpenAiTts { AiPrefs.openAiKey(context) }, attributes, onAudio) },
                    onAudioStart = onAudio,
                )
            },
        )
    }
    DisposableEffect(bench) {
        bench.attach()
        onDispose { bench.detach() }
    }
    val micAllowed = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    val wakeOn = wake.settings.enabled && micAllowed && wake.store.isReady(wake.settings.word)
    val busy = bench.phase != BenchPhase.Idle
    val total = BenchSentences.All.size

    // Welche Sätze mit der gewählten Kombination schon gesprochen wurden (in dieser Sitzung).
    val combo = Triple(sttLabel(speech.engine, speech.model), aiModel, ttsLabel(tts.engine, tts.piper))
    val done = bench.results.filter { Triple(it.config.stt, it.config.ai, it.config.tts) == combo && it.heard.isNotBlank() }
        .mapNotNull { it.sentence?.id }.toSet()
    // Neue Kombination: Runde beginnt wieder beim ersten Satz.
    fun switched() { bench.sentence = 1 }

    @Composable
    fun Options() {
        val missing = mutableListOf<String>()
        BenchGroup("Spracherkennung", buildList {
            add(SpeechEngine.Android to SherpaModel.Kroko)
            SherpaModel.entries.forEach { if (sherpa.store.isReady(it)) add(SpeechEngine.HeimDash to it) else missing += "${it.label} (nicht geladen)" }
            if (openAiKey) add(SpeechEngine.OpenAi to speech.model) else missing += "OpenAI-Erkennung (Schlüssel fehlt)"
        }.map { (engine, model) ->
            val label = sttLabel(engine, model)
            Choice(label, label == combo.first) {
                val next = speech.copy(engine = engine, model = if (engine == SpeechEngine.HeimDash) model else speech.model)
                speech = next
                VoicePrefs.setSpeech(context, next)
                if (engine == SpeechEngine.HeimDash) sherpa.prepare() else sherpa.release()
                switched()
            }
        }, enabled = !busy)
        BenchGroup("KI", buildList {
            add(Choice("Keine KI", aiModel == null) { aiModel = null; switched() })
            AiModel.entries.forEach { m ->
                if (if (m.isOpenAi) openAiKey else anthropicKey) add(Choice(m.label.substringBefore(" ·"), aiModel == m) { aiModel = m; switched() })
                else missing += "${m.label.substringBefore(" ·")} (Schlüssel fehlt)"
            }
        }, enabled = !busy)
        BenchGroup("Stimme", buildList {
            add(VoiceEngine.Android to tts.piper)
            PiperVoice.entries.forEach { if (piper.store.isReady(it)) add(VoiceEngine.HeimDash to it) else missing += "${it.label} (nicht geladen)" }
            if (openAiKey) add(VoiceEngine.OpenAi to tts.piper) else missing += "OpenAI-Stimme (Schlüssel fehlt)"
        }.map { (engine, voice) ->
            val label = ttsLabel(engine, voice)
            Choice(label, label == combo.third) {
                val next = tts.copy(engine = engine, piper = voice)
                tts = next
                VoicePrefs.setTts(context, next)
                if (engine == VoiceEngine.Android) piper.release() else piper.prepare()
                switched()
            }
        }, enabled = !busy)
        Text(
            buildString {
                append("Erkennung und Stimme gelten danach auch im Alltag. Es wird nichts geschaltet: Licht, Timer und Musik melden nur Erfolg.")
                if (missing.isNotEmpty()) append(" Nicht verfügbar: ${missing.joinToString(", ")}.")
            },
            fontSize = 13.sp, color = HdColors.TextSecondary, modifier = Modifier.padding(horizontal = 6.dp),
        )
    }

    @Composable
    fun SentenceList() {
        RowSection("Testsätze") {
            BenchSentences.All.forEachIndexed { i, s ->
                if (i > 0) RowDivider()
                Row(
                    Modifier.fillMaxWidth().pressable(pressedScale = 0.98f, onClick = { if (!busy) bench.sentence = i + 1 })
                        .background(if (bench.sentence == i + 1) Color.White.copy(alpha = 0.10f) else Color.Transparent)
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("${i + 1}", fontSize = 14.sp, color = HdColors.TextSecondary, modifier = Modifier.width(22.dp))
                    Text(s.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    if (s.id in done) Icon(painterResource(R.drawable.ic_check), "Gesprochen", tint = Good, modifier = Modifier.size(20.dp))
                }
            }
        }
    }

    @Composable
    fun Runner() {
        val sentence = BenchSentences.All.getOrNull(bench.sentence - 1)
        val roundDone = done.size >= total
        Column(
            Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp)).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                "Satz ${bench.sentence} von $total · ${done.size} von $total mit dieser Kombination gesprochen",
                fontSize = 15.sp, color = HdColors.TextSecondary,
            )
            if (roundDone && !busy) {
                Text("Runde fertig. Wähle links eine andere Kombination und lies die Sätze noch einmal.", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Good)
            }
            Text(sentence?.text ?: "", fontSize = 34.sp, fontWeight = FontWeight.SemiBold, lineHeight = 42.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!busy) {
                    PillButton(R.drawable.ic_mic, "Vorlesen", highlighted = true, onClick = { if (micAllowed) bench.start() })
                    PillButton(null, "Überspringen", onClick = { if (bench.sentence < total) bench.sentence++ else bench.sentence = 1 })
                } else {
                    PillButton(null, if (bench.phase == BenchPhase.Listening) "Fertig" else "Abbrechen", highlighted = true, onClick = bench::stop)
                }
                Text(
                    when {
                        !micAllowed -> "Mikrofon nicht erlaubt"
                        busy -> bench.phase.label
                        wakeOn -> "oder „${wake.settings.word.label}“ und dann den Satz"
                        else -> "Tippen, dann den Satz normal vorlesen"
                    },
                    fontSize = 15.sp, color = HdColors.TextSecondary,
                )
            }
            if (bench.phase == BenchPhase.Listening || bench.phase == BenchPhase.Recognizing) {
                val level by animateFloatAsState(bench.level, label = "benchLevel")
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(level.coerceIn(0f, 1f)).clip(CircleShape).background(Good))
                }
                if (bench.partial.isNotBlank()) Text(bench.partial, fontSize = 20.sp)
            }
        }
        bench.live?.takeIf { it.heard.isNotBlank() || it.error != null }?.let { LastRun(it) }
        Text(
            "Jeder Durchlauf wird auf dem Tablet gespeichert (${bench.results.size} in dieser Sitzung). " +
                "Zum Auswerten einfach Claude Bescheid sagen, das Tablet muss dafür per USB am Mac hängen.",
            fontSize = 13.sp, color = HdColors.TextSecondary, modifier = Modifier.padding(horizontal = 6.dp),
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 900.dp
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().height(84.dp).padding(start = 88.dp, end = 120.dp, top = 20.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(44.dp).clip(CircleShape).pressable(pressedScale = 0.9f, onClick = onClose), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_chevron_left), "Zurück", tint = SetupBlue, modifier = Modifier.size(30.dp))
                }
                Spacer(Modifier.width(4.dp))
                Text("Assistent testen", fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            if (wide) {
                Row(Modifier.fillMaxSize().padding(horizontal = 32.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    Column(
                        Modifier.weight(0.4f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        Options()
                        SentenceList()
                    }
                    Column(
                        Modifier.weight(0.6f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) { Runner() }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    Runner()
                    Options()
                    SentenceList()
                }
            }
        }
    }
}

/** KI wie im Alltag, aber ohne Apps zu öffnen oder hinter der Antwort einzublenden: Die Testseite bleibt stehen. */
private fun benchAssistant(context: Context, home: HomeState, model: AiModel?, who: ConversationIdentity?): AiAssistant? {
    val m = model ?: return null
    val provider = AiPrefs.providerFor(context, m) ?: return null
    val profileId = (who as? ConversationIdentity.Identified)?.profileId
    return AiAssistant(
        provider,
        toolbox = AiToolbox(
            home,
            hereRoomId = { VoicePrefs.hereRoom(context) },
            weather = { place -> if (place == null) WeatherService.current(LocalDateTime.now()).also { WeatherService.endVisit() } else WeatherService.lookup(place) },
            music = AssistantMusic,
            extra = AssistantExtensions(home, calendar = DeviceAssistantCalendar(context, profileId)),
            apps = BenchApps.associate { it.name.lowercase() to it.label },
        ),
        speaker = { profileId?.let { ProfileStore.of(context).byId(it)?.displayName } },
        onUsage = { AiPrefs.record(context, m, it) },
        webSearch = AiPrefs.webSearch(context),
    )
}

private val BenchApps = listOf(AppId.Home, AppId.Weather, AppId.Timer, AppId.Music, AppId.Calendar, AppId.WorldClock, AppId.Cameras)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BenchGroup(title: String, choices: List<Choice>, enabled: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title.uppercase(), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary, modifier = Modifier.padding(start = 6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.forEach { c ->
                Box(
                    Modifier
                        .alpha(if (enabled) 1f else 0.5f)
                        .clip(CircleShape)
                        .background(if (c.selected) HdColors.TileOn else Color.White.copy(alpha = 0.14f))
                        .pressable(onClick = { if (enabled && !c.selected) c.onClick() })
                        .padding(horizontal = 18.dp, vertical = 11.dp),
                ) {
                    Text(c.label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (c.selected) HdColors.TextOnLight else Color.White)
                }
            }
        }
    }
}

/** Der letzte Durchlauf, knapp: was erkannt wurde, was geantwortet wurde, wie lange es gedauert hat. */
@Composable
private fun LastRun(run: BenchResult) {
    Column(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp)).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("ZULETZT ERKANNT", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary)
        val score = run.score
        when {
            score != null -> ScoredText(score, 22)
            run.heard.isNotBlank() -> Text(run.heard, fontSize = 22.sp)
        }
        if (run.answer.isNotBlank()) Text("→ ${run.answer}", fontSize = 18.sp)
        if (run.error != null) Text(run.error, fontSize = 16.sp, color = HdColors.Accent)
        run.totalMs?.let { Text("Antwort hörbar nach ${seconds(it)}", fontSize = 14.sp, color = HdColors.TextSecondary) }
    }
}

/** Richtige Wörter normal, falsche rot, fehlende durchgestrichen und blass. */
@Composable
private fun ScoredText(score: WordScore, size: Int) {
    Text(
        buildAnnotatedString {
            score.words.forEachIndexed { i, w ->
                if (i > 0) append(' ')
                when (w.mark) {
                    WordMark.Ok -> append(w.text)
                    WordMark.Wrong -> withStyle(SpanStyle(color = HdColors.Accent, fontWeight = FontWeight.SemiBold)) { append(w.text) }
                    WordMark.Missing -> withStyle(SpanStyle(color = HdColors.TextSecondary.copy(alpha = 0.5f), textDecoration = TextDecoration.LineThrough)) { append(w.text) }
                }
            }
        },
        fontSize = size.sp,
    )
}

private fun seconds(ms: Long) = if (ms < 1_000) "$ms ms" else "%.1f s".format(ms / 1_000f).replace('.', ',')
