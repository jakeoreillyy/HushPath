package ie.hushpath.backend.scoring

import ie.hushpath.backend.scoring.ScoringSettings.AIR_ROAD_REACH_M
import ie.hushpath.backend.scoring.ScoringSettings.AIR_ROAD_SHARE
import ie.hushpath.backend.scoring.ScoringSettings.BIG_VENUE_CAPACITY
import ie.hushpath.backend.scoring.ScoringSettings.BUSY_NIGHTLIFE_VENUES
import ie.hushpath.backend.scoring.ScoringSettings.BUSY_TRANSIT_TRIPS_PER_HOUR
import ie.hushpath.backend.scoring.ScoringSettings.CALM_WIND_KMH
import ie.hushpath.backend.scoring.ScoringSettings.CROWDED_PEOPLE_PER_HOUR
import ie.hushpath.backend.scoring.ScoringSettings.EVENT_REACH_M
import ie.hushpath.backend.scoring.ScoringSettings.HEAVY_RAIN_MM_PER_HOUR
import ie.hushpath.backend.scoring.ScoringSettings.HEAVY_TRAFFIC_VEHICLES_PER_HOUR
import ie.hushpath.backend.scoring.ScoringSettings.INDUSTRY_REACH_M
import ie.hushpath.backend.scoring.ScoringSettings.LOUD_DB
import ie.hushpath.backend.scoring.ScoringSettings.NIGHTLIFE_FALLOFF_M
import ie.hushpath.backend.scoring.ScoringSettings.NO2_LIMIT
import ie.hushpath.backend.scoring.ScoringSettings.PM25_LIMIT
import ie.hushpath.backend.scoring.ScoringSettings.PREFERENCE_BOOST
import ie.hushpath.backend.scoring.ScoringSettings.QUIET_DB
import ie.hushpath.backend.scoring.ScoringSettings.SITE_REACH_M
import ie.hushpath.backend.scoring.ScoringSettings.ROAD_DB_PER_KMH
import ie.hushpath.backend.scoring.ScoringSettings.ROAD_REFERENCE_M
import ie.hushpath.backend.scoring.ScoringSettings.ROAD_TYPICAL_KMH
import ie.hushpath.backend.scoring.ScoringSettings.ROAD_TYPICAL_LANES
import ie.hushpath.backend.scoring.ScoringSettings.STRONG_WIND_KMH
import ie.hushpath.backend.scoring.ScoringSettings.TYPICAL_CONFIDENCE
import ie.hushpath.backend.scoring.ScoringSettings.UNKNOWN_EVENT_SIZE
import ie.hushpath.backend.scoring.ScoringSettings.WORKS_REACH_M
import ie.hushpath.backend.scoring.ScoringSettings.BUSY_ROAD_DB
import ie.hushpath.backend.scoring.ScoringSettings.roadLevelDbByClass
import kotlin.math.exp
import kotlin.math.log10

/** The groups a spot is scored on, with their weights out of 100. */
enum class Group(val weight: Double) {
    NOISE(25.0), TRAFFIC(15.0), CROWDS(15.0), WORKS(10.0), NIGHTLIFE(10.0), GREEN(10.0), AIR(10.0), INDUSTRY_WEATHER(5.0)
}

/**
 * A group's penalty from 0 (none) to 1 (the most), and whether it rests on a typical rather than a current value.
 * [relevance] scales the group's weight: a reading taken further away says less about this spot.
 */
data class GroupValue(val penalty: Double, val typical: Boolean = false, val relevance: Double = 1.0)

/**
 * A spot's score out of 100, or null when no group has data there. [coverage] is the share of the total weight that
 * had data, with typical values counting [TYPICAL_CONFIDENCE] of their weight.
 */
data class SampleScore(val score: Double?, val coverage: Double)

internal object SampleScoring {

    fun weights(preferParks: Boolean, avoidBusy: Boolean): Map<Group, Double> = Group.entries.associateWith { group ->
        val boosted = (preferParks && group == Group.GREEN) || (avoidBusy && (group == Group.CROWDS || group == Group.TRAFFIC))
        if (boosted) group.weight * PREFERENCE_BOOST else group.weight
    }

    /** Groups without data are left out, and the rest share the weight between them. */
    fun score(inputs: PointInputs, weights: Map<Group, Double>): SampleScore {
        val known = groupValues(inputs)
        if (known.isEmpty()) return SampleScore(null, 0.0)

        val weight = { group: Group, value: GroupValue -> weights.getValue(group) * value.relevance }
        val knownWeight = known.entries.sumOf { (group, value) -> weight(group, value) }
        if (knownWeight <= 0) return SampleScore(null, 0.0)
        val penalty = known.entries.sumOf { (group, value) -> weight(group, value) * value.penalty } / knownWeight
        val covered = known.entries.sumOf { (group, value) -> weight(group, value) * if (value.typical) TYPICAL_CONFIDENCE else 1.0 }
        return SampleScore(100 * (1 - penalty), covered / weights.values.sum())
    }

