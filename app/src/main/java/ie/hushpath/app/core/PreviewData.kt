package ie.hushpath.app.core

/**
 * A made-up comparison for Compose previews and unit tests only. The app never shows it: with no route service it
 * says so instead (see [ie.hushpath.app.data.routing.sharedRouteRepository]).
 */
val SampleRouteComparison = RouteComparison(
    quiet = RouteResult(
        path = listOf(
            RoutePoint(53.3441, -6.2560),
            RoutePoint(53.3446, -6.2594),
            RoutePoint(53.3444, -6.2628),
            RoutePoint(53.3461, -6.2638),
            RoutePoint(53.3469, -6.2635),
            RoutePoint(53.3490, -6.2615),
            RoutePoint(53.3498, -6.2603)
        ),
        distanceKm = 1.1f,
        minutes = 14,
        score = 82,
        shortScore = 82,
        confidenceScore = 90
    ),
    shortest = RouteResult(
        path = listOf(
            RoutePoint(53.3441, -6.2560),
            RoutePoint(53.3446, -6.2594),
            RoutePoint(53.3472, -6.2592),
            RoutePoint(53.3498, -6.2603)
        ),
        distanceKm = 0.9f,
        minutes = 11,
        score = 54,
        shortScore = 100,
        confidenceScore = 90
    )
)
