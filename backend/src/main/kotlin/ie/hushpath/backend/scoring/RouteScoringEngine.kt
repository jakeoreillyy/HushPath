package ie.hushpath.backend.scoring

import ie.hushpath.backend.ingest.MetEireannWarning
import kotlinx.serialization.Serializable
import kotlin.math.*

@Serializable
data class PointDto(val lat: Double, val lng: Double)

@Serializable
data class CandidateRouteInput(
    val id: String,
    val path: List<PointDto>,
    val distanceKm: Float,
    val durationMinutes: Int,
    val stepsInstructions: List<String> = emptyList()
)

@Serializable
data class ScoredRouteDto(
    val id: String,
    val path: List<PointDto>,
    val distanceKm: Float,
    val durationMinutes: Int,
    val quietScore: Int,
    val shortScore: Int,
    val confidenceScore: Int,
    val airQualityScore: Int = 85,
    val extraMinutes: Int,
    val isShortest: Boolean,
    val isRecommendedQuiet: Boolean
)

@Serializable
data class RouteComparisonResult(
    val quiet: ScoredRouteDto?,
    val shortest: ScoredRouteDto,
    val constraintFailure: String? = null,
    val weatherWarning: MetEireannWarning? = null
)

object RouteScoringEngine {

    private const val SAMPLE_INTERVAL_METERS = 25.0
    private const val WORST_STRETCH_WINDOW_METERS = 200.0

