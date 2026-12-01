package ie.hushpath.backend.scoring

import ie.hushpath.backend.ingest.NightlifeNoiseIngest
import ie.hushpath.backend.ingest.PedestrianCountIngest
import ie.hushpath.backend.ingest.TicketmasterEventIngest
import ie.hushpath.backend.ingest.TrafficIngest
import kotlinx.serialization.Serializable

@Serializable
data class StreetSegment(
    val id: String,
    val roadClass: String = "residential",
    val speedLimitKmh: Int = 30,
    val isLit: Boolean = true,
    val hasSteps: Boolean = false,
    val ldenDb: Double? = null,
    val isNearGreenSpace: Boolean = false
)

@Serializable
data class SegmentPenaltyResult(
    val roadAttributePenalty: Int,
    val ldenPenalty: Int,
    val trafficPenalty: Int,
    val crowdPenalty: Int,
    val nightlifePenalty: Int,
    val greenBonus: Int,
    val totalPenalty: Int,
    val score: Int
)

object SegmentNoiseModel {

    fun calculatePenalty(
        segment: StreetSegment,
        point: PointDto = PointDto(53.3498, -6.2603),
        currentHour: Int = 12,
        currentTimeEpochMs: Long = System.currentTimeMillis(),
        isLiveTrafficAvailable: Boolean = true,
        isCrowdFeedAvailable: Boolean = true
    ): SegmentPenaltyResult {
        // 1. Baseline Road Attributes (25%)
        val roadPenalty = when (segment.roadClass.lowercase()) {
            "motorway", "trunk" -> 25
            "primary" -> 20
            "secondary" -> 14
            "tertiary" -> 8
            "residential" -> 4
            "footway", "pedestrian", "path", "steps" -> 0
            else -> 8
        }

        // 2. Lden Noise Map Contours
        val ldenPenalty = when {
            segment.ldenDb == null -> 0
            segment.ldenDb >= 75.0 -> 25
            segment.ldenDb >= 65.0 -> 18
            segment.ldenDb >= 55.0 -> 10
            else -> 0
        }

        // 3. Live Traffic / Hourly Fallback (15%)
        val trafficData = TrafficIngest.getTrafficMultiplier(
            segmentId = segment.id,
            point = point,
            currentHour = currentHour,
            isLiveFeedAvailable = isLiveTrafficAvailable
        )
        val trafficPenalty = (15 * (trafficData.multiplier - 0.4).coerceAtLeast(0.0) / 1.0).toInt().coerceIn(0, 20)

        // 4. Crowds (15%) - Pedestrian counters + Event radius
        val crowdData = PedestrianCountIngest.getCrowdData(point, currentHour, isFeedAvailable = isCrowdFeedAvailable)
        val eventResult = TicketmasterEventIngest.checkVenueProximityPenalty(point, currentTimeEpochMs)
        val crowdPenalty = ((crowdData.crowdMultiplier - 1.0) * 15).toInt() + eventResult.crowdPenalty

        // 5. Nightlife Noise (10%) - Pubs/bars + opening hours
        val nightlifeData = NightlifeNoiseIngest.calculateNightlifePenalty(point, currentHour)
        val nightlifePenalty = nightlifeData.penalty

        // 6. Green Space & Water Bonus (-15%)
        val greenBonus = if (segment.isNearGreenSpace) 15 else 0

        val netPenalty = (roadPenalty + ldenPenalty + trafficPenalty + crowdPenalty + nightlifePenalty - greenBonus).coerceIn(0, 100)
        val score = (100 - netPenalty).coerceIn(0, 100)

        return SegmentPenaltyResult(
            roadAttributePenalty = roadPenalty,
            ldenPenalty = ldenPenalty,
            trafficPenalty = trafficPenalty,
            crowdPenalty = crowdPenalty,
            nightlifePenalty = nightlifePenalty,
            greenBonus = greenBonus,
            totalPenalty = netPenalty,
            score = score
        )
    }
}
