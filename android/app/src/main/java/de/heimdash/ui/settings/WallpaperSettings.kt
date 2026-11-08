package de.heimdash.ui.settings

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
    RowSection(
        "Hintergrund",
        footnote = "„Foto“ zeigt die Bilder, die du unter „Fotos senden“ mit dem Ziel „Hintergrund“ schickst, sonst das eingebaute Foto. " +
            "Die anderen Hintergründe sind gezeichnet.",
    ) {
        val kinds = WallpaperKind.entries
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            kinds.chunked(4).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    row.forEach { kind ->
                        WallpaperTile(kind, previews[kind], kind == WallpaperChoice.kind, Modifier.weight(1f)) {
                            WallpaperChoice.select(context, kind)
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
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
