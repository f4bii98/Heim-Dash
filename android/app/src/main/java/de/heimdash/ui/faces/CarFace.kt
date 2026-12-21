package de.heimdash.ui.faces

import androidx.compose.ui.res.stringResource
import de.heimdash.ui.AppText
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.Car
import de.heimdash.data.CarSnapshot
import de.heimdash.data.FuelPrices
import de.heimdash.ui.car.Ring
import de.heimdash.ui.car.Stage
import de.heimdash.ui.car.carLevelColor
import de.heimdash.ui.car.carWarningColor
import de.heimdash.ui.components.SquircleShape
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.InterDisplay
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Top = Color(0xFF222B3A)
private val Bottom = Color(0xFF07090D)
private val Card = Color.White.copy(alpha = 0.08f)
private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")
private val dateFormat get() = de.heimdash.ui.AppFormat.date("EEEEdMMMM")

/**
 * Face „Auto“: Uhrzeit und Datum groß oben links, das Fahrzeug im Lichtkegel in der Mitte, unten Tank bzw. Akku mit
 * Reichweite, Verschluss und Standort sowie die Meldungen („Alles in Ordnung“ oder was nicht stimmt). Die Mitte
 * oben bleibt für die Live-Lasche frei. Antippen öffnet die Auto-App.
 */
@Composable
fun CarFace(onOpen: () -> Unit) {
    val now by rememberNow()
    val car = Car.snapshot
    LaunchedEffect(car?.imagePath?.substringBefore('?')) { Car.loadImage() }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Top, Bottom))).pressable(pressedScale = 1f, onClick = onOpen)) {
        Box(Modifier.fillMaxSize().padding(top = 70.dp, bottom = 190.dp)) { Stage() }
        val image = Car.image
        if (car != null) {
            Box(Modifier.fillMaxSize().padding(start = 120.dp, end = 120.dp, top = 96.dp, bottom = 210.dp), contentAlignment = Alignment.Center) {
                if (image != null) Image(image, car.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                else Icon(painterResource(R.drawable.ic_directions_car), null, tint = Color.White.copy(alpha = 0.3f), modifier = Modifier.size(160.dp))
            }
        }
        Column(Modifier.padding(start = 44.dp, top = 30.dp)) {
            Text(now.format(clockFormat), fontFamily = InterDisplay, fontSize = 92.sp, lineHeight = 94.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text(now.format(dateFormat), fontSize = 20.sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary)
        }
        if (car == null) {
            Text(
                Car.missingText(AppText.get(R.string.face_car_locked)),
                Modifier.align(Alignment.Center).padding(horizontal = 80.dp), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary,
            )
        } else {
            Column(Modifier.align(Alignment.TopEnd).padding(end = 44.dp, top = 38.dp), horizontalAlignment = Alignment.End) {
                Text(car.model ?: car.name, fontFamily = InterDisplay, fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(listOfNotNull("BMW", car.color).joinToString(" · "), fontSize = 16.sp, color = HdColors.TextSecondary, maxLines = 1)
            }
            Stats(car, Modifier.align(Alignment.BottomCenter).padding(horizontal = 40.dp, vertical = 34.dp))
        }
    }
}

@Composable
private fun Stats(car: CarSnapshot, modifier: Modifier) {
    Row(modifier.fillMaxWidth().height(138.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Panel(Modifier.weight(1.1f)) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                car.fuelPercent?.let { Ring(it, if (car.electric) stringResource(R.string.face_battery) else stringResource(R.string.face_tank), Modifier.size(112.dp)) }
                car.chargePercent?.let { c -> if (car.fuelPercent == null) Ring(c, if (car.charging) stringResource(R.string.face_charging) else stringResource(R.string.face_battery), Modifier.size(112.dp)) }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(stringResource(R.string.face_range), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary)
                    Text(
                        car.rangeKm?.let { "%,d km".format(Locale.getDefault(), it) } ?: "–", fontFamily = InterDisplay, fontSize = 36.sp, lineHeight = 40.sp,
                        fontWeight = FontWeight.Bold, color = carLevelColor(car.level), maxLines = 1,
                    )
                }
            }
        }
        Panel(Modifier.weight(0.9f)) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                Status(car.locked, car.lockText ?: AppText.get(R.string.face_lock_unknown), if (car.locked == true) R.drawable.ic_lock else R.drawable.ic_lock_open, if (car.locked == true) HdColors.SystemGreen else HdColors.SystemOrange)
                Spacer(Modifier.height(12.dp))
                Status(true, car.location ?: AppText.get(R.string.face_location_unknown), if (car.atHome) R.drawable.ic_home else R.drawable.ic_location_on, if (car.atHome) HdColors.SystemBlue else Color.White)
            }
        }
        if (!car.electric) Panel(Modifier.weight(1.25f)) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                Text(stringResource(R.string.face_fuel_prices_fuel, FuelPrices.fuel.label), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary, maxLines = 1)
                val offers = FuelPrices.offers(2)
                if (!FuelPrices.hasSource || offers.isEmpty()) {
                    Text(
                        if (!FuelPrices.hasSource) FuelPrices.missingText(AppText.get(R.string.face_price_locked)) else AppText.get(R.string.face_no_open_station),
                        fontSize = 13.sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary, maxLines = 3,
                    )
                } else offers.forEachIndexed { i, o -> FuelOfferRow(o, 0.82f, cheapest = i == 0) }
            }
        }
        Panel(Modifier.weight(1.15f)) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                if (car.allClear) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ic_check), null, tint = HdColors.SystemGreen, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.face_all_good), fontSize = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                } else {
                    car.warnings.take(3).forEach { w ->
                        Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(carWarningColor(w)))
                            Spacer(Modifier.width(10.dp))
                            Text(w.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (car.warnings.size > 3) Text(stringResource(R.string.face_plus_more, car.warnings.size - 3), fontSize = 14.sp, color = HdColors.TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun Status(@Suppress("UNUSED_PARAMETER") ok: Boolean?, text: String, icon: Int, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.18f)).padding(8.dp)) {
            Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Panel(modifier: Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxHeight().clip(SquircleShape(28.dp)).background(Card).padding(horizontal = 22.dp, vertical = 14.dp)) { content() }
}
