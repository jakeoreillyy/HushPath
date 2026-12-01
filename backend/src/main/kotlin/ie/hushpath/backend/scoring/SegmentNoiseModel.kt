package ie.hushpath.backend.scoring

import ie.hushpath.backend.ingest.AirQualityIngest
import ie.hushpath.backend.ingest.CrowdsourcedNoiseIngest
import ie.hushpath.backend.ingest.IndustrialSitesIngest
import ie.hushpath.backend.ingest.MetEireannWarning
import ie.hushpath.backend.ingest.NightlifeNoiseIngest
import ie.hushpath.backend.ingest.PedestrianCountIngest
import ie.hushpath.backend.ingest.RoadworksIngest
import ie.hushpath.backend.ingest.TicketmasterEventIngest
import ie.hushpath.backend.ingest.TrafficIngest
import ie.hushpath.backend.ingest.TransitCorridorIngest
import ie.hushpath.backend.ingest.WeatherIngest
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
    val roadworksPenalty: Int,
    val airPenalty: Int,
    val industrialPenalty: Int,
    val transitPenalty: Int,
    val weatherPenalty: Int,
    val greenBonus: Int,
    val crowdsourcedBonus: Int,
    val totalPenalty: Int,
    val score: Int,
    val airQualitySubScore: Int
)

object SegmentNoiseModel {

    fun calculatePenalty(
        segment: StreetSegment,
        point: PointDto = PointDto(53.3498, -6.2603),
        currentHour: Int = 12,
        currentTimeEpochMs: Long = System.currentTimeMillis(),
        isLiveTrafficAvailable: Boolean = true,
        isCrowdFeedAvailable: Boolean = true,
        rainMmPerHour: Double = 0.0,
        windKmh: Int = 15,
        weatherWarning: MetEireannWarning? = null
    ): SegmentPenaltyResult {
        // 1. Baseline Road Attributes (25%)
        val roadPenalty = when (segment.roadClass.lowercase()) {
            "motorway", "trunk" -> 20
            "primary" -> 15
            "secondary" -> 10
            "tertiary" -> 6
            "residential" -> 3
            "footway", "pedestrian", "path", "steps" -> 0
            else -> 5
        }

        // 2. Lden Noise Map Contours
        val ldenPenalty = when {
            segment.ldenDb == null -> 0
            segment.ldenDb >= 75.0 -> 20
            segment.ldenDb >= 65.0 -> 12
            segment.ldenDb >= 55.0 -> 6
            else -> 0
        }

        // 3. Live Traffic / Hourly Fallback (15%)
        val trafficData = TrafficIngest.getTrafficMultiplier(
            segmentId = segment.id,
            point = point,
            currentHour = currentHour,
            isLiveFeedAvailable = isLiveTrafficAvailable
        )
        val trafficPenalty = (15 * (trafficData.multiplier - 0.4).coerceAtLeast(0.0) / 1.0).toInt().coerceIn(0, 15)

        // 4. Crowds (15%) - Pedestrian counters + Event radius
        val crowdData = PedestrianCountIngest.getCrowdData(point, currentHour, isFeedAvailable = isCrowdFeedAvailable)
        val eventResult = TicketmasterEventIngest.checkVenueProximityPenalty(point, currentTimeEpochMs)
        val crowdPenalty = (((crowdData.crowdMultiplier - 1.0) * 15).toInt() + eventResult.crowdPenalty).coerceIn(0, 25)

        // 5. Roadworks & Construction Noise (10%)
        val roadworksResult = RoadworksIngest.checkRoadworksPenalty(point)
        val roadworksPenalty = roadworksResult.penalty

        // 6. Nightlife Noise (10%) - Pubs/bars + opening hours
        val nightlifeData = NightlifeNoiseIngest.calculateNightlifePenalty(point, currentHour)
        val nightlifePenalty = nightlifeData.penalty

        // 7. Air Sub-Score & Penalty (10%)
        val airData = AirQualityIngest.calculateAirQuality(point, segment.roadClass)
        val airPenalty = airData.penalty

        // 8. Industrial Buffer & Weather Comfort (5%)
        val industrialPenalty = IndustrialSitesIngest.checkIndustrialBufferPenalty(point)
        val weatherData = WeatherIngest.getWeatherComfort(rainMmPerHour, windKmh, weatherWarning)
        val weatherPenalty = weatherData.comfortPenalty

        // 9. NTA Transit Corridor Penalty
        val transitData = TransitCorridorIngest.getTransitNoisePenalty(point)
        val transitPenalty = transitData.noisePenalty

        // 10. Green Space & Water Bonus (-15%)
        val greenBonus = if (segment.isNearGreenSpace) 15 else 0

        // 11. Crowdsourced & Sonitus Benchmark Bonus
        val crowdsourcedBonus = CrowdsourcedNoiseIngest.getCrowdsourcedPenalty(point)

        val totalPenalties = roadPenalty + ldenPenalty + trafficPenalty + crowdPenalty + roadworksPenalty + nightlifePenalty + airPenalty + industrialPenalty + transitPenalty + weatherPenalty
        val totalBonuses = greenBonus + abs(crowdsourcedBonus)
        val netPenalty = (totalPenalties - totalBonuses).coerceIn(0, 100)
        val score = (100 - netPenalty).coerceIn(0, 100)

        return SegmentPenaltyResult(
            roadAttributePenalty = roadPenalty,
            ldenPenalty = ldenPenalty,
            trafficPenalty = trafficPenalty,
            crowdPenalty = crowdPenalty,
            nightlifePenalty = nightlifePenalty,
            roadworksPenalty = roadworksPenalty,
            airPenalty = airPenalty,
            industrialPenalty = industrialPenalty,
            transitPenalty = transitPenalty,
            weatherPenalty = weatherPenalty,
            greenBonus = greenBonus,
            crowdsourcedBonus = abs(crowdsourcedBonus),
            totalPenalty = netPenalty,
            score = score,
            airQualitySubScore = airData.airQualityScore
        )
    }

    private fun abs(n: Int): Int = if (n < 0) -n else n
}
