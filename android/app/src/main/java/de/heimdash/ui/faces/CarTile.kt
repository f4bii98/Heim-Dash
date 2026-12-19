package de.heimdash.ui.faces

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
import de.heimdash.ui.car.CarAccent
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
 * Kachel „Auto“ des Home-Faces: Tank- bzw. Akkustand und Reichweite auf einen Blick, darunter entweder der Zustand
 * („Verriegelt · Zuhause“) oder, wenn etwas nicht stimmt, die erste Meldung in Orange bzw. Rot. Breit (2×1) steht das
 * Fahrzeugbild daneben. Antippen öffnet die Auto-App.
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_directions_car), null, tint = CarAccent, modifier = Modifier.size((16 * unit).dp))
                    Spacer(Modifier.width((6 * unit).dp))
                    Text("Auto", fontSize = (14 * unit).sp, fontWeight = FontWeight.SemiBold, color = CarAccent)
                }
                Spacer(Modifier.height((6 * unit).dp))
                Text(
                    Car.missingText("Auto-Sensoren gesperrt: antippen zum Freigeben"),
                    fontSize = (13 * unit).sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary, maxLines = 4,
                )
            }
            return@BoxWithConstraints
        }
        val level = car.level
        val tint = carLevelColor(level)
        val warning = car.warnings.firstOrNull()
        val lines = warning?.title?.let { if (car.warnings.size > 1) "$it +${car.warnings.size - 1}" else it }
        Row(Modifier.fillMaxSize().padding(pad)) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_directions_car), null, tint = CarAccent, modifier = Modifier.size((16 * unit).dp))
                    Spacer(Modifier.width((6 * unit).dp))
                    Text(car.model ?: "Auto", fontSize = (14 * unit).sp, lineHeight = (17 * unit).sp, fontWeight = FontWeight.SemiBold, color = CarAccent, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (warning != null) {
                        Spacer(Modifier.width((6 * unit).dp))
                        Box(Modifier.size((9 * unit).dp).clip(CircleShape).background(carWarningColor(warning)))
                    }
                }
                Column {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            level?.let { "$it" } ?: "–", fontFamily = InterDisplay, fontSize = (44 * unit).sp, lineHeight = (46 * unit).sp,
                            fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1,
                        )
                        Text("%", fontSize = (18 * unit).sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary, modifier = Modifier.padding(start = (2 * unit).dp, bottom = (7 * unit).dp))
                    }
                    Text(
                        car.rangeKm?.let { "%,d km Reichweite".format(Locale.GERMAN, it) } ?: if (car.electric) "Akku" else "Tank",
                        fontSize = (14 * unit).sp, lineHeight = (17 * unit).sp, fontWeight = FontWeight.SemiBold, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height((5 * unit).dp))
                    Text(
                        lines ?: car.statusLine.ifEmpty { "Alles in Ordnung" },
                        fontSize = (12.5f * unit).sp, lineHeight = (15 * unit).sp, fontWeight = FontWeight.Medium,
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
    }
}
