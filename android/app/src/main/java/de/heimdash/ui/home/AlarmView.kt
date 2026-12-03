package de.heimdash.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.AlarmInfo
import de.heimdash.data.AlarmMode
import de.heimdash.data.AlarmTone
import de.heimdash.data.DeviceKind
import de.heimdash.data.HomeState
import de.heimdash.ui.components.pressable
import de.heimdash.ui.components.userMessage
import de.heimdash.ui.theme.HdColors
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import de.heimdash.ui.theme.InterDisplay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val AlarmInk = Color(0xFF1D1D21)
private val AlarmLightInk = Color(0xFFF2F2EC)

/** Flächenfarbe je Lage: grün scharf, hell aus, orange im Übergang, rot ausgelöst, grau unbekannt. */
private fun toneColor(tone: AlarmTone) = when (tone) {
    AlarmTone.Armed -> Color(0xFF16A061)
    AlarmTone.Off -> Color(0xFFDCE3EB)
    AlarmTone.Busy -> Color(0xFFE8963A)
    AlarmTone.Triggered -> Color(0xFFE0392F)
    AlarmTone.Unknown -> Color(0xFF8E959E)
}

/**
 * Alarmanlage im Vollbild nach HomeView. Befehle warten auf die Antwort von Home Assistant; eine Ablehnung steht
 * unter dem Zustand. Verlangt Home Assistant einen Code, fragt erst ein Ziffernblock bzw. ein Textfeld danach.
 */
@Composable
fun AlarmHost(home: HomeState, id: String, onClose: () -> Unit) {
    val device by remember(home, id) { derivedStateOf { home.device(id)?.takeIf { it.kind == DeviceKind.Alarm } } }
    val d = device ?: return
    val info = d.alarm ?: return
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    // Gewählter Wechsel, der noch auf den Code wartet: ein Modus oder [Disarm].
    var asking by remember { mutableStateOf<Any?>(null) }
    fun send(mode: AlarmMode?, code: String?) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                home.alarmCommand(id, mode, code)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = userMessage(e, "Die Alarmanlage hat den Befehl nicht angenommen.")
            } finally {
                busy = false
            }
        }
    }
    AlarmView(
        title = displayName(d.name), info = info, error = error, busy = busy,
        asking = asking,
        onSelect = { mode -> if (info.needsCode(mode)) asking = mode ?: Disarm else send(mode, null) },
        onCode = { code -> val mode = asking as? AlarmMode; asking = null; send(mode, code) },
        onCancelCode = { asking = null },
        onClose = onClose,
    )
}

/** Platzhalter für „Ausschalten“ in der Auswahl, damit sie eine einfache Liste von Zielen ist. */
private object Disarm

@Composable
private fun AlarmView(
    title: String,
    info: AlarmInfo,
    error: String?,
    busy: Boolean,
    asking: Any?,
    onSelect: (AlarmMode?) -> Unit,
    onCode: (String) -> Unit,
    onCancelCode: () -> Unit,
    onClose: () -> Unit,
) {
    val tone = info.tone
    val bg by animateColorAsState(toneColor(tone), tween(400), label = "alarmBg")
    val ink by animateColorAsState(if (tone == AlarmTone.Off) AlarmInk else AlarmLightInk, tween(400), label = "alarmInk")
    var menu by remember { mutableStateOf(false) }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(bg)
            .pointerInput(Unit) { detectTapGestures { menu = false } },
    ) {
        // 16:10 quer: Zustand links, alle Modi immer sichtbar rechts daneben statt in der aufklappenden Pille.
        val wide = maxWidth > maxHeight * 1.25f && info.modes.isNotEmpty()
        TopBar(title, ink) { RoundKey(R.drawable.ic_close, "Schließen", ink, onClose, ink.copy(alpha = 0.14f)) }
        if (wide) {
            Column(
                Modifier.align(Alignment.CenterEnd).fillMaxWidth(0.36f).padding(end = 48.dp, top = 80.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                listOf<AlarmMode?>(null).plus(info.modes).forEach { m ->
                    val current = if (m == null) tone == AlarmTone.Off else info.mode == m
                    ModePill(if (m == null) "Aus" else m.label, ink, selected = current, large = true, fill = true) {
                        if (!current && !busy) onSelect(m)
                    }
                }
            }
        }
        Column(
            Modifier.align(if (wide) Alignment.CenterStart else Alignment.Center).then(if (wide) Modifier.fillMaxWidth(0.6f) else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(painterResource(R.drawable.ic_alarm_siren), null, tint = ink, modifier = Modifier.size(88.dp))
            Spacer(Modifier.height(12.dp))
            AnimatedContent(
                info.label,
                transitionSpec = { (fadeIn(tween(220)) + slideInVertically { it / 4 }) togetherWith (fadeOut(tween(160)) + slideOutVertically { -it / 4 }) },
                label = "alarmLabel",
            ) { label ->
                Text(
                    label,
                    style = TextStyle(fontFamily = InterDisplay),
                    fontWeight = FontWeight.Medium, fontSize = 128.sp, lineHeight = 132.sp, color = ink, textAlign = TextAlign.Center,
                )
            }
            if (error != null) {
                Spacer(Modifier.height(8.dp))
                Text(error, fontSize = 18.sp, color = ink.copy(alpha = 0.85f), textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 560.dp))
            }
        }

        if (!wide) Column(
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AnimatedVisibility(
                menu,
                enter = fadeIn(tween(160)) + slideInVertically(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) { it / 3 },
                exit = fadeOut(tween(120)) + slideOutVertically { it / 3 },
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Ausschalten zuerst, dann die Modi, die die Anlage kann; der aktuelle ist hervorgehoben.
                    listOf<AlarmMode?>(null).plus(info.modes).forEach { m ->
                        val current = if (m == null) tone == AlarmTone.Off else info.mode == m
                        ModePill(
                            if (m == null) "Aus" else m.label, ink, selected = current,
                        ) {
                            menu = false
                            if (!current) onSelect(m)
                        }
                    }
                }
            }
            ModePill(if (busy) "…" else info.mode?.label ?: if (tone == AlarmTone.Off) "Aus" else info.label, ink, selected = false, large = true) {
                if (!busy && info.modes.isNotEmpty()) menu = !menu
            }
        }

        if (asking != null) {
            CodePad(
                numeric = info.codeFormat == "number",
                title = if (asking === Disarm) "Code zum Ausschalten" else "Code für „${(asking as AlarmMode).label}“",
                onDone = onCode,
                onCancel = onCancelCode,
            )
        }
    }
}

