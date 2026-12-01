package ie.hushpath.app.data.routing

import ie.hushpath.app.core.RoutePoint
import kotlin.math.cos
import kotlin.math.hypot

private const val METERS_PER_DEGREE = 111_320.0

/** Straight-line distance, accurate enough over the length of a walk. */
internal fun metersBetween(a: RoutePoint, b: RoutePoint): Double {
    // Flat-earth maths is accurate enough over a walk.
    val north = (b.lat - a.lat) * METERS_PER_DEGREE
    val east = (b.lng - a.lng) * METERS_PER_DEGREE * cos(Math.toRadians(a.lat))
    return hypot(east, north)
}
