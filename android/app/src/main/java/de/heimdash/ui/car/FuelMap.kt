package de.heimdash.ui.car

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.*
import kotlinx.coroutines.*
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import kotlin.math.*

private object StreetTiles {
    private var client: OkHttpClient? = null
    private val io = Dispatchers.IO.limitedParallelism(4)

    @Synchronized private fun client(context: Context) = client ?: OkHttpClient.Builder()
        .cache(Cache(context.cacheDir.resolve("osm-tiles"), 64L * 1024 * 1024))
        .build().also { client = it }

    suspend fun load(context: Context, path: String) = withContext(io) {
        val request = Request.Builder().url("https://tile.openstreetmap.org/$path.png")
            .header("User-Agent", "HeimDash/1.0 (Android; https://github.com/f4bii98/Heim-Dash)").build()
        try {
            client(context).newCall(request).execute().use {
                if (it.isSuccessful) it.body.byteStream().let { stream -> BitmapFactory.decodeStream(stream)?.asImageBitmap() }
                else null
            }
        } catch (_: IOException) { null }
    }
}

@Composable
private fun Tile(path: String, modifier: Modifier) {
    val context = LocalContext.current.applicationContext
    val bitmap by produceState<ImageBitmap?>(null, path) {
        delay(120) // Only request tiles that remain visible after a gesture.
        value = StreetTiles.load(context, path)
    }
    bitmap?.let { Image(it, null, modifier) }
}

@Composable
internal fun FuelMap(
    results: List<StationResult>, selected: String?, modifier: Modifier,
    compact: Boolean = false, onPick: (String) -> Unit = {},
) {
    val pins = results.mapNotNull { result ->
        val s = result.station
        result to project(s.latitude ?: return@mapNotNull null, s.longitude ?: return@mapNotNull null)
    }
    BoxWithConstraints(modifier.clipToBounds().background(Color(0xFF35465A)), contentAlignment = Alignment.TopStart) {
        if (pins.isEmpty()) {
            Text(stringResource(R.string.fuel_no_coords), Modifier.align(Alignment.Center), color = Color.White)
            return@BoxWithConstraints
        }
        val w = maxWidth.value.toDouble()
        val h = maxHeight.value.toDouble()
        val points = pins.map { it.second }.toSet()
        val inset = if (compact) 0.0 else 56.0
        val initial = remember(points, w, h) {
            fitStations(points.toList(), w - inset, h + 40).move(-inset / 2, 14.0, 1.0)
        }
        var view by remember(initial) { mutableStateOf(initial) }
        LaunchedEffect(selected, initial) {
            val p = pins.find { it.first.station.key == selected }?.second ?: return@LaunchedEffect
            if (abs(p.x - view.center.x) * view.scale > w / 2 - 60 || abs(p.y - view.center.y) * view.scale > h / 2 - 55)
                view = view.copy(center = p)
        }
        val gestures = if (compact) Modifier else Modifier.pointerInput(initial) {
            detectTransformGestures { focus, pan, zoom, _ ->
                view = view.move(pan.x / density.toDouble(), pan.y / density.toDouble(), zoom.toDouble(),
                    (focus.x - size.width / 2) / density.toDouble(), (focus.y - size.height / 2) / density.toDouble())
            }
        }
        Box(Modifier.fillMaxSize().then(gestures)) {
            val z = view.zoom.roundToInt()
            val n = 1 shl z
            val side = view.scale / n
            val left = view.center.x * view.scale - w / 2
            val top = view.center.y * view.scale - h / 2
            val xs = max(0, floor(left / side).toInt())..min(n - 1, ceil((left + w) / side).toInt() - 1)
            val ys = max(0, floor(top / side).toInt())..min(n - 1, ceil((top + h) / side).toInt() - 1)
            for (x in xs) for (y in ys) key(z, x, y) {
                Tile("$z/$x/$y", Modifier.absoluteOffset((x * side - left).dp, (y * side - top).dp).wrapContentSize(Alignment.TopStart, unbounded = true).size((side + 0.5).dp))
            }
            val best = results.mapNotNull { it.price }.minOrNull()
            val labels = mutableListOf<MapPoint>()
            pins.sortedBy { it.first.station.key == selected }.forEach { (r, p) ->
                val x = p.x * view.scale - left
                val y = p.y * view.scale - top
                if (x !in -60.0..w+60 || y !in -60.0..h+60) return@forEach
                val s = r.station
                val active = s.key == selected
                val fill = when {
                    active -> Mint
                    r.price != null && r.price == best -> Color(0xFF006957)
                    else -> Ink
                }
                val width = if (compact) 90 else 106
                val label = placePriceLabel(x, y, width, w - inset, h, labels)
                labels.add(label)
                val pick = if (compact) Modifier else Modifier.clickable { onPick(s.key) }
                Canvas(Modifier.fillMaxSize()) {
                    drawLine(fill, Offset(x.dp.toPx(), y.dp.toPx()),
                        Offset((label.x + width / 2).dp.toPx(), (label.y + 21).dp.toPx()), 2.dp.toPx())
                }
                Box(Modifier.absoluteOffset((x - 5).dp, (y - 5).dp).size(10.dp).background(fill, RoundedCornerShape(50)))
                Column(Modifier.absoluteOffset(label.x.dp, label.y.dp).width(width.dp).height(43.dp)
                    .clip(RoundedCornerShape(13.dp)).background(fill).border(1.dp, Color.White, RoundedCornerShape(13.dp))
                    .then(pick), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    val color = if (active) Ink else Color.White
                    Text((if (s.key in FuelPrices.favorites) "★ " else "") + (r.price?.let(::fuelPrice) ?: "–"),
                        fontSize = 16.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, color = color)
                    Text(s.city ?: s.title, fontSize = 10.sp, lineHeight = 11.sp, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (!compact) {
            Column(Modifier.align(Alignment.CenterEnd).padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FuelButton("+") { view = view.move(0.0, 0.0, 2.0) }
                FuelButton("−") { view = view.move(0.0, 0.0, 0.5) }
                FuelButton("◎") { view = initial }
            }
        }
        Text("© OpenStreetMap contributors", Modifier.align(Alignment.BottomStart).background(Color.White.copy(alpha = 0.9f))
            .padding(horizontal = 4.dp), fontSize = 11.sp, lineHeight = 14.sp, color = Color.Black)
    }
}
