package de.heimdash.data

import kotlin.math.*

/** Web Mercator coordinates in fractions of the world. */
data class MapPoint(val x: Double, val y: Double)
fun project(lat: Double, lon: Double) = MapPoint(
    (lon + 180) / 360, (1 - asinh(tan(Math.toRadians(lat.coerceIn(-85.05112878, 85.05112878)))) / PI) / 2,
)

data class FuelViewport(val center: MapPoint, val zoom: Double) {
    val scale get() = 256 * 2.0.pow(zoom)
    fun move(dx: Double, dy: Double, factor: Double, focusX: Double = 0.0, focusY: Double = 0.0): FuelViewport {
        val next = copy(zoom = (zoom + log2(factor)).coerceIn(2.0, 18.0))
        val delta = 1 / scale - 1 / next.scale
        return next.copy(center = MapPoint(
            (center.x + focusX * delta - dx / next.scale).coerceIn(0.0, 1.0),
            (center.y + focusY * delta - dy / next.scale).coerceIn(0.0, 1.0),
        ))
    }
}

fun fitStations(points: List<MapPoint>, width: Double, height: Double): FuelViewport {
    val left = points.minOf { it.x }
    val right = points.maxOf { it.x }
    val top = points.minOf { it.y }
    val bottom = points.maxOf { it.y }
    val scale = min(max(1.0, width - 122) / (right - left), max(1.0, height - 122) / (bottom - top))
    return FuelViewport(MapPoint((left + right) / 2, (top + bottom) / 2), log2(scale / 256).coerceIn(2.0, 15.0))
}

/** Prefer the position above the pin, then try the free space below or next to it. */
fun placePriceLabel(x: Double, y: Double, width: Int, w: Double, h: Double, used: List<MapPoint>): MapPoint {
    fun position(left: Double, top: Double) = MapPoint(
        left.coerceIn(0.0, max(0.0, w - width)), top.coerceIn(0.0, max(0.0, h - 59)),
    )
    val first = position(x - width / 2, y - 47)
    val choices = listOf(first, position(x - width / 2, y + 4),
        position(x + 5, y - 22), position(x - width - 5, y - 22),
        position(first.x, first.y - 47), position(first.x, first.y + 47))
    return choices.firstOrNull { p -> used.none { abs(it.x - p.x) < width + 2 && abs(it.y - p.y) < 45 } } ?: first
}