/** Pille unten: zeigt den Modus und öffnet die Auswahl; in der Auswahl ist der aktuelle Modus gefüllt. */
@Composable
private fun ModePill(label: String, ink: Color, selected: Boolean, large: Boolean = false, fill: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .height(if (large) 68.dp else 56.dp)
            .then(if (fill) Modifier.fillMaxWidth() else Modifier.widthIn(min = if (large) 160.dp else 200.dp))
            .pressable(pressedScale = 0.92f, onClick = onClick)
            .background(if (selected) ink.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.16f), CircleShape)
            .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
            .padding(horizontal = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = if (large) 24.sp else 20.sp, fontWeight = FontWeight.SemiBold,
            color = if (selected) Color.Black.copy(alpha = 0.8f) else ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Code-Abfrage über dem Vollbild: Ziffernblock mit Punkten für Zifferncodes, sonst ein Textfeld mit Tastatur.
 * Tippen daneben bricht ab.
 */
@Composable
private fun CodePad(numeric: Boolean, title: String, onDone: (String) -> Unit, onCancel: () -> Unit) {
    var code by remember { mutableStateOf("") }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .pointerInput(Unit) { detectTapGestures { onCancel() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.pointerInput(Unit) { detectTapGestures { } },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            Text(title, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            if (numeric) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.height(18.dp)) {
                    repeat(maxOf(4, code.length)) { i ->
                        Box(
                            Modifier
                                .size(16.dp)
                                .background(if (i < code.length) Color.White else Color.Transparent, CircleShape)
                                .border(1.5.dp, Color.White.copy(alpha = 0.7f), CircleShape),
                        )
                    }
                }
                val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "OK")
                keys.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                        row.forEach { k ->
                            val ok = k == "OK"
                            Box(
                                Modifier
                                    .size(84.dp)
                                    .pressable(pressedScale = 0.88f) {
                                        when (k) {
                                            "⌫" -> code = code.dropLast(1)
                                            "OK" -> if (code.isNotEmpty()) onDone(code)
                                            else -> if (code.length < 12) code += k
                                        }
                                    }
                                    .background(if (ok) HdColors.SystemGreen else Color.White.copy(alpha = 0.16f), CircleShape)
                                    .semantics { role = Role.Button; if (k == "⌫") contentDescription = "Löschen" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(k, fontSize = if (ok) 22.sp else 34.sp, fontWeight = if (ok) FontWeight.SemiBold else FontWeight.Normal, color = Color.White)
                            }
                        }
                    }
                }
            } else {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                BasicTextField(
                    value = code,
                    onValueChange = { code = it.take(64) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (code.isNotEmpty()) onDone(code) }),
                    textStyle = TextStyle(fontSize = 26.sp, color = Color.White, textAlign = TextAlign.Center),
                    cursorBrush = SolidColor(Color.White),
                    modifier = Modifier
                        .width(360.dp)
                        .focusRequester(focus)
                        .background(Color.White.copy(alpha = 0.14f), CircleShape)
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                )
            }
            Text(
                "Abbrechen",
                Modifier.heightIn(min = 48.dp).pressable(pressedScale = 0.95f, onClick = onCancel).wrapContentHeight().padding(horizontal = 20.dp),
                fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.75f),
            )
        }
    }
}
