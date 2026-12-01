package ie.hushpath.backend.geo

import ie.hushpath.backend.Settings
import ie.hushpath.backend.scoring.PointDto
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sqrt

private const val EARTH_RADIUS_M = 6_371_000.0
private const val METERS_PER_DEGREE_LAT = EARTH_RADIUS_M * PI / 180

/** Straight-line distance, accurate enough over the length of a walk. */
fun metersBetween(a: PointDto, b: PointDto): Double = metersBetween(a.lat, a.lng, b.lat, b.lng)

fun metersBetween(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
    val x = Math.toRadians(lng2 - lng1) * cos(Math.toRadians((lat1 + lat2) / 2))
    val y = Math.toRadians(lat2 - lat1)
    return sqrt(x * x + y * y) * EARTH_RADIUS_M
}

/** A latitude and longitude box. */
data class Area(val south: Double, val west: Double, val north: Double, val east: Double) {
    fun contains(lat: Double, lng: Double) = lat in south..north && lng in west..east

    /** Splits the area into tiles of about [sizeM] square, so each download stays a manageable size. */
    fun tiles(sizeM: Double): List<Area> {
        val latStep = sizeM / METERS_PER_DEGREE_LAT
        val lngStep = latStep / cos(Math.toRadians((south + north) / 2))
        val rows = ceil((north - south) / latStep).toInt()
        val cols = ceil((east - west) / lngStep).toInt()
        return (0 until rows).flatMap { r ->
            (0 until cols).map { c ->
                Area(south + r * latStep, west + c * lngStep, minOf(north, south + (r + 1) * latStep), minOf(east, west + (c + 1) * lngStep))
            }
        }
    }

    companion object {
        /** The area the server fetches data for, as "south,west,north,east". Defaults to County Dublin. */
        const val SETTING = "HUSHPATH_AREA"
        private val DUBLIN = Area(53.22, -6.45, 53.46, -6.05)

        fun configured(): Area = Settings.get(SETTING)?.let(::parse) ?: DUBLIN

        internal fun parse(text: String): Area {
            val parts = text.split(',').map { it.trim().toDouble() }
            require(parts.size == 4) { "$SETTING must be south,west,north,east" }
            val area = Area(parts[0], parts[1], parts[2], parts[3])
            require(area.south < area.north && area.west < area.east) { "$SETTING must be south,west,north,east" }
            return area
        }
    }
}

/**
 * A grid of cells about 25 m across, in which the data is stored. Rows run along latitude; the width of a
 * cell in longitude grows with the row's latitude, so every cell is about square wherever it is.
 */
object Grid {
    const val CELL_M = 25.0
    private const val CELL_LAT = CELL_M / METERS_PER_DEGREE_LAT

    fun row(lat: Double): Int = floor(lat / CELL_LAT).toInt()

    fun col(row: Int, lng: Double): Int = floor(lng * cos(Math.toRadians(rowCentreLat(row))) / CELL_LAT).toInt()

    fun cellOf(lat: Double, lng: Double): Long = row(lat).let { r -> key(r, col(r, lng)) }

    fun key(row: Int, col: Int): Long = (row.toLong() shl 32) or (col.toLong() and 0xffffffffL)

    fun rowOf(key: Long): Int = (key shr 32).toInt()

    fun colOf(key: Long): Int = key.toInt()

    fun centreLat(key: Long): Double = rowCentreLat(rowOf(key))

    fun centreLng(key: Long): Double = (colOf(key) + 0.5) * CELL_LAT / cos(Math.toRadians(centreLat(key)))

    /** Every cell whose centre is within [radiusM] of the point. */
    fun cellsWithin(lat: Double, lng: Double, radiusM: Double): List<Long> {
        val rowSpan = ceil(radiusM / CELL_M).toInt() + 1
        val centreRow = row(lat)
        val cells = mutableListOf<Long>()
        for (r in centreRow - rowSpan..centreRow + rowSpan) {
            val c = col(r, lng)
            for (cc in c - rowSpan..c + rowSpan) {
                val key = key(r, cc)
                if (metersBetween(lat, lng, centreLat(key), centreLng(key)) <= radiusM) cells += key
            }
        }
        return cells
    }

    /** Cells along a line, sampled finely enough that none is skipped. */
    fun cellsAlong(points: List<Pair<Double, Double>>): Set<Long> {
        val cells = HashSet<Long>()
        points.firstOrNull()?.let { (lat, lng) -> cells += cellOf(lat, lng) }
        for ((a, b) in points.zipWithNext()) {
            val steps = ceil(metersBetween(a.first, a.second, b.first, b.second) / (CELL_M / 5)).toInt().coerceAtLeast(1)
            for (i in 1..steps) {
                val f = i.toDouble() / steps
                cells += cellOf(a.first + (b.first - a.first) * f, a.second + (b.second - a.second) * f)
            }
        }
        return cells
    }

    /** Cells whose centre is inside the polygon [ring] (a closed list of lat/lng points), within [clip]. */
    fun cellsInside(ring: List<Pair<Double, Double>>, clip: Area): Set<Long> {
        if (ring.size < 4) return emptySet()
        val south = maxOf(ring.minOf { it.first }, clip.south)
        val north = minOf(ring.maxOf { it.first }, clip.north)
        val west = maxOf(ring.minOf { it.second }, clip.west)
        val east = minOf(ring.maxOf { it.second }, clip.east)
        if (south > north || west > east) return emptySet()
        val cells = HashSet<Long>()
        for (r in row(south)..row(north)) {
            for (c in col(r, west)..col(r, east)) {
                val key = key(r, c)
                if (insideRing(centreLat(key), centreLng(key), ring)) cells += key
            }
        }
        return cells
    }

    private fun rowCentreLat(row: Int) = (row + 0.5) * CELL_LAT

    // Ray casting: a point is inside when a line from it crosses the ring an odd number of times.
    private fun insideRing(lat: Double, lng: Double, ring: List<Pair<Double, Double>>): Boolean {
        var inside = false
        var j = ring.size - 1
        for (i in ring.indices) {
            val (latI, lngI) = ring[i]
            val (latJ, lngJ) = ring[j]
            if ((latI > lat) != (latJ > lat) && lng < (lngJ - lngI) * (lat - latI) / (latJ - latI) + lngI) inside = !inside
            j = i
        }
        return inside
    }
}