    fun groupValues(inputs: PointInputs): Map<Group, GroupValue> = buildMap {
        noise(inputs)?.let { put(Group.NOISE, it) }
        inputs.vehiclesPerHour?.let { put(Group.TRAFFIC, GroupValue(ramp(it.value, 0.0, HEAVY_TRAFFIC_VEHICLES_PER_HOUR), it.typical, siteRelevance(it))) }
        crowds(inputs)?.let { put(Group.CROWDS, it) }
        inputs.worksDistanceM?.let { put(Group.WORKS, GroupValue(closeness(it, WORKS_REACH_M))) }
        inputs.openVenueDistancesM?.let { venues ->
            put(Group.NIGHTLIFE, GroupValue(ramp(venues.sumOf { exp(-it / NIGHTLIFE_FALLOFF_M) }, 0.0, BUSY_NIGHTLIFE_VENUES)))
        }
        inputs.greenShare?.let { put(Group.GREEN, GroupValue(1 - it.coerceIn(0.0, 1.0))) }
        air(inputs)?.let { put(Group.AIR, it) }
        industryAndWeather(inputs)?.let { put(Group.INDUSTRY_WEATHER, it) }
    }

    // The loudest source sets the level, as the loudest one dominates what a walker hears.
    private fun noise(inputs: PointInputs): GroupValue? {
        val measured = inputs.measuredNoiseDb ?: inputs.ldenDb
        val roads = inputs.roads?.let { roads -> roads.mapNotNull(::roadLevelDb).maxOrNull() ?: Double.NEGATIVE_INFINITY }
        if (measured == null && roads == null) return null
        val level = maxOf(measured ?: Double.NEGATIVE_INFINITY, roads ?: Double.NEGATIVE_INFINITY)
        val transit = inputs.transitTripsPerHour?.let { ramp(it, 0.0, BUSY_TRANSIT_TRIPS_PER_HOUR) } ?: 0.0
        return GroupValue(maxOf(ramp(level, QUIET_DB, LOUD_DB), transit))
    }

    /**
     * A road's traffic noise where the walker is: its class's typical level 10 m away, raised for a higher speed
     * limit or more lanes, falling 3 dB each time the distance doubles (as from a line of traffic).
     */
    internal fun roadLevelDb(road: NearbyRoad): Double? {
        val atReference = roadLevelDbByClass[road.roadClass] ?: return null
        val speed = road.maxSpeedKmh?.let { (it - ROAD_TYPICAL_KMH) * ROAD_DB_PER_KMH } ?: 0.0
        val lanes = road.lanes?.takeIf { it > ROAD_TYPICAL_LANES }?.let { 10 * log10(it / ROAD_TYPICAL_LANES) } ?: 0.0
        val distance = 10 * log10(maxOf(road.distanceM, ROAD_REFERENCE_M) / ROAD_REFERENCE_M)
        return atReference + speed + lanes - distance
    }

    // Known where a footfall counter covers the spot or an event's crowd reaches it.
    private fun crowds(inputs: PointInputs): GroupValue? {
        val footfall = inputs.peoplePerHour?.let { ramp(it.value, 0.0, CROWDED_PEOPLE_PER_HOUR) }
        val event = inputs.events.orEmpty().maxOfOrNull { event ->
            val size = event.capacity?.let { ramp(it.toDouble(), 0.0, BIG_VENUE_CAPACITY) } ?: UNKNOWN_EVENT_SIZE
            size * closeness(event.distanceM, EVENT_REACH_M)
        }?.takeIf { it > 0 }
        if (footfall == null && event == null) return null
        return GroupValue(
            penalty = maxOf(footfall ?: 0.0, event ?: 0.0),
            typical = event == null && inputs.peoplePerHour?.typical == true,
            relevance = if (event != null) 1.0 else siteRelevance(inputs.peoplePerHour!!)
        )
    }

    // A counter or detector measures the street it is on, so it says less about spots further from it.
    private fun siteRelevance(reading: Reading) = closeness(reading.distanceM, SITE_REACH_M)

    // Measured air, raised near busy roads, which the stations between them can't see.
    private fun air(inputs: PointInputs): GroupValue? {
        val readings = listOfNotNull(
            inputs.pm25?.let { it.value / PM25_LIMIT to it.typical },
            inputs.no2?.let { it.value / NO2_LIMIT to it.typical }
        )
        if (readings.isEmpty()) return null
        val measured = readings.maxOf { it.first }.coerceIn(0.0, 1.0)
        val road = inputs.roads?.let { roads ->
            roads.filter { (roadLevelDbByClass[it.roadClass] ?: 0.0) >= BUSY_ROAD_DB }.maxOfOrNull { closeness(it.distanceM, AIR_ROAD_REACH_M) } ?: 0.0
        }
        val penalty = if (road == null) measured else measured * (1 - AIR_ROAD_SHARE) + road * AIR_ROAD_SHARE
        return GroupValue(penalty, typical = readings.any { it.second })
    }

    private fun industryAndWeather(inputs: PointInputs): GroupValue? {
        val parts = listOfNotNull(
            inputs.industrialDistanceM?.let { closeness(it, INDUSTRY_REACH_M) },
            inputs.rainMmPerHour?.let { ramp(it, 0.0, HEAVY_RAIN_MM_PER_HOUR) },
            inputs.windKmh?.let { ramp(it, CALM_WIND_KMH, STRONG_WIND_KMH) }
        )
        return parts.maxOrNull()?.let { GroupValue(it) }
    }

    /** 0 at [low] or below, 1 at [high] or above, in a straight line between. */
    fun ramp(value: Double, low: Double, high: Double): Double = ((value - low) / (high - low)).coerceIn(0.0, 1.0)

    /** 1 right at a thing, falling to 0 at [reach] and beyond (including an infinite distance: nothing nearby). */
    private fun closeness(distanceM: Double, reach: Double): Double = ramp(reach - distanceM, 0.0, reach)
}
