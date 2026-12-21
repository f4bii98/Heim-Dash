package de.heimdash.ui.faces

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import de.heimdash.ui.car.FuelMap
import de.heimdash.ui.AppText
import androidx.compose.ui.res.stringResource
import de.heimdash.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.data.FuelOffer
import de.heimdash.data.StationResult
import de.heimdash.data.FuelPrices
import de.heimdash.data.fuelDistance
import de.heimdash.data.fuelPrice
import de.heimdash.ui.components.liquidGlass
import de.heimdash.ui.components.liquidPressScale
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.InterDisplay
import de.heimdash.ui.theme.LocalDimens

/**
 * Kachel „Spritpreise“ des Home-Faces: die günstigsten Tankstellen in der Nähe für die gewählte Sorte, so viele wie
 * Platz haben. Antippen öffnet die Tank-App, langes Drücken schaltet die Sorte durch (E5, E10, Diesel).
 */
@Composable
internal fun FaceFuelTile(modifier: Modifier, onClick: () -> Unit) {
    BoxWithConstraints(
        modifier.pressable(pressedScale = liquidPressScale(0.95f), onLongClick = { FuelPrices.cycle() }, onClick = onClick)
            .liquidGlass(LocalDimens.current.tileRadius),
    ) {
        val unit = maxHeight.value / 200f * 1.1f
        val rowH = 48f * unit
        val room = maxHeight.value - 14f * unit * 2 - 24f * unit
        val count = (room / rowH).toInt().coerceIn(1, 4)
        Column(Modifier.fillMaxSize().padding(horizontal = (14 * unit).dp, vertical = (12 * unit).dp)) {
            val results = FuelPrices.homeResults()
            val mappable = results.any { it.station.latitude != null && it.station.longitude != null }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.face_fuel_prices), fontSize = (14 * unit).sp, lineHeight = (17 * unit).sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, modifier = Modifier.weight(1f))
                if (mappable) Icon(
                    painterResource(if (FuelPrices.homeMap) R.drawable.ic_list else R.drawable.ic_travel_explore),
                    stringResource(if (FuelPrices.homeMap) R.string.fuel_list else R.string.fuel_back_map),
                    Modifier.size((27 * unit).dp).clickable { FuelPrices.toggleHomeMap() }.padding((4 * unit).dp), tint = Color.White,
                )
                Text(FuelPrices.fuel.label, fontSize = (13 * unit).sp, lineHeight = (17 * unit).sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary, maxLines = 1)
            }
            Spacer(Modifier.height((6 * unit).dp))
            when {
                !FuelPrices.hasSource -> Text(
                    FuelPrices.missingText(AppText.get(R.string.face_price_locked)),
                    fontSize = (13 * unit).sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary, maxLines = 4,
                )
                FuelPrices.homeMap && mappable -> FuelMap(results, null,
                    Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)), compact = true)
                results.isEmpty() -> Text(stringResource(R.string.face_no_station_fuel, FuelPrices.fuel.label), fontSize = (14 * unit).sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary, maxLines = 3)
                else -> Column(verticalArrangement = Arrangement.spacedBy((4 * unit).dp)) {
                    results.take(count).forEachIndexed { i, r -> StationLine(r, unit, cheapest = i == 0 && r.price != null) }
                }
            }
        }
    }
}

/** Eine Zeile: Preis groß (die günstigste grün), daneben Tankstelle und Entfernung. */
@Composable
internal fun FuelOfferRow(offer: FuelOffer, unit: Float, cheapest: Boolean) {
    StationLine(StationResult(offer.station, offer.price, offer.distanceKm), unit, cheapest)
}

@Composable
private fun StationLine(offer: StationResult, unit: Float, cheapest: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            offer.price?.let(::fuelPrice) ?: "–", Modifier.width((82 * unit).dp), fontFamily = InterDisplay, fontSize = (23 * unit).sp, lineHeight = (26 * unit).sp,
            fontWeight = FontWeight.Bold, color = if (cheapest) HdColors.SystemGreen else Color.White, maxLines = 1,
        )
        Column(Modifier.weight(1f)) {
            Text((if (offer.station.key in FuelPrices.favorites) "★ " else "") + offer.station.title, fontSize = (14 * unit).sp, lineHeight = (16 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(offer.station.city, fuelDistance(offer.km), offer.station.street).joinToString(" · "),
                fontSize = (12 * unit).sp, lineHeight = (14 * unit).sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
