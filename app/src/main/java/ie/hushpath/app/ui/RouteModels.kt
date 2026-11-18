package ie.hushpath.app.ui

import kotlin.math.roundToInt

data class RoutePoint(val lat: Double, val lng: Double)

sealed interface RouteReason {
    data class AvoidsWorksZones(val count: Int) : RouteReason
    data class QuieterThanShortest(val percent: Int) : RouteReason
    data object AwayFromMainRoads : RouteReason
}

data class RouteResult(
    val path: List<RoutePoint>,
    val distanceKm: Float,
    val minutes: Int,
    val score: Int,
    val reasons: List<RouteReason> = emptyList()
)

data class DataFreshness(val crowdsMeasuredMinutesAgo: Int, val worksEstimated: Boolean)

data class RouteComparison(
    val quiet: RouteResult,
    val shortest: RouteResult,
    val freshness: DataFreshness
) {
    val extraMinutes: Int get() = quiet.minutes - shortest.minutes

    val extraKm: Float get() = ((quiet.distanceKm - shortest.distanceKm) * 10).roundToInt() / 10f
}

sealed interface RouteCompareUiState {
    data object Loading : RouteCompareUiState
    data class Success(val comparison: RouteComparison) : RouteCompareUiState
    data object Empty : RouteCompareUiState
    data object Error : RouteCompareUiState
}

val SampleRouteComparison = RouteComparison(
    quiet = RouteResult(
        path = listOf(
            RoutePoint(53.3440, -6.2672),
            RoutePoint(53.3456, -6.2650),
            RoutePoint(53.3477, -6.2661),
            RoutePoint(53.3490, -6.2630),
            RoutePoint(53.3498, -6.2603)
        ),
        distanceKm = 1.1f,
        minutes = 14,
        score = 82,
        reasons = listOf(
            RouteReason.AvoidsWorksZones(count = 2),
            RouteReason.QuieterThanShortest(percent = 18),
            RouteReason.AwayFromMainRoads
        )
    ),
    shortest = RouteResult(
        path = listOf(
            RoutePoint(53.3440, -6.2672),
            RoutePoint(53.3465, -6.2640),
            RoutePoint(53.3498, -6.2603)
        ),
        distanceKm = 0.9f,
        minutes = 11,
        score = 54
    ),
    freshness = DataFreshness(crowdsMeasuredMinutesAgo = 4, worksEstimated = true)
)
