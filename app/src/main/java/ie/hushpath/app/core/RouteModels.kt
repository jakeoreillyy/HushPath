package ie.hushpath.app.core

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import ie.hushpath.app.R
import ie.hushpath.app.data.db.SavedPlaceEntity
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

/** What the walker does at the start of a step. Left and right cover every slight, sharp and keep variant. */
enum class Maneuver { STRAIGHT, LEFT, RIGHT, U_TURN }

/**
 * One leg of a route. [maneuver] is done where the step starts, then the walker goes on to [end].
 * [instruction] is Google's own text for it (it names the street), which isn't translated.
 */
data class RouteStep(
    val maneuver: Maneuver,
    val instruction: String?,
    val end: RoutePoint
)

data class RouteResult(
    val path: List<RoutePoint>,
    val distanceKm: Float,
    val minutes: Int,
    val score: Int,
    val reasons: List<RouteReason> = emptyList(),
    /** Empty when the route has no turn-by-turn steps, such as the sample route. */
    val steps: List<RouteStep> = emptyList(),
    val quietScore: Int = score,
    val shortScore: Int = 100,
    val confidenceScore: Int = 90
)

data class DataFreshness(val crowdsMeasuredMinutesAgo: Int, val worksEstimated: Boolean)

data class RouteComparison(
    val quiet: RouteResult,
    val shortest: RouteResult,
    /** Null when nothing measured how fresh the crowd and roadworks data is, as with live Google routes. */
    val freshness: DataFreshness?,
    val constraintFailureReason: String? = null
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
        quietScore = 82,
        shortScore = 82,
        confidenceScore = 90,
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
        score = 54,
        quietScore = 54,
        shortScore = 100,
        confidenceScore = 90
    ),
    freshness = DataFreshness(crowdsMeasuredMinutesAgo = 4, worksEstimated = true)
)

data class SavedPlace(
    val id: Long = 0,
    val name: String,
    val address: String = "",
    val point: RoutePoint,
    val iconResName: String = "ic_location_on"
) : Serializable {
    @get:DrawableRes
    val iconResId: Int
        get() = when (iconResName) {
            "ic_home" -> R.drawable.ic_home
            "ic_work" -> R.drawable.ic_work
            "ic_local_cafe" -> R.drawable.ic_local_cafe
            else -> R.drawable.ic_location_on
        }

    fun toPlace(): Place = Place(name, point)
}

fun SavedPlaceEntity.toSavedPlace(): SavedPlace = SavedPlace(
    id = placeId,
    name = name,
    address = address,
    point = RoutePoint(latitude, longitude),
    iconResName = iconResName
)

fun SavedPlace.toEntity(userId: String): SavedPlaceEntity = SavedPlaceEntity(
    placeId = id,
    userId = userId,
    name = name,
    address = address,
    latitude = point.lat,
    longitude = point.lng,
    iconResName = iconResName
)

enum class SensoryOption(@param:StringRes val label: Int) {
    AVOID_STEPS(R.string.sensory_avoid_steps),
    LIT_STREETS(R.string.sensory_lit_streets),
    PREFER_PARKS(R.string.sensory_prefer_parks),
    AVOID_BUSY(R.string.sensory_avoid_busy)
}

const val DEFAULT_DETOUR = 1.5f
