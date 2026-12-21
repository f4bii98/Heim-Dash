package de.heimdash.ui.settings

import de.heimdash.tr
import de.heimdash.R
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import de.heimdash.ui.components.GlassDialog

/** Inhalt eines Dialogs, den eine Unterseite beim [SettingsDialogHost] anmeldet. */
internal class SettingsDialogSpec(
    val title: String,
    val text: String?,
    val confirmLabel: String,
    val dismissLabel: String?,
    val destructive: Boolean,
    val onConfirm: () -> Unit,
    val onDismiss: () -> Unit,
)

/**
 * Die Unterseiten der Einstellungen und der Einrichtung liegen in scrollenden Spalten; ein [GlassDialog] braucht
 * aber die ganze App-Fläche. Die Seiten melden ihren Dialog deshalb hier an, gezeichnet wird er von [Overlay]
 * als letztes Kind der bildschirmfüllenden Box.
 */
internal class SettingsDialogHost {
    private var owner: Any? = null
    var spec by mutableStateOf<SettingsDialogSpec?>(null)
        private set
    /** Der zuletzt gezeigte Inhalt, damit der Dialog beim Ausblenden nicht leer wird. */
    private var last by mutableStateOf<SettingsDialogSpec?>(null)

    fun show(key: Any, value: SettingsDialogSpec) { owner = key; spec = value; last = value }
    fun hide(key: Any) { if (owner === key) { owner = null; spec = null } }

    @Composable
    fun Overlay() {
        val shown = spec ?: last ?: return
        GlassDialog(
            visible = spec != null,
            title = shown.title,
            text = shown.text,
            confirmLabel = shown.confirmLabel,
            dismissLabel = shown.dismissLabel,
            destructive = shown.destructive,
            onConfirm = shown.onConfirm,
            onDismiss = shown.onDismiss,
        )
    }
}

internal val LocalSettingsDialogHost = staticCompositionLocalOf<SettingsDialogHost?> { null }

/** Stellt den Dialog-Platz bereit: [content] ist der Inhalt der bildschirmfüllenden Box, der Dialog liegt darüber. */
@Composable
internal fun BoxScope.SettingsDialogLayer(content: @Composable () -> Unit) {
    val host = remember { SettingsDialogHost() }
    CompositionLocalProvider(LocalSettingsDialogHost provides host) { content() }
    host.Overlay()
}

/**
 * Rückfrage oder Hinweis im Glas-Stil aus einer Unterseite heraus. Ohne [SettingsDialogLayer] darüber (sollte nicht
 * vorkommen) bleibt es beim Material-Dialog, dessen Farben das Theme stellt.
 */
@Composable
internal fun SettingsDialog(
    visible: Boolean,
    title: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    text: String? = null,
    confirmLabel: String = "OK",
    dismissLabel: String? = tr(R.string.cmn_cancel),
    destructive: Boolean = false,
) {
    val host = LocalSettingsDialogHost.current
    if (host == null) {
        if (visible) AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title) },
            text = text?.let { { Text(it) } },
            confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel) } },
            dismissButton = dismissLabel?.let { { TextButton(onClick = onDismiss) { Text(it) } } },
        )
        return
    }
    val key = remember { Any() }
    if (visible) SideEffect { host.show(key, SettingsDialogSpec(title, text, confirmLabel, dismissLabel, destructive, onConfirm, onDismiss)) }
    else SideEffect { host.hide(key) }
    DisposableEffect(host) { onDispose { host.hide(key) } }
}
