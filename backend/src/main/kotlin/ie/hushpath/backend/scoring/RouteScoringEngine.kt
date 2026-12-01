package ie.hushpath.backend.scoring

import ie.hushpath.backend.geo.metersBetween
import ie.hushpath.backend.scoring.ScoringSettings.AVERAGE_SHARE
import ie.hushpath.backend.scoring.ScoringSettings.ENDPOINT_EXEMPT_M
import ie.hushpath.backend.scoring.ScoringSettings.SAMPLE_SPACING_M
import ie.hushpath.backend.scoring.ScoringSettings.WORST_STRETCH_M
import java.time.ZonedDateTime
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/** A walking route the app got from its routing provider, to be scored. */
@Serializable
data class CandidateRouteInput(
    val id: String,
    val path: List<PointDto>,
    val distanceMeters: Double,
    val durationSeconds: Double
)

@Serializable
data class ScoredRouteDto(
    val id: String,
    val distanceMeters: Double,
    val durationSeconds: Double,
    /** Out of 100, or null when no data covers this route. */
    val quietScore: Int?,
    /** 100 × the shortest route's length ÷ this route's length. */
    val shortScore: Int,
    /** How much of the scoring weight had data, out of 100. */
    val confidence: Int,
    /** Minutes more than the shortest route (less than zero when it is faster). */
    val extraMinutes: Int,
    val isShortest: Boolean,
    val isRecommended: Boolean,
    /** Only for routes the server worked out itself: the app has the paths of the ones it sent. */
    val path: List<PointDto>? = null
)

/** Why the answer is not the usual choice of routes. Each names the setting behind it, so the app can say so. */
@Serializable
enum class RouteNotice {
    /** The detour cap left only the shortest route. */
    NO_QUIETER_ROUTE_WITHIN_CAP,
    NO_LIT_ROUTE_WITHIN_CAP,
    NO_STEP_FREE_ROUTE_WITHIN_CAP,
    /** Some routes are lit and some step-free, but none within the cap is both. */
    NO_LIT_STEP_FREE_ROUTE_WITHIN_CAP
}

@Serializable
data class RouteComparisonDto(
    /**
     * Every route within the cap that passes the filters, best first. When a filter leaves none, just the shortest route
     * (scored as usual) with a [notice] naming the filter.
     */
    val routes: List<ScoredRouteDto>,
    val notice: RouteNotice? = null,
    val detourCap: Double,
    val onlyLit: Boolean,
    val avoidSteps: Boolean
)

data class RoutePreferences(
    val detourCap: Double,
    val onlyLit: Boolean = false,
    val avoidSteps: Boolean = false,
    val preferParks: Boolean = false,
    val avoidBusy: Boolean = false
)

object RouteScoringEngine {

    private val worstStretchSamples = (WORST_STRETCH_M / SAMPLE_SPACING_M).roundToInt() + 1

    /**
     * Scores the candidates and ranks them, quietest first. Returns null when no route that passes the cap and the
     * filters has any data along it, as there is then nothing honest to rank them by.
     *
     * The cap and the filters are hard limits applied before scoring. The baseline is the shortest candidate: a
     * route may be at most [RoutePreferences.detourCap] times its length and its time. At a cap of 1 only the
     * shortest route is allowed.
     */
    fun compare(
        candidates: List<CandidateRouteInput>,
        prefs: RoutePreferences,
        source: SignalSource,
        time: ZonedDateTime
    ): RouteComparisonDto? {
        require(candidates.isNotEmpty()) { "At least one candidate route is needed" }

        val shortest = candidates.minWith(compareBy({ it.distanceMeters }, { it.durationSeconds }))
        val withinCap = candidates.filter { it === shortest || withinCap(it, shortest, prefs.detourCap) }

        val sampled = withinCap.map { route ->
            val samples = samplePath(route.path)
            route to samples.map { source.at(it, time) }
        }
        val allowed = sampled.filter { (_, inputs) -> passesLit(inputs, prefs) && passesSteps(inputs, prefs) }

        fun answer(routes: List<ScoredRouteDto>, notice: RouteNotice?) =
            RouteComparisonDto(routes, notice, prefs.detourCap, prefs.onlyLit, prefs.avoidSteps)

        // Every route within the cap fails a filter. The shortest is still shown with its real scores, and the notice
        // names the filter that left nothing better, so the walker sees what the walk is like and why.
        if (allowed.isEmpty()) {
            val fallback = scoreRoutes(sampled.filter { it.first === shortest }, shortest, prefs)
            if (fallback.none { it.quietScore != null }) return null
            return answer(listOf(fallback.single().copy(isRecommended = true)), blockingFilter(sampled, prefs))
        }

        val scored = scoreRoutes(allowed, shortest, prefs)
        if (scored.none { it.quietScore != null }) return null

        val ranked = scored.sortedWith(
            compareByDescending<ScoredRouteDto> { it.quietScore ?: -1 }.thenBy { it.durationSeconds }.thenBy { it.distanceMeters }
        )
        val routes = listOf(ranked.first().copy(isRecommended = true)) + ranked.drop(1)
        val onlyShortestFits = withinCap.size == 1 && candidates.size > 1
        return answer(routes, if (onlyShortestFits) RouteNotice.NO_QUIETER_ROUTE_WITHIN_CAP else null)
    }

