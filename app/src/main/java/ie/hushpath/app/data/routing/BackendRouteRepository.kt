package ie.hushpath.app.data.routing

import android.os.SystemClock
import ie.hushpath.app.core.RouteComparison
import ie.hushpath.app.core.RouteNotice
import ie.hushpath.app.core.RoutePoint
import ie.hushpath.app.core.RouteResult
import ie.hushpath.app.core.SensoryOption
import ie.hushpath.app.data.api.ClientApiResponse
import ie.hushpath.app.data.api.ClientCandidateRoute
import ie.hushpath.app.data.api.ClientPoint
import ie.hushpath.app.data.api.ClientRouteCompareRequest
import ie.hushpath.app.data.api.ClientRouteComparison
import ie.hushpath.app.data.api.ClientScoredRoute
import kotlin.math.max
import kotlin.math.roundToInt

private const val CACHE_MS = 5 * 60_000L
private const val SERVER_ROUTE_PREFIX = "own-"

/**
 * Google's walking routes, scored by our server. Google supplies the candidates; the server decides which is
 * quietest from real data. With no data for the area the routes come back unscored (never a made-up score), and
 * the server needs no login, so guests get the same scores as signed-in users.
 */
class BackendRouteRepository(
    private val fetchRoutes: suspend (RoutePoint, RoutePoint) -> List<WalkingRoute>,
    private val score: suspend (ClientRouteCompareRequest) -> ClientApiResponse<ClientRouteComparison>,
    // Time since boot, which only moves forward, so the cache can't outlive a clock set back.
    private val now: () -> Long = SystemClock::elapsedRealtime
) : RouteRepository {

    private class Cached(val origin: RoutePoint, val destination: RoutePoint, val at: Long, val routes: List<WalkingRoute>)

    private var cached: Cached? = null

    // The slider and checkboxes change only how the server picks, so they reuse Google's last answer.
    override suspend fun compare(
        origin: RoutePoint,
        destination: RoutePoint,
        detour: Float,
        sensoryOptions: Set<SensoryOption>
    ): RouteComparison {
        val routes = cached
            ?.takeIf { it.origin == origin && it.destination == destination && now() - it.at < CACHE_MS }
            ?.routes
            ?: fetchRoutes(origin, destination).also { cached = Cached(origin, destination, now(), it) }

        val request = ClientRouteCompareRequest(
            candidates = routes.mapIndexed { index, route ->
                ClientCandidateRoute(
                    id = index.toString(),
                    path = route.path.map { ClientPoint(it.lat, it.lng) },
                    distanceMeters = route.distanceMeters.toDouble(),
                    durationSeconds = route.durationSeconds.toDouble()
                )
            },
            origin = ClientPoint(origin.lat, origin.lng),
            destination = ClientPoint(destination.lat, destination.lng),
            detourCap = detour,
            onlyLit = SensoryOption.LIT_STREETS in sensoryOptions,
            avoidSteps = SensoryOption.AVOID_STEPS in sensoryOptions,
            preferParks = SensoryOption.PREFER_PARKS in sensoryOptions,
            avoidBusy = SensoryOption.AVOID_BUSY in sensoryOptions
        )

        val response = score(request)
        val data = response.data
        return if (response.success && data != null) {
            data.toComparison(routes)
        } else {
            // No scoring data for the area, or the server can't be reached: Google's routes still get the
            // walker there, so show the shortest one unscored rather than failing the whole search.
            unscored(routes, notice = null)
        }
    }
}

private fun ClientRouteComparison.toComparison(routes: List<WalkingRoute>): RouteComparison {
    val notice = notice?.let { runCatching { RouteNotice.valueOf(it) }.getOrNull() }
    // A filter can leave no route at all, so the server has nothing to score: show Google's shortest, unscored.
    if (this.routes.isEmpty()) return unscored(routes, notice)

    fun resultFor(scored: ClientScoredRoute): RouteResult {
        // Routes the server made come back with their paths, and no turn-by-turn steps. Google's are the app's own.
        val own = scored.id.startsWith(SERVER_ROUTE_PREFIX)
        val google = if (own) null else scored.id.toIntOrNull()?.let(routes::getOrNull)
        val path = if (own) scored.path?.map { RoutePoint(it.lat, it.lng) } else google?.path
        if (path == null || path.size < 2) throw RouteException.Failed(0)
        return RouteResult(
            path = path,
            distanceKm = (scored.distanceMeters / 1000).toFloat(),
            minutes = max(1, (scored.durationSeconds / 60).roundToInt()),
            score = scored.quietScore,
            shortScore = scored.shortScore,
            confidenceScore = scored.confidence,
            steps = google?.steps.orEmpty()
        )
    }

    val recommended = this.routes.firstOrNull { it.isRecommended } ?: this.routes.first()
    val shortest = this.routes.firstOrNull { it.isShortest } ?: recommended
    return RouteComparison(quiet = resultFor(recommended), shortest = resultFor(shortest), notice = notice)
}

/** Google's shortest route for both, with no scores. */
private fun unscored(routes: List<WalkingRoute>, notice: RouteNotice?): RouteComparison {
    val route = routes.minWith(compareBy({ it.distanceMeters }, { it.durationSeconds }))
    val result = RouteResult(
        path = route.path,
        distanceKm = route.distanceMeters / 1000f,
        minutes = max(1, (route.durationSeconds / 60.0).roundToInt()),
        score = null,
        shortScore = null,
        confidenceScore = null,
        steps = route.steps
    )
    return RouteComparison(quiet = result, shortest = result, notice = notice)
}