    fun compareAndScore(
        candidates: List<CandidateRouteInput>,
        detourCap: Float,
        onlyLit: Boolean = false,
        avoidSteps: Boolean = false,
        currentHour: Int = 12,
        currentTimeEpochMs: Long = System.currentTimeMillis(),
        isTrafficFeedLive: Boolean = true,
        isCrowdFeedLive: Boolean = true,
        rainMmPerHour: Double = 0.0,
        windKmh: Int = 15,
        weatherWarning: MetEireannWarning? = null,
        segmentLookup: (PointDto) -> StreetSegment = ::mockSegmentLookup
    ): RouteComparisonResult {
        require(candidates.isNotEmpty()) { "At least one candidate route is required" }

        val shortest = candidates.minWith(compareBy({ it.durationMinutes }, { it.distanceKm }))
        val baselineTime = shortest.durationMinutes
        val baselineDist = shortest.distanceKm

        val maxAllowedTime = baselineTime * max(1.0f, detourCap)
        val maxAllowedDist = baselineDist * max(1.0f, detourCap)

        // Calculate dynamic confidence score based on live feeds availability
        val confidence = when {
            isTrafficFeedLive && isCrowdFeedLive -> 90
            isTrafficFeedLive || isCrowdFeedLive -> 75
            else -> 60
        }

        // Process each candidate route
        val processedRoutes = mutableListOf<Pair<CandidateRouteInput, ScoredRouteDetails>>()
        var litFilterFailedCount = 0
        var stepsFilterFailedCount = 0
        var capExceededCount = 0

        for (candidate in candidates) {
            val samples = samplePath(candidate.path)
            val segments = samples.map(segmentLookup)

            if (onlyLit && segments.any { !it.isLit }) {
                litFilterFailedCount++
                continue
            }

            if (avoidSteps && segments.any { it.hasSteps }) {
                stepsFilterFailedCount++
                continue
            }

            val isShortestRoute = candidate.id == shortest.id
            if (!isShortestRoute && (candidate.durationMinutes > maxAllowedTime || candidate.distanceKm > maxAllowedDist)) {
                capExceededCount++
                continue
            }

            val scoreDetails = calculateQuietAndAirScore(
                samples = samples,
                segments = segments,
                currentHour = currentHour,
                currentTimeEpochMs = currentTimeEpochMs,
                isTrafficFeedLive = isTrafficFeedLive,
                isCrowdFeedLive = isCrowdFeedLive,
                rainMmPerHour = rainMmPerHour,
                windKmh = windKmh,
                weatherWarning = weatherWarning
            )

            val shortScore = ((baselineDist / candidate.distanceKm.coerceAtLeast(0.01f)) * 100).roundToInt().coerceIn(0, 100)

            processedRoutes.add(
                candidate to ScoredRouteDetails(
                    quietScore = scoreDetails.first,
                    airQualityScore = scoreDetails.second,
                    shortScore = shortScore,
                    confidenceScore = confidence,
                    extraMinutes = max(0, candidate.durationMinutes - baselineTime),
                    isShortest = isShortestRoute
                )
            )
        }

        // Handle case where filters or cap filtered out all routes
        if (processedRoutes.isEmpty()) {
            val failureReason = when {
                onlyLit && litFilterFailedCount > 0 -> "NO_LIT_ROUTE_WITHIN_CAP"
                avoidSteps && stepsFilterFailedCount > 0 -> "NO_STEP_FREE_ROUTE_WITHIN_CAP"
                capExceededCount > 0 -> "CAP_EXCEEDED"
                else -> "NO_ROUTE_SATISFIES_CONSTRAINTS"
            }

            val defaultShortestSamples = samplePath(shortest.path)
            val defaultShortestSegments = defaultShortestSamples.map(segmentLookup)
            val defaultScores = calculateQuietAndAirScore(
                samples = defaultShortestSamples,
                segments = defaultShortestSegments,
                currentHour = currentHour,
                currentTimeEpochMs = currentTimeEpochMs,
                isTrafficFeedLive = isTrafficFeedLive,
                isCrowdFeedLive = isCrowdFeedLive,
                rainMmPerHour = rainMmPerHour,
                windKmh = windKmh,
                weatherWarning = weatherWarning
            )

            val shortestDto = ScoredRouteDto(
                id = shortest.id,
                path = shortest.path,
                distanceKm = shortest.distanceKm,
                durationMinutes = shortest.durationMinutes,
                quietScore = defaultScores.first,
                shortScore = 100,
                confidenceScore = confidence,
                airQualityScore = defaultScores.second,
                extraMinutes = 0,
                isShortest = true,
                isRecommendedQuiet = false
            )

            return RouteComparisonResult(
                quiet = null,
                shortest = shortestDto,
                constraintFailure = failureReason,
                weatherWarning = weatherWarning
            )
        }

        val defaultShortestScores = calculateQuietAndAirScore(
            samples = samplePath(shortest.path),
            segments = samplePath(shortest.path).map(segmentLookup),
            currentHour = currentHour,
            currentTimeEpochMs = currentTimeEpochMs,
            isTrafficFeedLive = isTrafficFeedLive,
            isCrowdFeedLive = isCrowdFeedLive,
            rainMmPerHour = rainMmPerHour,
            windKmh = windKmh,
            weatherWarning = weatherWarning
        )

        val shortestScored = processedRoutes.firstOrNull { it.first.id == shortest.id }
            ?: (shortest to ScoredRouteDetails(
                quietScore = defaultShortestScores.first,
                airQualityScore = defaultShortestScores.second,
                shortScore = 100,
                confidenceScore = confidence,
                extraMinutes = 0,
                isShortest = true
            ))

        val bestQuiet = processedRoutes
            .maxWithOrNull(compareBy({ it.second.quietScore }, { -it.first.durationMinutes }, { -it.first.distanceKm }))
            ?.first

        val quietDto = bestQuiet?.let { quietCandidate ->
            val details = processedRoutes.first { it.first.id == quietCandidate.id }.second
            ScoredRouteDto(
                id = quietCandidate.id,
                path = quietCandidate.path,
                distanceKm = quietCandidate.distanceKm,
                durationMinutes = quietCandidate.durationMinutes,
                quietScore = details.quietScore,
                shortScore = details.shortScore,
                confidenceScore = details.confidenceScore,
                airQualityScore = details.airQualityScore,
                extraMinutes = details.extraMinutes,
                isShortest = details.isShortest,
                isRecommendedQuiet = true
            )
        }

        val shortestDto = ScoredRouteDto(
            id = shortestScored.first.id,
            path = shortestScored.first.path,
            distanceKm = shortestScored.first.distanceKm,
            durationMinutes = shortestScored.first.durationMinutes,
            quietScore = shortestScored.second.quietScore,
            shortScore = 100,
            confidenceScore = shortestScored.second.confidenceScore,
            airQualityScore = shortestScored.second.airQualityScore,
            extraMinutes = 0,
            isShortest = true,
            isRecommendedQuiet = quietDto?.id == shortestScored.first.id
        )

        return RouteComparisonResult(
            quiet = quietDto,
            shortest = shortestDto,
            constraintFailure = if (processedRoutes.size == 1 && candidates.size > 1) "NO_QUIETER_ROUTE_WITHIN_LIMIT" else null,
            weatherWarning = weatherWarning
        )
    }

