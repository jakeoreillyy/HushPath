package ie.hushpath.app.ui.plan

import androidx.annotation.StringRes
import ie.hushpath.app.R
import java.io.Serializable
import kotlin.math.roundToInt

/** A map-provider-neutral coordinate. Convert to the map SDK's type only in map composables. */
data class RoutePoint(val lat: Double, val lng: Double) : Serializable

/** Default map centre, shared by the home and active-walk maps. */
val DublinCityCentre = RoutePoint(53.3498, -6.2603)

/** A place the user can walk to. [point] is null for a typed name with no location. */
data class Place(val name: String, val point: RoutePoint?) : Serializable

enum class RouteType { QUIET, SHORTEST }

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
    /** Null when nothing measured how fresh the crowd and roadworks data is, as with live Google routes. */
    val freshness: DataFreshness?
) {
    val extraMinutes: Int get() = quiet.minutes - shortest.minutes

    val extraKm: Float get() = ((quiet.distanceKm - shortest.distanceKm) * 10).roundToInt() / 10f

    /** The route the user picked, quiet or shortest. */
    fun route(type: RouteType): RouteResult = when (type) {
        RouteType.QUIET -> quiet
        RouteType.SHORTEST -> shortest
    }

    /** Google found no other way to walk it, or none within the detour allowed. */
    val isSameRoute: Boolean get() = quiet == shortest
}

/** Why a route could not be loaded, and what to tell the user, so the screen can say more than "failed". */
enum class RouteFailure(@param:StringRes val message: Int, val canRetry: Boolean = true) {
    NETWORK(R.string.route_error_network),
    QUOTA(R.string.route_error_quota),
    // Asking again can't fix a rejected key.
    BAD_KEY(R.string.route_error_bad_key, canRetry = false),
    OTHER(R.string.route_compare_error)
}

sealed interface RouteCompareUiState {
    data object Loading : RouteCompareUiState
    data class Success(val comparison: RouteComparison) : RouteCompareUiState
    data object Empty : RouteCompareUiState
    data class Error(val reason: RouteFailure) : RouteCompareUiState
}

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
        reasons = listOf(
            RouteReason.AvoidsWorksZones(count = 2),
            RouteReason.QuieterThanShortest(percent = 18),
            RouteReason.AwayFromMainRoads
        )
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
        score = 54
    ),
    freshness = DataFreshness(crowdsMeasuredMinutesAgo = 4, worksEstimated = true)
)
