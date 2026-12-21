package de.heimdash.ui.car

import de.heimdash.ui.AppText
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.AccessRules
import de.heimdash.data.Car
import de.heimdash.data.CarSnapshot
import de.heimdash.data.CarTyre
import de.heimdash.data.CarWarning
import de.heimdash.data.EntityAccess
import de.heimdash.data.FuelPrices
import de.heimdash.data.FuelType
import de.heimdash.data.carAge
import de.heimdash.ui.components.AppScaffold
import de.heimdash.ui.components.EdgeBackground
import de.heimdash.ui.components.SquircleShape
import de.heimdash.ui.components.pressable
import de.heimdash.ui.faces.FuelOfferRow
import de.heimdash.ui.faces.rememberNow
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.InterDisplay
import java.time.ZoneId
import java.util.Locale

private val Top = Color(0xFF222B3A)
private val Bottom = Color(0xFF07090D)
private val Card = Color.White.copy(alpha = 0.07f)

/** Blau des Autos; wird bei knappem Tank orange und bei fast leerem rot. */
internal val CarAccent = Color(0xFF5AB0FF)

internal fun carLevelColor(percent: Int?): Color = when {
    percent == null -> CarAccent
    percent <= 15 -> HdColors.SystemRed
    percent <= 30 -> HdColors.SystemOrange
    else -> CarAccent
}

internal fun carWarningColor(w: CarWarning): Color = if (w.severe) HdColors.SystemRed else HdColors.SystemOrange

private fun km(value: Int?): String = if (value == null) "–" else "%,d".format(Locale.getDefault(), value)

/**
 * Auto-App: links das Fahrzeug groß auf dunklem Verlauf mit weichem Lichtkegel, Modell, Farbe und Stand; rechts Tank
 * bzw. Akku mit Reichweite, Meldungen („Alles in Ordnung“ oder was nicht stimmt), Verschluss, Reifendruck und Service.
 * Alles kommt über die BMW-CarData-Integration aus Home Assistant.
 */
@Composable
fun CarApp(modifier: Modifier = Modifier) {
    val now by rememberNow()
    val car = Car.snapshot
    LaunchedEffect(car?.imagePath?.substringBefore('?')) { Car.loadImage() }
    AppScaffold(
        stringResource(R.string.carapp_title),
        modifier.background(Brush.verticalGradient(listOf(Top, Bottom))),
        background = EdgeBackground.Solid(Top),
        titleColor = Color.White,
    ) { padding ->
        if (car == null) {
            Missing(Modifier.fillMaxSize().padding(padding).padding(40.dp))
            return@AppScaffold
        }
        Row(Modifier.fillMaxSize().padding(padding).padding(horizontal = 40.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            Hero(car, carAge(car.updated, now.atZone(ZoneId.systemDefault()).toInstant()), Modifier.weight(1.15f).fillMaxHeight())
            Details(car, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun Missing(modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(painterResource(R.drawable.ic_directions_car), null, tint = CarAccent, modifier = Modifier.size(72.dp))
        Spacer(Modifier.height(16.dp))
        Text(Car.missingText(AppText.get(R.string.carapp_sensors_locked)), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        if (Car.hiddenSources.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Pill(stringResource(R.string.carapp_allow)) {
                val rules: AccessRules = EntityAccess.rules.value
                EntityAccess.update(rules.copy(entities = rules.entities + Car.hiddenSources))
            }
        }
    }
}

// ---------------------------------------------------------------- Links: das Auto

@Composable
private fun Hero(car: CarSnapshot, age: String?, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.padding(top = 4.dp)) {
            Text(
                listOfNotNull("BMW", car.color).joinToString(" · ").uppercase(Locale.getDefault()),
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.6.sp, color = CarAccent,
            )
            Text(car.model ?: car.name, fontFamily = InterDisplay, fontSize = 46.sp, lineHeight = 50.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(car.statusLine.takeIf { it.isNotEmpty() }, age?.let { stringResource(R.string.carapp_as_of, it) }).joinToString(" · "),
                fontSize = 17.sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary, maxLines = 1,
            )
        }
        Box(Modifier.fillMaxWidth().weight(1f).padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
            Stage()
            val image = Car.image
            if (image != null) {
                Image(image, car.name, Modifier.fillMaxSize().padding(horizontal = 8.dp), contentScale = ContentScale.Fit)
            } else {
                Icon(painterResource(R.drawable.ic_directions_car), null, tint = Color.White.copy(alpha = 0.35f), modifier = Modifier.size(140.dp))
            }
        }
        val context = androidx.compose.ui.platform.LocalContext.current
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) scope.launch(kotlinx.coroutines.Dispatchers.IO)  { Car.setCustomImage(context, uri) }
        }
        Row(Modifier.padding(bottom = 28.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill(if (Car.hasCustomImage) stringResource(R.string.carapp_change_image) else stringResource(R.string.carapp_own_image)) { pick.launch("image/*") }
            if (Car.hasCustomImage) Pill(stringResource(R.string.carapp_reset)) { Car.clearCustomImage() }
            car.lockText?.let { Chip(it, if (car.locked == true) HdColors.SystemGreen else HdColors.SystemOrange, R.drawable.ic_lock) }
            car.location?.let { Chip(it, CarAccent, R.drawable.ic_location_on) }
            car.odometerKm?.let { Chip("${km(it)} km", Color.White.copy(alpha = 0.7f), R.drawable.ic_road) }
        }
    }
}

/** Bühne unter dem Auto: weicher Lichtkegel von oben und ein Schattenoval am Boden. */
@Composable
internal fun Stage() {
    Canvas(Modifier.fillMaxSize()) {
        drawCircle(
            Brush.radialGradient(listOf(CarAccent.copy(alpha = 0.30f), Color.Transparent), center = Offset(size.width / 2, size.height * 0.45f), radius = size.width * 0.55f),
            radius = size.width * 0.55f, center = Offset(size.width / 2, size.height * 0.45f),
        )
        val w = size.width * 0.78f
        val h = size.height * 0.14f
        val topLeft = Offset((size.width - w) / 2, size.height * 0.72f)
        drawOval(
            Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent), center = Offset(size.width / 2, topLeft.y + h / 2), radius = w / 2),
            topLeft = topLeft, size = Size(w, h),
        )
    }
}

