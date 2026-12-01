package ie.hushpath.backend.scoring

import java.time.ZonedDateTime
import kotlinx.serialization.Serializable

@Serializable
data class PointDto(val lat: Double, val lng: Double)

/**
 * A value, whether it was measured now or is only what is typical for this hour of the week, and how far from the
 * spot it was measured.
 */
data class Reading(val value: Double, val typical: Boolean = false, val distanceM: Double = 0.0)

/** An event whose crowd is around now: how far away its venue is, and how many people the venue holds if known. */
data class NearbyEvent(val distanceM: Double, val capacity: Int? = null)

/** A road within earshot, with its OpenStreetMap class and, where mapped, its speed limit and lanes. */
data class NearbyRoad(val roadClass: String, val distanceM: Double, val maxSpeedKmh: Int? = null, val lanes: Int? = null)

/**
 * What the loaded data says about one spot on a route at one moment.
 *
 * Null always means no data covers it, which the scorer treats as unknown, never as quiet. A distance of
 * [Double.POSITIVE_INFINITY] means the data is loaded and nothing of that kind is within reach, and an empty list
 * means the same for the lists.
 */
data class PointInputs(
    // From OpenStreetMap.
    /** Roads carrying traffic within earshot. */
    val roads: List<NearbyRoad>? = null,
    val lit: Boolean? = null,
    val steps: Boolean? = null,
    /** Share of the area around the spot that is park, water or trees, from 0 to 1. */
    val greenShare: Double? = null,
    /** To the nearest construction site or road under construction. */
    val worksDistanceM: Double? = null,

    // Noise.
    /** The EPA strategic noise maps: a yearly day-evening-night average. */
    val ldenDb: Double? = null,
    /** A sound level monitor close by, measured now. */
    val measuredNoiseDb: Double? = null,
    /** Buses, trams and trains passing in this hour of the week, from the timetables. */
    val transitTripsPerHour: Double? = null,

    // Activity.
    val vehiclesPerHour: Reading? = null,
    val peoplePerHour: Reading? = null,
    val events: List<NearbyEvent>? = null,
    /** Pubs, bars and clubs open now. Null when the opening hours of too many venues nearby are unknown. */
    val openVenueDistancesM: List<Double>? = null,

    // Air and comfort.
    val pm25: Reading? = null,
    val no2: Reading? = null,
    /** To the nearest EPA-licensed industrial site. */
    val industrialDistanceM: Double? = null,
    val rainMmPerHour: Double? = null,
    val windKmh: Double? = null
)

/** Where the scorer gets its data. */
interface SignalSource {
    /** False until some data has loaded, so the server can refuse to score instead of guessing. */
    val hasData: Boolean

    fun at(point: PointDto, time: ZonedDateTime): PointInputs
}

/** The source before any data has loaded: it knows nothing. */
object NoSignals : SignalSource {
    override val hasData = false

    override fun at(point: PointDto, time: ZonedDateTime) = PointInputs()
}
