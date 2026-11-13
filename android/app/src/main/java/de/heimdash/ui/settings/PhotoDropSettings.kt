package de.heimdash.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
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
        "Empfangen",
        footnote = "Das Handy schickt Fotos über eine Seite des Tablets im selben WLAN. Geht mit iPhone und Android.",
    ) {
        ToggleRow(
            "Fotos empfangen", PhotoDrop.enabled, onChange = PhotoDrop::updateEnabled,
            value = when {
                !PhotoDrop.enabled -> null
                PhotoDrop.address != null -> PhotoDrop.address
                PhotoDrop.serving -> "Kein WLAN"
                else -> "Startet …"
            },
            icon = Sym.Photos,
        )
        PhotoDrop.lastReceived?.let {
            RowDivider()
            ValueRow("Zuletzt empfangen", it, icon = Sym.Download)
        }
    }

    val url = PhotoDrop.url
    if (PhotoDrop.enabled && url != null) {
        RowSection(
            "Mit dem Handy scannen",
            footnote = "Auf dem iPhone die Seite über Teilen → Zum Home-Bildschirm ablegen.",
        ) {
            InputRow {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    QrCode(url, 200.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("1. Kamera aufs Handy, QR-Code scannen", fontSize = 17.sp)
                        Text("2. Ziel wählen: Sperrbildschirm, Foto-Face oder Hintergrund", fontSize = 17.sp)
                        Text("3. Fotos auswählen – mehrere werden zur Diashow", fontSize = 17.sp)
                        Text(url, fontSize = 14.sp, color = HdColors.TextSecondary)
                    }
                }
            }
            RowDivider()
            ActionRow("Neuen Schlüssel erzeugen", icon = Sym.Key, onClick = { renewing = true })
        }
    }

    // Je Ziel eine eigene Karte: Fotos und Wechseltakt gehören zusammen.
    DropTarget.entries.forEach { target ->
        RowSection(target.label, footnote = if (target == DropTarget.Wallpaper) "Ohne eigene Fotos zeigen Foto-Face und Hintergrund die eingebauten Bilder." else null) {
            val count = target.album.files.size
            ValueRow("Fotos", if (count == 1) "1 Foto" else "$count Fotos", icon = when (target) {
                DropTarget.Lock -> Sym.Lock
                DropTarget.Face -> Sym.Photos
                DropTarget.Wallpaper -> Sym.Wallpaper
            }) {
                if (count > 0) PillButton(R.drawable.ic_delete, "Löschen", onClick = { clearing = target })
            }
            RowDivider()
            val seconds = PhotoDrop.interval(target)
            val options = target.intervals
            PickerRow(
                "Wechsel",
                options.map(::intervalLabel),
                options.indexOf(seconds).coerceAtLeast(0),
                onSelect = { PhotoDrop.setInterval(target, options[it]) },
                icon = Sym.Interval,
            )
        }
    }

    clearing?.let { target ->
        AlertDialog(
            onDismissRequest = { clearing = null },
            title = { Text("Fotos für ${target.label} löschen?") },
            text = { Text("Alle ${target.album.files.size} Fotos werden vom Tablet gelöscht.") },
            confirmButton = {
                TextButton(onClick = {
                    PhotoDrop.clear(target)
                    clearing = null
                }) { Text("Löschen") }
            },
            dismissButton = { TextButton(onClick = { clearing = null }) { Text("Abbrechen") } },
        )
    }
    if (renewing) {
        AlertDialog(
            onDismissRequest = { renewing = false },
            title = { Text("Neuen Schlüssel erzeugen?") },
            text = { Text("Alte QR-Codes, Lesezeichen und Kurzbefehle funktionieren danach nicht mehr. Einfach neu scannen.") },
            confirmButton = {
                TextButton(onClick = {
                    PhotoDrop.renewKey()
                    renewing = false
                }) { Text("Erzeugen") }
            },
            dismissButton = { TextButton(onClick = { renewing = false }) { Text("Abbrechen") } },
        )
    }
}

internal fun intervalLabel(seconds: Int): String = when {
    seconds < 60 -> "$seconds Sekunden"
    seconds == 60 -> "1 Minute"
    seconds < 3600 -> "${seconds / 60} Minuten"
    seconds == 3600 -> "1 Stunde"
    seconds < 86_400 -> "${seconds / 3600} Stunden"
    else -> "Täglich"
}

/** QR-Code als schwarze Module auf Weiß, mit Ruhezone. */
@Composable
private fun QrCode(text: String, size: Dp) {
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
