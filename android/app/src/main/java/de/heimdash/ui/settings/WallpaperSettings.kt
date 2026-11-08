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
import de.heimdash.ui.components.Appearance
import de.heimdash.ui.components.WallpaperKind
import de.heimdash.ui.components.WallpaperRenderer
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Erscheinungsbild und Hintergründe. Oben Automatisch / Hell / Dunkel, darunter je ein Platz für den hellen und den
 * dunklen Hintergrund (das „+“ öffnet die Mediathek), darunter die eingebauten und eigenen Bilder für den gewählten Platz.
 */
@Composable
internal fun WallpaperSettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val previews = remember { mutableStateMapOf<WallpaperKind, ImageBitmap>() }
    // Vorschauen einmal klein im Hintergrund rendern; im Seitenverhältnis des Tablets (quer, 16:10).
    LaunchedEffect(WallpaperRenderer.version) {
        for (kind in WallpaperKind.entries) {
            previews[kind] = withContext(Dispatchers.Default) { WallpaperRenderer.render(kind, 480, 300).asImageBitmap() }
        }
    }
    val files = WallpaperPhotos.files
    val thumbs = remember { mutableStateMapOf<String, ImageBitmap>() }
    LaunchedEffect(Unit) { WallpaperPhotos.refresh(context) }
    LaunchedEffect(files) {
        for (file in files) {
            if (file.name in thumbs) continue
            withContext(Dispatchers.IO) { thumbnail(file) }?.let { thumbs[file.name] = it }
        }
    }

    RowSection(
        "Erscheinungsbild",
        footnote = when (WallpaperChoice.appearance) {
            Appearance.Auto -> "Wechselt bei Sonnenauf- und -untergang (aus dem Wetter). Gerade " + (if (WallpaperChoice.isDark) "dunkel." else "hell.")
            Appearance.Light -> "Zeigt immer den hellen Hintergrund."
            Appearance.Dark -> "Zeigt immer den dunklen Hintergrund."
        },
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.Center) {
            SegmentedControl(
                Appearance.entries.map { it.label },
                WallpaperChoice.appearance.ordinal,
                { WallpaperChoice.setAppearance(context, Appearance.entries[it]) },
            )
        }
    }

    // Welcher Platz gerade bearbeitet wird; anfangs der, der gerade zu sehen ist.
    var editDark by rememberSaveable { mutableStateOf(WallpaperChoice.isDark) }
    var pickFor by rememberSaveable { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val night = pickFor
        scope.launch {
            val added = withContext(Dispatchers.IO) { copyIn(context, uri, 0) } ?: return@launch
            WallpaperPhotos.refresh(context)
            withContext(Dispatchers.IO) { thumbnail(java.io.File(WallpaperPhotos.dir(context), added)) }?.let { thumbs[added] = it }
            WallpaperChoice.select(context, WallpaperKind.Glass, added, night = night)
        }
    }
    fun preview(p: WallpaperPick): ImageBitmap? = p.photo?.let { thumbs[it] } ?: previews[p.kind]

    RowSection(
        "Hintergrund",
        footnote = "Antippen wählt, für welchen Platz die Bilder darunter gelten. Das „+“ holt ein Bild aus der Mediathek. " +
            "Ohne eigenen dunklen Hintergrund wird der helle abgedunkelt.",
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            for (dark in listOf(false, true)) {
                val p = if (dark) WallpaperChoice.nightPick ?: WallpaperChoice.day else WallpaperChoice.day
                SlotTile(
                    label = if (dark) "Dunkel" else "Hell",
                    preview = preview(p),
                    dimmed = dark && WallpaperChoice.nightPick == null,
                    editing = editDark == dark,
                    showing = WallpaperChoice.isDark == dark,
                    modifier = Modifier.weight(1f),
                    onClick = { editDark = dark },
                    onAdd = {
                        editDark = dark
                        pickFor = dark
                        pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                )
            }
        }
    }

    val slot: WallpaperPick? = if (editDark) WallpaperChoice.nightPick else WallpaperChoice.day
    RowSection(if (editDark) "Vorgefertigt für dunkel" else "Vorgefertigt für hell") {
        // Für dunkel gibt es vorne zusätzlich „Abgedunkelt“: der helle Hintergrund, nur dunkler.
        val items: List<WallpaperKind?> = (if (editDark) listOf<WallpaperKind?>(null) else emptyList()) + WallpaperKind.entries
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            items.chunked(4).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    row.forEach { kind ->
                        if (kind == null) {
                            WallpaperTile("Abgedunkelt", preview(WallpaperChoice.day), slot == null, Modifier.weight(1f), dimmed = true) {
                                WallpaperChoice.clearNight(context)
                            }
                        } else {
                            val selected = slot != null && slot.kind == kind && (kind != WallpaperKind.Glass || slot.photo == null)
                            WallpaperTile(kind.label, previews[kind], selected, Modifier.weight(1f)) {
                                WallpaperChoice.select(context, kind, night = editDark)
                            }
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

    if (files.isNotEmpty()) {
        RowSection(
            "Eigene Bilder",
            footnote = "Aus der Mediathek oder vom Handy über „Fotos senden“ mit dem Ziel „Hintergrund“. „Foto“ oben wechselt durch alle.",
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                files.map { it.name }.chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        row.forEach { name ->
                            OwnWallpaperTile(
                                thumbs[name], slot?.kind == WallpaperKind.Glass && slot.photo == name, Modifier.weight(1f),
                                onClick = { WallpaperChoice.select(context, WallpaperKind.Glass, name, night = editDark) },
                                onDelete = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { java.io.File(WallpaperPhotos.dir(context), name).delete() }
                                        WallpaperChoice.forget(context, name)
                                        WallpaperPhotos.refresh(context)
                                    }
                                },
                            )
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** Abdunklung wie [WallpaperRenderer.render] mit `dimmed`. */
private val DimOverlay = Color(0x8C050A14)

/** Platz für den hellen oder dunklen Hintergrund: Vorschau, „+“ für die Mediathek, Rahmen, wenn er bearbeitet wird. */
@Composable
private fun SlotTile(
    label: String,
    preview: ImageBitmap?,
    dimmed: Boolean,
    editing: Boolean,
    showing: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    onAdd: () -> Unit,
) {
    val shape = SquircleShape(22.dp)
    Column(modifier.pressable(pressedScale = 0.97f, onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1.6f)
                .clip(shape)
                .background(Color.White.copy(alpha = 0.08f))
                .border(if (editing) 3.dp else 1.dp, if (editing) HdColors.Accent else Color.White.copy(alpha = 0.25f), shape),
            contentAlignment = Alignment.Center,
        ) {
            if (preview != null) Image(preview, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (dimmed) Box(Modifier.fillMaxSize().background(DimOverlay))
            Box(
                Modifier.size(56.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.4f))
                    .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                    .pressable(pressedScale = 0.88f, onClick = onAdd),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = "Aus Mediathek wählen", tint = Color.White, modifier = Modifier.size(30.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            if (showing) "$label · gerade zu sehen" else label,
            fontSize = 16.sp,
            fontWeight = if (editing) FontWeight.SemiBold else FontWeight.Medium,
            color = if (editing) Color.White else HdColors.TextSecondary,
        )
    }
}

@Composable
private fun WallpaperTile(label: String, preview: ImageBitmap?, selected: Boolean, modifier: Modifier, dimmed: Boolean = false, onClick: () -> Unit) {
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
            if (dimmed) Box(Modifier.fillMaxSize().background(DimOverlay))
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
        Text(label, fontSize = 15.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, color = if (selected) Color.White else HdColors.TextSecondary)
    }
}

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
