package de.heimdash.ui.settings

import de.heimdash.tr
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import de.heimdash.R
import de.heimdash.data.DropTarget
import de.heimdash.data.PhotoDrop
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.delay

/**
 * Fotos senden: Fotos vom Handy für Sperrbildschirm, Foto-Face und Hintergrund empfangen (siehe [PhotoDrop]) und
 * einstellen, wie schnell die Diashows wechseln.
 */
@Composable
internal fun PhotoDropSettings() {
    var clearing by remember { mutableStateOf<DropTarget?>(null) }
    var renewing by remember { mutableStateOf(false) }
    // Nach einem WLAN-Wechsel stimmt die Adresse sonst nicht mehr.
    LaunchedEffect(PhotoDrop.serving) {
        while (PhotoDrop.serving) {
            PhotoDrop.refreshAddress()
            delay(10_000)
        }
    }
    LaunchedEffect(Unit) { PhotoDrop.refreshAlbums() }

    RowSection(
        tr(R.string.photo_receive),
        footnote = tr(R.string.photo_receive_note),
    ) {
        ToggleRow(
            tr(R.string.photo_receive_photos), PhotoDrop.enabled, onChange = PhotoDrop::updateEnabled,
            value = when {
                !PhotoDrop.enabled -> null
                PhotoDrop.address != null -> PhotoDrop.address
                PhotoDrop.serving -> tr(R.string.photo_no_wifi)
                else -> tr(R.string.photo_starting)
            },
            icon = Sym.Photos,
        )
        PhotoDrop.lastReceived?.let {
            RowDivider()
            ValueRow(tr(R.string.photo_last_received), it, icon = Sym.Download)
        }
    }

    val url = PhotoDrop.url
    if (PhotoDrop.enabled && url != null) {
        RowSection(
            tr(R.string.photo_scan),
            footnote = tr(R.string.photo_iphone_note),
        ) {
            InputRow {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    QrCode(url, 200.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(tr(R.string.photo_step1), fontSize = 17.sp)
                        Text(tr(R.string.photo_step2), fontSize = 17.sp)
                        Text(tr(R.string.photo_step3), fontSize = 17.sp)
                        Text(url, fontSize = 14.sp, color = HdColors.TextSecondary)
                    }
                }
            }
            RowDivider()
            ActionRow(tr(R.string.photo_new_key), icon = Sym.Key, onClick = { renewing = true })
        }
    }

    // Je Ziel eine eigene Karte: Fotos und Wechseltakt gehören zusammen.
    DropTarget.entries.forEach { target ->
        RowSection(target.label, footnote = if (target == DropTarget.Wallpaper) tr(R.string.photo_builtin_note) else null) {
            val count = target.album.files.size
            ValueRow(tr(R.string.photo_photos), if (count == 1) tr(R.string.photo_one) else tr(R.string.photo_n, count), icon = when (target) {
                DropTarget.Lock -> Sym.Lock
                DropTarget.Face -> Sym.Photos
                DropTarget.Wallpaper -> Sym.Wallpaper
            }) {
                if (count > 0) PillButton(R.drawable.ic_delete, tr(R.string.cmn_delete), onClick = { clearing = target }, destructive = true)
            }
            RowDivider()
            val seconds = PhotoDrop.interval(target)
            val options = target.intervals
            PickerRow(
                tr(R.string.photo_interval),
                options.map(::intervalLabel),
                options.indexOf(seconds).coerceAtLeast(0),
                onSelect = { PhotoDrop.setInterval(target, options[it]) },
                icon = Sym.Interval,
            )
        }
    }

    val target = clearing
    SettingsDialog(
        visible = target != null,
        title = tr(R.string.photo_delete_for_q, target?.label),
        text = tr(R.string.photo_delete_text, target?.album?.files?.size ?: 0),
        confirmLabel = tr(R.string.cmn_delete),
        destructive = true,
        onConfirm = { target?.let(PhotoDrop::clear); clearing = null },
        onDismiss = { clearing = null },
    )
    SettingsDialog(
        visible = renewing,
        title = tr(R.string.photo_new_key_q),
        text = tr(R.string.photo_new_key_text),
        confirmLabel = tr(R.string.photo_generate),
        destructive = true,
        onConfirm = { PhotoDrop.renewKey(); renewing = false },
        onDismiss = { renewing = false },
    )
}

internal fun intervalLabel(seconds: Int): String = when {
    seconds < 60 -> tr(R.string.cmn_n_seconds, seconds)
    seconds == 60 -> tr(R.string.set_one_minute)
    seconds < 3600 -> tr(R.string.set_n_minutes, seconds / 60)
    seconds == 3600 -> tr(R.string.set_one_hour)
    seconds < 86_400 -> tr(R.string.set_n_hours, seconds / 3600)
    else -> tr(R.string.cmn_daily)
}

/** QR-Code als schwarze Module auf Weiß, mit Ruhezone. */
@Composable
internal fun QrCode(text: String, size: Dp) {
    val matrix = remember(text) { qrMatrix(text) } ?: return
    Box(Modifier.size(size).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(12.dp)) {
        Canvas(Modifier.size(size - 24.dp)) {
            val cell = this.size.width / matrix.width
            for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
                // Etwas überlappen, damit zwischen den Modulen keine Haarlinien entstehen.
                if (matrix.get(x, y)) drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
            }
        }
    }
}

private fun qrMatrix(text: String): BitMatrix? = runCatching {
    QRCodeWriter().encode(
        text, BarcodeFormat.QR_CODE, 0, 0,
        mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M),
    )
}.getOrNull()
