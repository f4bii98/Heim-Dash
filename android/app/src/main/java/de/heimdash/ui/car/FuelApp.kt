package de.heimdash.ui.car

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.*

internal val Ink = Color(0xFF0C1926)
internal val Mint = Color(0xFF6EEAC4)
private val Panel = Color(0xFF203347)
private val Soft = Color(0xFFBED0DF)

@Composable
internal fun FuelButton(label: String, active: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(14.dp)).background(if (active) Mint else Panel)
        .clickable(onClick = onClick).heightIn(min = 42.dp).widthIn(min = 44.dp).padding(horizontal = 13.dp),
        contentAlignment = Alignment.Center) {
        Text(label, color = if (active) Ink else Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
    }
}

@Composable
private fun Star(station: FuelStation) {
    val pinned = station.key in FuelPrices.favorites
    val desc = stringResource(if (pinned) R.string.fuel_unpin else R.string.fuel_pin)
    Box(Modifier.size(46.dp).semantics { contentDescription = desc }.clickable { FuelPrices.toggleFavorite(station.key) },
        contentAlignment = Alignment.Center) {
        Text(if (pinned) "★" else "☆", color = if (pinned) Color(0xFFFFCF61) else Soft, fontSize = 26.sp)
    }
}

@Composable
private fun StationRow(r: StationResult, active: Boolean, best: Boolean, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(if (active) Panel else Color.White.copy(alpha = 0.045f))
        .clickable(onClick = choose).padding(vertical = 10.dp).padding(end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Star(r.station)
        Column(Modifier.weight(1f)) {
            Text(r.station.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(r.station.city, fuelDistance(r.km)).joinToString(" · "), color = Mint, fontSize = 14.sp)
            r.station.street?.let { Text(it, color = Soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Text(r.price?.let(::fuelPrice) ?: "–", color = if (best) Mint else Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun FuelApp(modifier: Modifier = Modifier) {
    var nearest by remember { mutableStateOf(false) }
    var pinned by remember { mutableStateOf(false) }
    var radius by remember { mutableStateOf<Int?>(null) }
    var selected by remember { mutableStateOf<String?>(null) }
    var wide by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(false) }
    val origin = FuelPrices.location
    val type = FuelPrices.fuel
    val results = findStations(FuelPrices.stations, type, origin, nearest && origin != null,
        radius.takeIf { origin != null }, FuelPrices.favorites.takeIf { pinned })
    val current = results.find { it.station.key == selected } ?: results.firstOrNull()
    val list = rememberLazyListState()
    LaunchedEffect(nearest, pinned, radius, FuelPrices.fromCar, type) { selected = null; list.scrollToItem(0) }
    LaunchedEffect(selected, wide) {
        val index = results.indexOfFirst { it.station.key == selected }
        if (!wide && index >= 0 && list.layoutInfo.visibleItemsInfo.none { it.index == index }) list.scrollToItem(index)
    }
    Column(Modifier.fillMaxSize().background(Ink).then(modifier).padding(horizontal = 20.dp).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().height(80.dp).padding(horizontal = 80.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.fuel_app), Modifier.padding(end = 14.dp), fontSize = 26.sp, color = Color.White, fontWeight = FontWeight.Bold)
            FuelType.entries.forEach { t -> FuelButton(t.label, t == type) { FuelPrices.select(t) } }
            FuelButton("★ " + stringResource(R.string.fuel_favs), pinned) { pinned = !pinned }
            FuelButton(stringResource(if (wide) R.string.fuel_list else R.string.fuel_map)) { wide = !wide }
        }
        if (!FuelPrices.hasSource) {
            Text(FuelPrices.missingText(stringResource(R.string.carapp_price_sensors_locked)), color = Soft)
            if (FuelPrices.hiddenSources.isNotEmpty()) FuelButton(stringResource(R.string.carapp_allow)) {
                val rules = EntityAccess.rules.value
                EntityAccess.update(rules.copy(entities = rules.entities + FuelPrices.hiddenSources))
            }
            return@Column
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically) {
            FuelButton(stringResource(R.string.fuel_low), !nearest || origin == null) { nearest = false }
            if (origin != null) {
                FuelButton(stringResource(R.string.fuel_near), nearest) { nearest = true }
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.fuel_from), color = Soft)
                if (FuelPrices.home != null) FuelButton(stringResource(R.string.fuel_home), !FuelPrices.fromCar) { FuelPrices.chooseOrigin(false) }
                if (FuelPrices.carLocation != null) FuelButton(stringResource(R.string.app_car), FuelPrices.fromCar) { FuelPrices.chooseOrigin(true) }
                Spacer(Modifier.width(6.dp))
                listOf(null, 2, 5, 10, 20).forEach { km ->
                    FuelButton(km?.let { "$it km" } ?: stringResource(R.string.fuel_all), radius == km) { radius = km }
                }
            } else Text(stringResource(R.string.fuel_no_origin), color = Soft)
        }
        if (current == null) {
            Text(stringResource(if (pinned && FuelPrices.stations.none { it.key in FuelPrices.favorites }) R.string.fuel_empty_favs else R.string.fuel_empty), color = Soft)
            return@Column
        }
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (!wide) {
                val best = results.mapNotNull { it.price }.minOrNull()
                LazyColumn(Modifier.fillMaxWidth(0.36f), state = list, verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    items(results, key = { it.station.key }) { r ->
                        StationRow(r, r == current, r.price != null && r.price == best) { selected = r.station.key }
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val panel = Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(22.dp))
                if (history) FuelChart(current, type, panel)
                else FuelMap(results, current.station.key, panel) { selected = it }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Star(current.station)
                    FuelButton(stringResource(if (history) R.string.fuel_back_map else R.string.fuel_history), history) { history = !history }
                    Column {
                        Text(listOfNotNull(current.station.title, current.station.city, fuelDistance(current.km)).joinToString(" · "),
                            color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(FuelType.entries.joinToString("    ") { it.name + " " + (current.station.prices[it]?.let(::fuelPrice) ?: "–") },
                            color = Mint, fontSize = 15.sp)
                    }
                    val index = results.indexOf(current)
                    if (results.size > 1) {
                        FuelButton("‹") { selected = results[(index + results.size - 1) % results.size].station.key }
                        FuelButton("›") { selected = results[(index + 1) % results.size].station.key }
                    }
                }
            }
        }
        Text("Tankerkönig   ·   €/l   ·   " + stringResource(R.string.fuel_scope), color = Soft, fontSize = 12.sp)
    }
}
