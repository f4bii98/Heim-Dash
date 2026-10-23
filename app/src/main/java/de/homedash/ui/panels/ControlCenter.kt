package de.homedash.ui.panels

import android.media.AudioManager
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.homedash.R
import de.homedash.ui.components.glass
import de.homedash.ui.components.pressable
import de.homedash.ui.faces.rememberNow
import de.homedash.ui.theme.HdColors
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val headerTime = DateTimeFormatter.ofPattern("HH:mm")
private val headerDate = DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN)

/** Kontrollzentrum, von der rechten oberen Ecke heruntergezogen. Helligkeit und Lautstärke wirken sofort. */
@Composable
fun ControlCenter(onOpenSettings: () -> Unit, onEditFaces: () -> Unit, onRingDoorbell: () -> Unit, modifier: Modifier = Modifier) {
    val now by rememberNow()
    val brightness = rememberBrightness()
    val volume = rememberVolume()
    Column(modifier.width(500.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.Bottom) {
            Text(now.format(headerTime), fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(12.dp))
            Text(now.format(headerDate), Modifier.padding(bottom = 5.dp), fontSize = 17.sp, color = HdColors.TextSecondary)
        }
        Row(Modifier.height(280.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            LevelSlider(brightness, R.drawable.ic_wb_sunny, "Helligkeit", Modifier.weight(1f).fillMaxHeight())
            LevelSlider(volume, R.drawable.ic_speaker, "Lautstärke", Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.weight(1.6f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ControlButton(R.drawable.ic_settings, "Einstellungen", onOpenSettings, Modifier.weight(1f).fillMaxWidth())
                ControlButton(R.drawable.ic_faces, "Faces anpassen", onEditFaces, Modifier.weight(1f).fillMaxWidth())
                ControlButton(R.drawable.ic_videocam, "Klingel testen", onRingDoorbell, Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

/** Ein Wert zwischen 0 und 1, der bei jeder Änderung sofort ans System geht. */
private class Level(initial: Float, private val apply: (Float) -> Unit) {
    var value by mutableFloatStateOf(initial)
        private set

    fun set(v: Float) {
        value = v.coerceIn(0f, 1f)
        apply(value)
    }
}

/** Helligkeit nur für das eigene Fenster, dafür braucht es keine Berechtigung. */
@Composable
private fun rememberBrightness(): Level {
    val activity = LocalActivity.current
    val context = LocalContext.current
    return remember(activity) {
        val window = activity?.window
        val current = window?.attributes?.screenBrightness?.takeIf { it >= 0f }
            ?: (Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f)
        Level(current) { v ->
            window?.let { it.attributes = it.attributes.apply { screenBrightness = v.coerceAtLeast(0.01f) } }
        }
    }
}

@Composable
private fun rememberVolume(): Level {
    val context = LocalContext.current
    return remember {
        val audio = context.getSystemService(AudioManager::class.java)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        Level(audio.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat()) { v ->
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v * max).roundToInt(), 0)
        }
    }
}

/** Senkrechter Regler wie im Kontrollzentrum von iOS: ziehen oder an die Stelle tippen. */
@Composable
private fun LevelSlider(level: Level, @DrawableRes icon: Int, label: String, modifier: Modifier) {
    Box(
        modifier
            .glass(RoundedCornerShape(30.dp))
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(level.value, 0f..1f)
            }
            .pointerInput(level) { detectTapGestures { level.set(1f - it.y / size.height) } }
            .pointerInput(level) {
                detectVerticalDragGestures { change, dy ->
                    change.consume()
                    level.set(level.value - dy / size.height)
                }
            },
    ) {
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(level.value)
                .background(Color.White.copy(alpha = 0.92f)),
        )
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = if (level.value > 0.16f) HdColors.TextOnLight else Color.White,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp).size(30.dp),
        )
    }
}

@Composable
private fun ControlButton(@DrawableRes icon: Int, label: String, onClick: () -> Unit, modifier: Modifier) {
    Row(
        modifier
            .pressable(onClick = onClick)
            .glass(RoundedCornerShape(26.dp))
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
    }
}