@Composable
private fun Chip(text: String, tint: Color, icon: Int) {
    Row(
        Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.09f)).padding(start = 12.dp, end = 16.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun Pill(text: String, onClick: () -> Unit) {
    Text(
        text, Modifier.clip(CircleShape).background(CarAccent).pressable(pressedScale = 0.96f, onClick = onClick).padding(horizontal = 22.dp, vertical = 11.dp),
        fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.Black,
    )
}

// ---------------------------------------------------------------- Rechts: Karten

@Composable
private fun Details(car: CarSnapshot, modifier: Modifier) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.height(2.dp))
        Energy(car)
        Messages(car)
        if (!car.electric) Fuel()
        if (car.tyres.isNotEmpty()) Tyres(car.tyres)
        if (car.services.isNotEmpty()) Services(car)
    }
}

@Composable
private fun Section(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(SquircleShape(26.dp)).background(Card).padding(20.dp)) {
        Text(title.uppercase(Locale.getDefault()), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp, color = HdColors.TextSecondary)
        Spacer(Modifier.height(12.dp))
        content()
    }
}

/** Tank und, bei Elektro und Hybrid, Akku als Ringe; daneben die Reichweite. */
@Composable
private fun Energy(car: CarSnapshot) {
    Section(if (car.electric) stringResource(R.string.carapp_battery) else if (car.chargePercent != null) stringResource(R.string.carapp_tank_and_battery) else stringResource(R.string.carapp_tank)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            car.fuelPercent?.let { Ring(it, stringResource(R.string.carapp_tank), Modifier.size(132.dp)) }
            if (car.fuelPercent != null && car.chargePercent != null) Spacer(Modifier.width(18.dp))
            car.chargePercent?.let { Ring(it, if (car.charging) stringResource(R.string.carapp_charging) else stringResource(R.string.carapp_battery), Modifier.size(132.dp)) }
            if (car.fuelPercent == null && car.chargePercent == null) Text(stringResource(R.string.carapp_no_levels), fontSize = 16.sp, color = HdColors.TextSecondary)
            Spacer(Modifier.width(24.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.carapp_range), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary)
                Text(
                    car.rangeKm?.let { "${km(it)} km" } ?: "–", fontFamily = InterDisplay, fontSize = 44.sp, lineHeight = 48.sp, fontWeight = FontWeight.Bold,
                    color = carLevelColor(car.level), maxLines = 1,
                )
                if (car.chargePercent != null && car.fuelPercent != null && car.electricRangeKm != null) {
                    Text(stringResource(R.string.carapp_electric_range, km(car.electricRangeKm)), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary)
                }
            }
        }
    }
}

@Composable
internal fun Ring(percent: Int, label: String, modifier: Modifier) {
    val color = carLevelColor(percent)
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(8.dp)) {
            val stroke = Stroke(width = 13.dp.toPx(), cap = StrokeCap.Round)
            drawArc(Color.White.copy(alpha = 0.11f), 135f, 270f, false, style = stroke)
            drawArc(color, 135f, 270f * percent.coerceIn(0, 100) / 100f, false, style = stroke)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$percent", fontFamily = InterDisplay, fontSize = 38.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
            Text("% $label", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary)
        }
    }
}