    private fun scoreRoutes(
        routes: List<Pair<CandidateRouteInput, List<PointInputs>>>,
        shortest: CandidateRouteInput,
        prefs: RoutePreferences
    ): List<ScoredRouteDto> {
        val weights = SampleScoring.weights(prefs.preferParks, prefs.avoidBusy)
        return routes.map { (route, inputs) ->
            val samples = inputs.map { SampleScoring.score(it, weights) }
            val quiet = routeScore(samples.mapNotNull { it.score })
            ScoredRouteDto(
                id = route.id,
                distanceMeters = route.distanceMeters,
                durationSeconds = route.durationSeconds,
                quietScore = quiet?.roundToInt(),
                shortScore = (100 * shortest.distanceMeters / route.distanceMeters).roundToInt().coerceAtMost(100),
                confidence = (100 * samples.map { it.coverage }.average() * if (prefs.onlyLit) knownLightingShare(inputs) else 1.0).roundToInt(),
                extraMinutes = ((route.durationSeconds - shortest.durationSeconds) / 60).roundToInt(),
                isShortest = route === shortest,
                isRecommended = false
            )
        }
    }

    private fun withinCap(route: CandidateRouteInput, shortest: CandidateRouteInput, cap: Double): Boolean =
        cap > 1.0 &&
            route.distanceMeters <= shortest.distanceMeters * cap &&
            route.durationSeconds <= shortest.durationSeconds * cap

    // Only a spot tagged unlit rules a route out, apart from those at the very start and end, which can't be avoided.
    // Lighting is patchily mapped (over half of Dublin's streets say nothing), so a spot with no data is allowed,
    // and the route's confidence falls by the share of spots that have none.
    private fun passesLit(inputs: List<PointInputs>, prefs: RoutePreferences): Boolean {
        if (!prefs.onlyLit) return true
        val forced = minOf((ENDPOINT_EXEMPT_M / SAMPLE_SPACING_M).roundToInt(), inputs.size / 3)
        return inputs.withIndex().none { (index, spot) -> spot.lit == false && index >= forced && index < inputs.size - forced }
    }

    private fun knownLightingShare(inputs: List<PointInputs>) = inputs.count { it.lit != null }.toDouble() / inputs.size

    private fun passesSteps(inputs: List<PointInputs>, prefs: RoutePreferences) = !prefs.avoidSteps || inputs.none { it.steps == true }

    private fun blockingFilter(sampled: List<Pair<CandidateRouteInput, List<PointInputs>>>, prefs: RoutePreferences): RouteNotice {
        val anyLit = sampled.any { passesLit(it.second, prefs) }
        val anyStepFree = sampled.any { passesSteps(it.second, prefs) }
        return when {
            prefs.onlyLit && !anyLit -> RouteNotice.NO_LIT_ROUTE_WITHIN_CAP
            prefs.avoidSteps && !anyStepFree -> RouteNotice.NO_STEP_FREE_ROUTE_WITHIN_CAP
            else -> RouteNotice.NO_LIT_STEP_FREE_ROUTE_WITHIN_CAP
        }
    }

    /** 70% the average of the scored samples and 30% the worst 200 m of them. Null when none has data. */
    internal fun routeScore(scores: List<Double>): Double? {
        if (scores.isEmpty()) return null
        val worst = if (scores.size <= worstStretchSamples) {
            scores.average()
        } else {
            scores.windowed(worstStretchSamples).minOf { it.average() }
        }
        return AVERAGE_SHARE * scores.average() + (1 - AVERAGE_SHARE) * worst
    }

    /** Points every [spacing] metres along [path], starting at its first point and ending at its last. */
    internal fun samplePath(path: List<PointDto>, spacing: Double = SAMPLE_SPACING_M): List<PointDto> {
        if (path.size < 2) return path
        val samples = mutableListOf(path.first())
        var toNext = spacing
        for ((a, b) in path.zipWithNext()) {
            val leg = metersBetween(a, b)
            var along = 0.0
            while (leg - along >= toNext) {
                along += toNext
                val f = along / leg
                samples += PointDto(a.lat + (b.lat - a.lat) * f, a.lng + (b.lng - a.lng) * f)
                toNext = spacing
            }
            toNext -= leg - along
        }
        if (samples.last() != path.last()) samples += path.last()
        return samples
    }

}
