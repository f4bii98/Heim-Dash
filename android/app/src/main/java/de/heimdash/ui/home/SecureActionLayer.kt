package de.heimdash.ui.home

import de.heimdash.ui.AppText
import androidx.compose.ui.res.stringResource
import de.heimdash.R
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.data.LockPin
import de.heimdash.data.PinCheck
import de.heimdash.data.PinHash
import de.heimdash.data.SecureActions
import de.heimdash.data.secureQuestion
import de.heimdash.data.secureVerb
import de.heimdash.ui.components.DigitKeypad
import de.heimdash.ui.components.GlassDialog
import de.heimdash.ui.components.HdMotion
import de.heimdash.ui.components.PinDots
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Abfrage vor dem Aufschließen eines Schlosses oder Öffnen eines Tors, für jeden Weg (Kacheln, Faces, Vollbild,
 * Kontrollzentrum, Kamera-Kurzbefehle): Mit PIN ein Glas-Ziffernblock, ohne PIN eine Rückfrage. Liegt über allem.
 */
@Composable
fun SecureActionLayer() {
    val context = LocalContext.current
    remember(context) { LockPin.load(context) }
    val request = SecureActions.request
    // Eine liegengebliebene Abfrage verfällt nach einer Minute, damit sie später niemand versehentlich bestätigt.
    LaunchedEffect(request) {
        if (request == null) return@LaunchedEffect
        delay(60_000)
        if (SecureActions.request === request) SecureActions.cancel()
    }
    if (LockPin.isSet) {
        // Name merken, damit er beim Ausblenden nicht verschwindet.
        var title by remember { mutableStateOf("") }
        if (request != null) title = request.device.secureQuestion().removeSuffix("?")
        PinCheckOverlay(visible = request != null, title = title, onApproved = SecureActions::approve, onCancel = SecureActions::cancel)
    } else {
        var last by remember { mutableStateOf(request?.device) }
        if (request != null) last = request.device
        GlassDialog(
            visible = request != null,
            title = last?.secureQuestion().orEmpty(),
            onConfirm = SecureActions::approve,
            onDismiss = SecureActions::cancel,
            confirmLabel = last?.secureVerb() ?: "OK",
        )
    }
    PinEditorLayer()
}

/** Was in den Einstellungen mit der PIN geschehen soll. */
enum class PinEditMode { Set, Change, Remove }

/**
 * PIN festlegen, ändern oder entfernen aus den Einstellungen. Gezeichnet wird über allem ([SecureActionLayer]),
 * weil die Einstellungen in einer scrollenden Spalte liegen. Ändern und Entfernen verlangen erst die alte PIN.
 */
object PinEditor {
    var mode by mutableStateOf<PinEditMode?>(null)
        private set

    /** Ergebnis für die Einstellungsseite, etwa „PIN gespeichert“. */
    var result by mutableStateOf<String?>(null)
        private set

    fun start(mode: PinEditMode) {
        result = null
        this.mode = mode
    }

    fun finish(text: String?) {
        mode = null
        result = text
    }
}

@Composable
private fun PinEditorLayer() {
    val mode = PinEditor.mode
    val scope = rememberCoroutineScope()
    var verified by remember(mode) { mutableStateOf(mode == PinEditMode.Set) }
    var title by remember { mutableStateOf("") }
    if (mode != null) title = when (mode) {
        PinEditMode.Set -> stringResource(R.string.home_pin_set)
        PinEditMode.Change -> stringResource(R.string.home_pin_change)
        PinEditMode.Remove -> stringResource(R.string.home_pin_remove)
    }
    PinCheckOverlay(
        visible = mode != null && !verified,
        title = title,
        prompt = stringResource(R.string.home_pin_enter_current),
        onApproved = {
            if (mode == PinEditMode.Remove) {
                LockPin.remove()
                PinEditor.finish(AppText.get(R.string.home_pin_removed))
            } else {
                verified = true
            }
        },
        onCancel = { PinEditor.finish(null) },
    )
    PinChooseOverlay(
        visible = mode != null && verified && mode != PinEditMode.Remove,
        title = title,
        onChosen = { pin ->
            scope.launch {
                val ok = runCatching { LockPin.set(pin) }.isSuccess
                PinEditor.finish(if (ok) AppText.get(R.string.home_pin_saved) else AppText.get(R.string.home_pin_save_failed))
            }
        },
        onCancel = { PinEditor.finish(null) },
    )
}

