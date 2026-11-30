package ie.hushpath.app.data.routing

import ie.hushpath.app.core.RouteComparison
import ie.hushpath.app.core.RoutePoint
import ie.hushpath.app.core.RouteReason
import ie.hushpath.app.core.RouteResult
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

// Google gives no noise, lighting or park data, so "quiet" is judged from the shape of the route:
// every sharp turn is a junction or crossing, and the route with fewer of them is the calmer walk.
// Routes are chosen by total turns, as the whole route is walked; the score is per kilometre.
private const val TURN_DEGREES = 45.0
private const val MIN_SEGMENT_METERS = 10.0
private const val SCORE_LOST_PER_TURN_PER_KM = 5
private const val MIN_SCORED_KM = 0.1
private const val METERS_PER_DEGREE = 111_320.0

/**
 * Picks the shortest route and the calmest route that is at most [detour] times as long as it.
 * The two can be the same route when Google found no alternative, or none within the detour.
 */
fun compareRoutes(routes: List<WalkingRoute>, detour: Float): RouteComparison {
    require(routes.isNotEmpty()) { "At least one route is needed" }

    val analysed = routes.map { Analysed(it, countTurns(it.path)) }
    val shortest = analysed.minWith(compareBy({ it.route.distanceMeters }, { it.route.durationSeconds }))
    val longestAllowed = shortest.route.distanceMeters * detour.coerceAtLeast(1f)
    val allowedRoutes = analysed.filter { it.route.distanceMeters <= longestAllowed }

    val quiet = if (allowedRoutes.isNotEmpty()) {
        allowedRoutes.minWith(compareBy({ it.turns }, { it.route.distanceMeters }, { it.route.durationSeconds }))
    } else {
        shortest
    }

    val constraintFailure = if (allowedRoutes.isEmpty() && routes.size > 1) "CAP_EXCEEDED" else null

    return RouteComparison(
        quiet = quiet.toResult(shortestDistMeters = shortest.route.distanceMeters, reasons = reasonsFor(quiet, shortest)),
        shortest = shortest.toResult(shortestDistMeters = shortest.route.distanceMeters),
        freshness = null,
        constraintFailureReason = constraintFailure
    )
}

private class Analysed(val route: WalkingRoute, val turns: Int) {
    fun toResult(shortestDistMeters: Int = route.distanceMeters, reasons: List<RouteReason> = emptyList()): RouteResult {
        val quiet = calmnessScore(turns / max(route.distanceMeters / 1000.0, MIN_SCORED_KM))
        val short = ((shortestDistMeters.toFloat() / max(route.distanceMeters, 1)) * 100).roundToInt().coerceIn(0, 100)
        return RouteResult(
            path = route.path,
            distanceKm = route.distanceMeters / 1000f,
            minutes = max(1, (route.durationSeconds / 60.0).roundToInt()),
            score = quiet,
            quietScore = quiet,
            shortScore = short,
            confidenceScore = 90,
            reasons = reasons,
            steps = route.steps
        )
    }
}

// Only a reason the data supports: no roadworks or main-road reasons, as nothing measures them.
private fun reasonsFor(quiet: Analysed, shortest: Analysed): List<RouteReason> {
    if (quiet.turns >= shortest.turns) return emptyList()
    val percent = (shortest.turns - quiet.turns) * 100 / shortest.turns
    return if (percent >= 1) listOf(RouteReason.QuieterThanShortest(percent)) else emptyList()
}

/** 100 for a route with no turns, losing points for every turn per kilometre. */
internal fun calmnessScore(turnsPerKm: Double) =
    (100 - turnsPerKm * SCORE_LOST_PER_TURN_PER_KM).roundToInt().coerceIn(0, 100)

/** Sharp changes of direction along [path]. Points closer than 10 m are skipped as noise. */
internal fun countTurns(path: List<RoutePoint>): Int {
    var last = path.firstOrNull() ?: return 0
    var heading: Double? = null
    var turns = 0
    for (point in path.drop(1)) {
        val (east, north) = eastNorthMeters(last, point)
        if (hypot(east, north) < MIN_SEGMENT_METERS) continue
        val newHeading = Math.toDegrees(atan2(east, north))
        if (heading != null && angleBetween(heading, newHeading) >= TURN_DEGREES) turns++
        heading = newHeading
        last = point
    }
    return turns
}

/** Straight-line distance, accurate enough over the length of a walk. */
internal fun metersBetween(a: RoutePoint, b: RoutePoint): Double {
    val (east, north) = eastNorthMeters(a, b)
    return hypot(east, north)
}

// Flat-earth maths is accurate enough over a walk.
private fun eastNorthMeters(from: RoutePoint, to: RoutePoint): Pair<Double, Double> {
    val north = (to.lat - from.lat) * METERS_PER_DEGREE
    val east = (to.lng - from.lng) * METERS_PER_DEGREE * cos(Math.toRadians(from.lat))
    return east to north
}

private fun angleBetween(a: Double, b: Double): Double = abs(((a - b + 540) % 360) - 180)
