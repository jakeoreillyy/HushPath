package ie.hushpath.app.ui.walk

import ie.hushpath.app.core.RoutePoint
import ie.hushpath.app.core.RouteResult
import ie.hushpath.app.core.RouteStep
import ie.hushpath.app.data.routing.metersBetween
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

private const val METERS_PER_DEGREE = 111_320.0

/** Where a position is on a route: how far off the line, and how far along it. */
data class RoutePosition(val offRouteMeters: Double, val alongMeters: Double, val totalMeters: Double) {
    val remainingMeters: Double get() = max(0.0, totalMeters - alongMeters)
}

/** The closest point of [path] to [position]. Null for an empty path. */
fun locateOnRoute(path: List<RoutePoint>, position: RoutePoint): RoutePosition? {
    if (path.isEmpty()) return null
    if (path.size == 1) return RoutePosition(metersBetween(position, path[0]), 0.0, 0.0)

    var best = Double.MAX_VALUE
    var bestAlong = 0.0
    var walked = 0.0
    val cosLat = cos(Math.toRadians(position.lat))
    for (i in 0 until path.size - 1) {
        // Flat-earth metres from the position, accurate enough over a walk.
        val ax = (path[i].lng - position.lng) * METERS_PER_DEGREE * cosLat
        val ay = (path[i].lat - position.lat) * METERS_PER_DEGREE
        val bx = (path[i + 1].lng - position.lng) * METERS_PER_DEGREE * cosLat
        val by = (path[i + 1].lat - position.lat) * METERS_PER_DEGREE
        val dx = bx - ax
        val dy = by - ay
        val length = hypot(dx, dy)
        val t = if (length == 0.0) 0.0 else min(1.0, max(0.0, -(ax * dx + ay * dy) / (length * length)))
        val distance = hypot(ax + t * dx, ay + t * dy)
        if (distance < best) {
            best = distance
            bestAlong = walked + t * length
        }
        walked += length
    }
    return RoutePosition(best, bestAlong, walked)
}

/** The turn coming up: [step] is done in [distanceMeters]. */
data class NextTurn(val step: RouteStep, val distanceMeters: Int)

/**
 * The next turn on [route] for a walker [alongMeters] along it, or null when the walker is on the last step
 * (or the route has none), where all that is left is to arrive.
 */
fun nextTurn(route: RouteResult, alongMeters: Double): NextTurn? {
    val ends = route.steps.map { locateOnRoute(route.path, it.end)?.alongMeters ?: return null }
    // Google's step i starts with its maneuver, so the turn coming up is the start of the step after this one.
    val current = ends.indexOfFirst { it > alongMeters + 1 }
    if (current == -1 || current + 1 >= route.steps.size) return null
    return NextTurn(route.steps[current + 1], ceil(ends[current] - alongMeters).toInt())
}

/** Minutes left at the route's own pace, from how far there is still to go. */
fun minutesLeft(route: RouteResult, remainingMeters: Double): Int {
    val totalMeters = route.distanceKm * 1000.0
    if (totalMeters <= 0.0) return 0
    return ceil(remainingMeters / totalMeters * route.minutes).toInt().coerceIn(0, route.minutes)
}