    internal fun samplePath(path: List<PointDto>): List<PointDto> {
        if (path.isEmpty()) return emptyList()
        if (path.size == 1) return path

        val samples = mutableListOf<PointDto>()
        samples.add(path.first())

        var accumulatedMeters = 0.0
        var prevPoint = path.first()

        for (i in 1 until path.size) {
            val currPoint = path[i]
            val dist = metersBetween(prevPoint, currPoint)
            if (dist <= 0) continue

            accumulatedMeters += dist
            while (accumulatedMeters >= SAMPLE_INTERVAL_METERS) {
                samples.add(currPoint)
                accumulatedMeters -= SAMPLE_INTERVAL_METERS
            }
            prevPoint = currPoint
        }

        if (samples.last() != path.last()) {
            samples.add(path.last())
        }

        return samples
    }

    internal fun calculateQuietAndAirScore(
        samples: List<PointDto> = emptyList(),
        segments: List<StreetSegment>,
        currentHour: Int = 12,
        currentTimeEpochMs: Long = System.currentTimeMillis(),
        isTrafficFeedLive: Boolean = true,
        isCrowdFeedLive: Boolean = true,
        rainMmPerHour: Double = 0.0,
        windKmh: Int = 15,
        weatherWarning: MetEireannWarning? = null
    ): Pair<Int, Int> {
        if (segments.isEmpty()) return 50 to 85

        val penaltyResults = segments.mapIndexed { idx, segment ->
            val point = samples.getOrNull(idx) ?: PointDto(53.3498, -6.2603)
            SegmentNoiseModel.calculatePenalty(
                segment = segment,
                point = point,
                currentHour = currentHour,
                currentTimeEpochMs = currentTimeEpochMs,
                isLiveTrafficAvailable = isTrafficFeedLive,
                isCrowdFeedAvailable = isCrowdFeedLive,
                rainMmPerHour = rainMmPerHour,
                windKmh = windKmh,
                weatherWarning = weatherWarning
            )
        }

        val scores = penaltyResults.map { it.score }
        val airScores = penaltyResults.map { it.airQualitySubScore }

        val meanScore = scores.average()
        val meanAirScore = airScores.average().roundToInt().coerceIn(0, 100)

        // Calculate worst 200m stretch score
        val windowSize = max(1, ceil(WORST_STRETCH_WINDOW_METERS / SAMPLE_INTERVAL_METERS).toInt())
        val worstStretchScore: Double = if (scores.size >= windowSize) {
            var minWindowAvg = Double.MAX_VALUE
            for (i in 0..scores.size - windowSize) {
                val windowAvg = scores.subList(i, i + windowSize).average()
                if (windowAvg < minWindowAvg) {
                    minWindowAvg = windowAvg
                }
            }
            minWindowAvg
        } else {
            scores.average()
        }

        val quietScore = (0.7 * meanScore + 0.3 * worstStretchScore).roundToInt().coerceIn(0, 100)
        return quietScore to meanAirScore
    }

    internal fun metersBetween(a: PointDto, b: PointDto): Double {
        val latMid = Math.toRadians((a.lat + b.lat) / 2.0)
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLng = Math.toRadians(b.lng - a.lng)
        val x = dLng * cos(latMid)
        val y = dLat
        return sqrt(x * x + y * y) * 6_371_000.0
    }

    private fun mockSegmentLookup(point: PointDto): StreetSegment {
        val isGreen = point.lat > 53.345 && point.lng < -6.255
        return StreetSegment(
            id = "seg_${point.lat}_${point.lng}",
            roadClass = if (isGreen) "footway" else "residential",
            isLit = true,
            hasSteps = false,
            isNearGreenSpace = isGreen
        )
    }

    private data class ScoredRouteDetails(
        val quietScore: Int,
        val airQualityScore: Int,
        val shortScore: Int,
        val confidenceScore: Int,
        val extraMinutes: Int,
        val isShortest: Boolean
    )
}
