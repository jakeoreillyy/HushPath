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

/** The server's reasons for not offering a quieter route. Each names the setting behind it. */
enum class RouteNotice {
    NO_QUIETER_ROUTE_WITHIN_CAP,
    NO_LIT_ROUTE_WITHIN_CAP,
    NO_STEP_FREE_ROUTE_WITHIN_CAP,
    NO_LIT_STEP_FREE_ROUTE_WITHIN_CAP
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
    /** Null when no data covers the route, so it has no honest quiet score. */
    val score: Int?,
    /** Empty when the route has no turn-by-turn steps, such as one the server made. */
    val steps: List<RouteStep> = emptyList(),
    /** 100 x the shortest route's length / this route's length. Null when the server had no scores. */
    val shortScore: Int?,
    /** How much of the scoring had data behind it, out of 100. Null when the server had no scores. */
    val confidenceScore: Int?
)

data class RouteComparison(
    val quiet: RouteResult,
    val shortest: RouteResult,
    /** Why the answer is not the usual choice of routes, from the server, or null. */
    val notice: RouteNotice? = null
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
