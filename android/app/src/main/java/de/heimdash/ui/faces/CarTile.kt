package de.heimdash.ui.faces

import de.heimdash.ui.AppText
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.Car
import de.heimdash.ui.car.carLevelColor
import de.heimdash.ui.car.carWarningColor
import de.heimdash.ui.components.liquidGlass
import de.heimdash.ui.components.liquidPressScale
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.InterDisplay
import de.heimdash.ui.theme.LocalDimens
import java.util.Locale

/**
 * Kachel „Auto“ des Home-Faces: oben links der Name, oben rechts Schloss und Standort als Badges wie die Lampen bei den
 * Räumen; darunter Tank- bzw. Akkustand und Reichweite und, wenn etwas nicht stimmt, die erste Meldung in Orange bzw.
 * Rot. Breit (2×1) steht das Fahrzeugbild daneben. Antippen öffnet die Auto-App.
 */
@Composable
internal fun FaceCarTile(wide: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val car = Car.snapshot
    LaunchedEffect(car?.imagePath?.substringBefore('?')) { Car.loadImage() }
    BoxWithConstraints(
        modifier.pressable(pressedScale = liquidPressScale(0.95f), onClick = onClick).liquidGlass(LocalDimens.current.tileRadius),
    ) {
        val unit = maxHeight.value / 200f
        val pad = (14 * unit).dp
        if (car == null) {
            Column(Modifier.fillMaxSize().padding(pad), verticalArrangement = Arrangement.Center) {
                Text(stringResource(R.string.face_car), fontSize = (15 * unit).sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                Spacer(Modifier.height((6 * unit).dp))
                Text(
                    Car.missingText(AppText.get(R.string.face_car_locked_tap)),
                    fontSize = (13 * unit).sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary, maxLines = 4,
                )
            }
            return@BoxWithConstraints
        }
        // Kleine Kachel: größere Schrift.
        val big = if (wide) 1.15f else 1.6f
        val level = car.level
        val tint = carLevelColor(level)
        val warning = car.warnings.firstOrNull()
        val lines = warning?.title?.let { if (car.warnings.size > 1) "$it +${car.warnings.size - 1}" else it }
        Row(Modifier.fillMaxSize().padding(pad)) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                // Nur der Name; klein reicht „M240i“, damit neben den Badges Platz bleibt.
                Text(
                    if (wide) car.model ?: car.name else (car.model ?: car.name).substringBefore(' '),
                    fontSize = (15 * unit * (if (wide) 1.1f else 1.2f)).sp, lineHeight = (18 * unit * 1.2f).sp, fontWeight = FontWeight.SemiBold,
                    color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = (if (wide) 0f else 56f * unit).dp),
                )
                Column {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            level?.let { "$it" } ?: "–", fontFamily = InterDisplay, fontSize = (46 * unit * big).sp, lineHeight = (48 * unit * big).sp,
                            fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1,
                        )
                        Text(
                            "%", fontSize = (18 * unit * big).sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary,
                            modifier = Modifier.padding(start = (2 * unit).dp, bottom = (7 * unit * big).dp),
                        )
                    }
                    Text(
                        car.rangeKm?.let { (if (wide) AppText.get(R.string.face_range_km) else "%,d km").format(Locale.getDefault(), it) } ?: if (car.electric) AppText.get(R.string.face_battery) else AppText.get(R.string.face_tank),
                        fontSize = (14 * unit * big).sp, lineHeight = (17 * unit * big).sp, fontWeight = FontWeight.SemiBold,
                        color = if ((level ?: 100) <= 30) tint else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height((5 * unit).dp))
                    Text(
                        lines ?: AppText.get(R.string.face_all_good),
                        fontSize = (12.5f * unit * big).sp, lineHeight = (15 * unit * big).sp, fontWeight = FontWeight.Medium,
                        color = if (warning != null) carWarningColor(warning) else HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            val image = Car.image
            if (wide && image != null) {
                Spacer(Modifier.width((8 * unit).dp))
                Box(Modifier.weight(1.15f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Image(image, car.name, Modifier.fillMaxWidth(), contentScale = ContentScale.Fit)
                }
            }
        }
        // Schloss und Standort als kleine Badges oben rechts in der Karte.
        Row(Modifier.align(Alignment.TopEnd).padding(top = pad, end = pad), horizontalArrangement = Arrangement.spacedBy((4 * unit).dp)) {
            car.locked?.let { locked ->
                CarBadge(if (locked) R.drawable.ic_lock else R.drawable.ic_lock_open, if (locked) HdColors.SystemGreen else HdColors.SystemOrange, unit)
            }
            CarBadge(if (car.atHome) R.drawable.ic_home else R.drawable.ic_location_on, if (car.atHome) HdColors.SystemBlue else Color.White, unit)
        }
    }
}

/** Kleine runde Marke mit Symbol, im Stil der Lampen-Badges auf den Raum-Kacheln. */
@Composable
private fun CarBadge(icon: Int, tint: Color, scale: Float) {
    Box(
        Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.22f)).padding(horizontal = (7 * scale).dp, vertical = (5 * scale).dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size((15 * scale).dp))
    }
}