/** Neue PIN zweimal eingeben; stimmen beide nicht überein, beginnt es von vorn. */
@Composable
private fun PinChooseOverlay(visible: Boolean, title: String, onChosen: (String) -> Unit, onCancel: () -> Unit) {
    val view = LocalView.current
    var first by remember { mutableStateOf<String?>(null) }
    var pin by remember { mutableStateOf("") }
    var shake by remember { mutableIntStateOf(0) }
    var mismatch by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        first = null
        pin = ""
        mismatch = false
        saving = false
    }
    PinPadOverlay(
        visible = visible,
        title = title,
        hint = when {
            first != null -> stringResource(R.string.home_pin_repeat)
            mismatch -> stringResource(R.string.home_pin_mismatch)
            else -> stringResource(R.string.home_pin_new, PinHash.Length)
        },
        hintError = mismatch && first == null,
        filled = pin.length,
        shake = shake,
        enabled = !saving,
        onDigit = { d ->
            if (pin.length < PinHash.Length) pin += d
            if (pin.length == PinHash.Length) {
                val entered = pin
                pin = ""
                when (first) {
                    null -> {
                        first = entered
                        mismatch = false
                    }
                    entered -> {
                        saving = true
                        onChosen(entered)
                    }
                    else -> {
                        view.performHapticFeedback(HapticFeedbackConstants.REJECT)
                        shake++
                        first = null
                        mismatch = true
                    }
                }
            }
        },
        onDelete = { pin = pin.dropLast(1) },
        onCancel = onCancel,
    )
}

/** PIN eingeben und prüfen; nach fünf Fehlversuchen 60 s gesperrt (siehe [LockPin]). */
@Composable
private fun PinCheckOverlay(visible: Boolean, title: String, onApproved: () -> Unit, onCancel: () -> Unit, prompt: String = stringResource(R.string.home_pin_enter)) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var shake by remember { mutableIntStateOf(0) }
    var hint by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var locked by remember { mutableIntStateOf(0) }
    LaunchedEffect(visible) {
        pin = ""
        hint = null
        locked = if (visible) LockPin.lockedSeconds() else 0
    }
    // Sperre herunterzählen.
    LaunchedEffect(locked > 0, visible) {
        while (visible && locked > 0) {
            delay(1_000)
            locked = LockPin.lockedSeconds()
        }
    }
    fun submit(entered: String) {
        checking = true
        scope.launch {
            val result = LockPin.check(entered)
            checking = false
            pin = ""
            when (result) {
                PinCheck.Ok -> onApproved()
                is PinCheck.Wrong -> {
                    view.performHapticFeedback(HapticFeedbackConstants.REJECT)
                    shake++
                    hint = AppText.plural(R.plurals.home_pin_wrong, result.remaining, result.remaining)
                }
                is PinCheck.Locked -> {
                    view.performHapticFeedback(HapticFeedbackConstants.REJECT)
                    shake++
                    hint = null
                    locked = result.seconds
                }
            }
        }
    }
    PinPadOverlay(
        visible = visible,
        title = title,
        hint = if (locked > 0) AppText.get(R.string.home_pin_locked, locked) else hint ?: prompt,
        hintError = locked > 0 || hint != null,
        filled = pin.length,
        shake = shake,
        enabled = !checking && locked == 0,
        onDigit = { d ->
            if (pin.length < PinHash.Length) {
                pin += d
                if (pin.length == PinHash.Length) submit(pin)
            }
        },
        onDelete = { pin = pin.dropLast(1) },
        onCancel = onCancel,
    )
}

/**
 * Dunkle Fläche mit Titel, Hinweis, vier Punkten und Ziffernblock. Antippen daneben oder „Abbrechen“ bricht ab.
 * Gemeinsam für die Abfrage beim Öffnen und das Festlegen der PIN in den Einstellungen.
 */
@Composable
internal fun PinPadOverlay(
    visible: Boolean,
    title: String,
    hint: String,
    hintError: Boolean,
    filled: Int,
    shake: Int,
    enabled: Boolean,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
) {
    BackHandler(enabled = visible, onBack = onCancel)
    AnimatedVisibility(visible, enter = fadeIn(HdMotion.quick()), exit = fadeOut(HdMotion.quick())) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.78f))
                .pointerInput(Unit) { detectTapGestures { onCancel() } },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.pointerInput(Unit) { detectTapGestures { } }.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Text(title, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                Text(hint, fontSize = 17.sp, color = if (hintError) HdColors.SystemRed else HdColors.TextSecondary, textAlign = TextAlign.Center)
                PinDots(filled, slots = PinHash.Length, shake = shake)
                DigitKeypad(onDigit = onDigit, onDelete = onDelete, enabled = enabled)
                Text(
                    stringResource(R.string.home_cancel),
                    Modifier.heightIn(min = 48.dp).pressable(pressedScale = 0.95f, onClick = onCancel).wrapContentHeight().padding(horizontal = 20.dp),
                    fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.75f),
                )
            }
        }
    }
}