/** „Alles in Ordnung“ oder jede Meldung einzeln: Fahrzeugwarnungen, offene Türen, niedriger Reifendruck, fälliger Service. */
@Composable
private fun Messages(car: CarSnapshot) {
    Section(stringResource(R.string.carapp_messages)) {
        if (car.allClear) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(HdColors.SystemGreen.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_check), null, tint = HdColors.SystemGreen, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(stringResource(R.string.carapp_all_good), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (car.open.isEmpty()) stringResource(R.string.carapp_all_closed) else stringResource(R.string.carapp_open_suffix, car.open.joinToString(", ")), fontSize = 14.sp, color = HdColors.TextSecondary)
                }
            }
        } else {
            car.warnings.forEachIndexed { i, w ->
                if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.08f)))
                Row(Modifier.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(11.dp).clip(CircleShape).background(carWarningColor(w)))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(w.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        w.detail?.let { Text(it, fontSize = 14.sp, color = HdColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }
    }
}

/** Reifendruck wie von oben aufs Auto geschaut: vorn oben, hinten unten, links und rechts nebeneinander. */
@Composable
private fun Tyres(tyres: List<CarTyre>) {
    Section(stringResource(R.string.carapp_tyre_pressure)) {
        listOf("vorne" to stringResource(R.string.carapp_front), "hinten" to stringResource(R.string.carapp_rear)).forEach { (row, rowLabel) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("links" to stringResource(R.string.carapp_left), "rechts" to stringResource(R.string.carapp_right)).forEach { (side, sideLabel) ->
                    val t = tyres.firstOrNull { it.position == "$row $side" }
                    Row(
                        Modifier.weight(1f).clip(SquircleShape(16.dp)).background(Color.White.copy(alpha = 0.06f)).padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("$rowLabel $sideLabel".replaceFirstChar { it.uppercase(Locale.getDefault()) }, Modifier.weight(1f), fontSize = 14.sp, color = HdColors.TextSecondary, maxLines = 1)
                        Text(
                            t?.kPa?.let { "%.1f".format(Locale.getDefault(), it / 100.0) } ?: "–", fontSize = 19.sp, fontWeight = FontWeight.SemiBold,
                            color = if (t?.low == true) HdColors.SystemRed else Color.White,
                        )
                        Text(" bar", fontSize = 13.sp, color = HdColors.TextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun Services(car: CarSnapshot) {
    Section(stringResource(R.string.carapp_service)) {
        car.services.forEachIndexed { i, s ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.08f)))
            Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(if (s.ok) HdColors.SystemGreen else HdColors.SystemOrange))
                Spacer(Modifier.width(14.dp))
                Text(s.title, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(s.due?.let { stringResource(R.string.carapp_until, it) }, s.remainingKm?.let { "${km(it)} km" }).joinToString(" · "),
                    fontSize = 15.sp, color = HdColors.TextSecondary, maxLines = 1,
                )
            }
        }
    }
}

/** Günstigste Tankstellen in der Nähe, mit Wahl der Sorte. Die Preise kommen aus der Tankerkönig-Integration. */
@Composable
private fun Fuel() {
    Section(stringResource(R.string.carapp_fuel_nearby)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FuelType.entries.forEach { t ->
                val on = FuelPrices.fuel == t
                Text(
                    t.label, Modifier.clip(CircleShape).background(if (on) CarAccent else Color.White.copy(alpha = 0.1f)).pressable(pressedScale = 0.95f) { FuelPrices.select(t) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (on) Color.Black else Color.White,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        val offers = FuelPrices.offers(5)
        when {
            !FuelPrices.hasSource -> {
                Text(FuelPrices.missingText(AppText.get(R.string.carapp_price_sensors_locked)), fontSize = 15.sp, color = HdColors.TextSecondary)
                if (FuelPrices.hiddenSources.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Pill(stringResource(R.string.carapp_allow)) {
                        val rules: AccessRules = EntityAccess.rules.value
                        EntityAccess.update(rules.copy(entities = rules.entities + FuelPrices.hiddenSources))
                    }
                }
            }
            offers.isEmpty() -> Text(stringResource(R.string.carapp_no_station, FuelPrices.fuel.label), fontSize = 15.sp, color = HdColors.TextSecondary)
            else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                offers.forEachIndexed { i, o -> FuelOfferRow(o, 1.25f, cheapest = i == 0) }
            }
        }
    }
}
