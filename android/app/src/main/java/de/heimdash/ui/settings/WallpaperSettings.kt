package de.heimdash.ui.settings

import de.heimdash.ui.components.SegmentedControl
import de.heimdash.ui.components.WallpaperPick
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.launch
import de.heimdash.data.WallpaperPhotos
import androidx.compose.runtime.rememberCoroutineScope
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.compose.rememberLauncherForActivityResult
import android.net.Uri
import android.graphics.ImageDecoder
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.ui.components.SquircleShape
import de.heimdash.ui.components.WallpaperChoice
import de.heimdash.ui.components.WallpaperKind
import de.heimdash.ui.components.WallpaperRenderer
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Hintergrund wählen: alle eingebauten Hintergründe als kleine Vorschau, Antippen übernimmt sofort. */
@Composable
internal fun WallpaperSettings() {
    val context = LocalContext.current
    val previews = remember { mutableStateMapOf<WallpaperKind, ImageBitmap>() }
    // Vorschauen einmal klein im Hintergrund rendern; im Seitenverhältnis des Tablets (quer, 16:10).
    LaunchedEffect(WallpaperRenderer.version) {
        for (kind in WallpaperKind.entries) {
            previews[kind] = withContext(Dispatchers.Default) { WallpaperRenderer.render(kind, 480, 300).asImageBitmap() }
        }
    }
    // Mit „Hell und dunkel“ gelten die Kacheln darunter für den gewählten Abschnitt, Tag oder Nacht.
    var editNight by rememberSaveable { mutableStateOf(false) }
    val night = WallpaperChoice.auto && editNight
    val slot: WallpaperPick? = if (night) WallpaperChoice.nightPick else WallpaperChoice.day
    RowSection(
        "Hell und dunkel",
        footnote = "Wechselt bei Sonnenauf- und -untergang (aus dem Wetter). Ohne eigenen Hintergrund für die Nacht wird der vom Tag abgedunkelt.",
    ) {
        ToggleRow(
            "Automatisch wechseln",
            WallpaperChoice.auto,
            { WallpaperChoice.setAuto(context, it) },
            value = if (WallpaperChoice.auto) (if (WallpaperChoice.isNight) "Gerade Nacht" else "Gerade Tag") else null,
        )
        if (WallpaperChoice.auto) {
            RowDivider()
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.Center) {
                SegmentedControl(listOf("Tag", "Nacht"), if (editNight) 1 else 0, { editNight = it == 1 })
            }
            if (editNight) {
                RowDivider()
                ToggleRow(
                    "Tageshintergrund abdunkeln",
                    WallpaperChoice.nightPick == null,
                    { on ->
                        if (on) WallpaperChoice.clearNight(context)
                        else WallpaperChoice.day.let { WallpaperChoice.select(context, it.kind, it.photo, night = true) }
                    },
                )
            }
        }
    }
    RowSection(
        if (WallpaperChoice.auto) (if (editNight) "Hintergrund nachts" else "Hintergrund tagsüber") else "Hintergrund",
        footnote = "„Foto“ wechselt durch alle eigenen Bilder, ohne eigene zeigt es das eingebaute Foto. Die anderen Hintergründe sind gezeichnet.",
    ) {
        val kinds = WallpaperKind.entries
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            kinds.chunked(4).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    row.forEach { kind ->
                        val selected = slot != null && slot.kind == kind && (kind != WallpaperKind.Glass || slot.photo == null)
                        WallpaperTile(kind, previews[kind], selected, Modifier.weight(1f)) {
                            WallpaperChoice.select(context, kind, night = night)
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

    OwnWallpapers(slot, night)
}

@Composable
private fun WallpaperTile(kind: WallpaperKind, preview: ImageBitmap?, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = SquircleShape(18.dp)
    Column(modifier.pressable(pressedScale = 0.95f, onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1.6f)
                .clip(shape)
                .border(if (selected) 3.dp else 1.dp, if (selected) HdColors.Accent else Color.White.copy(alpha = 0.25f), shape),
        ) {
            if (preview != null) Image(preview, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (selected) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(8.dp).size(26.dp).clip(CircleShape).background(HdColors.Accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = "Gewählt", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(kind.label, fontSize = 15.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, color = if (selected) Color.White else HdColors.TextSecondary)
    }
}

/**
 * Eigene Hintergrundbilder: vom Tablet über die Bildauswahl des Systems hinzufügen oder vom Handy über „Fotos senden“.
 * Antippen setzt ein Bild fest als Hintergrund, das Kreuz löscht es vom Tablet.
 */
@Composable
private fun OwnWallpapers(slot: WallpaperPick?, night: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val files = WallpaperPhotos.files
    val thumbs = remember { mutableStateMapOf<String, ImageBitmap>() }
    LaunchedEffect(Unit) { WallpaperPhotos.refresh(context) }
    LaunchedEffect(files) {
        for (file in files) {
            if (file.name in thumbs) continue
            withContext(Dispatchers.IO) { thumbnail(file) }?.let { thumbs[file.name] = it }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val added = withContext(Dispatchers.IO) { uris.mapIndexedNotNull { i, uri -> copyIn(context, uri, i) } }
            WallpaperPhotos.refresh(context)
            added.lastOrNull()?.let { WallpaperChoice.select(context, WallpaperKind.Glass, it, night = night) }
        }
    }
    RowSection(
        "Eigene Bilder",
        footnote = "Hinzufügen öffnet die Fotos auf dem Tablet. Vom Handy geht es über „Fotos senden“ mit dem Ziel „Hintergrund“. " +
            "Ein gewähltes Bild bleibt stehen; „Foto“ oben wechselt durch alle.",
    ) {
        val items = files.map { it.name } + AddTile
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            items.chunked(4).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    row.forEach { name ->
                        if (name == AddTile) {
                            AddWallpaperTile(Modifier.weight(1f)) {
                                pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                        } else {
                            val selected = slot?.kind == WallpaperKind.Glass && slot.photo == name
                            OwnWallpaperTile(
                                thumbs[name], selected, Modifier.weight(1f),
                                onClick = { WallpaperChoice.select(context, WallpaperKind.Glass, name, night = night) },
                                onDelete = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { java.io.File(WallpaperPhotos.dir(context), name).delete() }
                                        WallpaperChoice.forget(context, name)
                                        WallpaperPhotos.refresh(context)
                                    }
                                },
                            )
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

private const val AddTile = "\u0000add"

@Composable
private fun OwnWallpaperTile(preview: ImageBitmap?, selected: Boolean, modifier: Modifier, onClick: () -> Unit, onDelete: () -> Unit) {
    val shape = SquircleShape(18.dp)
    Box(
        modifier
            .aspectRatio(1.6f)
            .pressable(pressedScale = 0.95f, onClick = onClick)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.08f))
            .border(if (selected) 3.dp else 1.dp, if (selected) HdColors.Accent else Color.White.copy(alpha = 0.25f), shape),
    ) {
        if (preview != null) Image(preview, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(
            Modifier.align(Alignment.TopStart).padding(6.dp).size(30.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
                .pressable(pressedScale = 0.85f, onClick = onDelete),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_close), contentDescription = "Löschen", tint = Color.White, modifier = Modifier.size(18.dp))
        }
        if (selected) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(8.dp).size(26.dp).clip(CircleShape).background(HdColors.Accent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_check), contentDescription = "Gewählt", tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun AddWallpaperTile(modifier: Modifier, onClick: () -> Unit) {
    val shape = SquircleShape(18.dp)
    Column(
        modifier
            .aspectRatio(1.6f)
            .pressable(pressedScale = 0.95f, onClick = onClick)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.1f))
            .border(1.5.dp, Color.White.copy(alpha = 0.35f), shape),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(R.drawable.ic_add), contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(4.dp))
        Text("Hinzufügen", fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

/** Kleines Vorschaubild, gedreht nach EXIF; `null`, wenn die Datei nicht lesbar ist. */
private fun thumbnail(file: java.io.File): ImageBitmap? = runCatching {
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
        val s = 480f / maxOf(info.size.width, info.size.height)
        if (s < 1f) decoder.setTargetSize((info.size.width * s).toInt().coerceAtLeast(1), (info.size.height * s).toInt().coerceAtLeast(1))
    }.asImageBitmap()
}.getOrNull()

/** Kopiert ein ausgewähltes Bild in den Ordner der eigenen Hintergründe; liefert den Dateinamen. */
private fun copyIn(context: Context, uri: Uri, index: Int): String? = runCatching {
    val type = context.contentResolver.getType(uri).orEmpty()
    val ext = when {
        type.endsWith("png") -> "png"
        type.endsWith("webp") -> "webp"
        type.endsWith("heic") || type.endsWith("heif") -> "heic"
        else -> "jpg"
    }
    val name = "tablet-${System.currentTimeMillis()}-$index.$ext"
    val target = java.io.File(WallpaperPhotos.dir(context).apply { mkdirs() }, name)
    context.contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
    name
}.getOrNull()
