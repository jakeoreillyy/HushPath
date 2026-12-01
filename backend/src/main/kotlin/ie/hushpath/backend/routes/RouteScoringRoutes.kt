package ie.hushpath.backend.routes

import ie.hushpath.backend.geo.metersBetween
import ie.hushpath.backend.models.ApiResponse
import ie.hushpath.backend.routing.GeneratedRoute
import ie.hushpath.backend.routing.NoRoutes
import ie.hushpath.backend.routing.RouteGenerator
import ie.hushpath.backend.scoring.CandidateRouteInput
import ie.hushpath.backend.scoring.PointDto
import ie.hushpath.backend.scoring.RouteComparisonDto
import ie.hushpath.backend.scoring.RoutePreferences
import ie.hushpath.backend.scoring.RouteScoringEngine
import ie.hushpath.backend.scoring.SignalSource
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.serialization.Serializable

// Limits that keep one request cheap: a handful of routes, each a walk rather than a road trip.
private const val MAX_CANDIDATES = 10
private const val MAX_PATH_POINTS = 5_000
private const val MAX_ROUTE_METERS = 30_000.0
private const val MAX_ID_LENGTH = 64
private const val OWN_ROUTE_PREFIX = "own-"
const val DEFAULT_DETOUR = 1.5f

// Opening hours, rush hours and event times are all Irish local time.
private val DUBLIN = ZoneId.of("Europe/Dublin")

/**
 * Open to guests as well as signed-in users: the app sends every setting, and the server stores nothing about the
 * caller. A setting left out is off, and the detour is [DEFAULT_DETOUR]. With [origin] and [destination] the server also
 * works out walking routes of its own (when it has a street map) and scores them with the app's candidates.
 */
@Serializable
data class RouteScoreRequest(
    val candidates: List<CandidateRouteInput> = emptyList(),
    val origin: PointDto? = null,
    val destination: PointDto? = null,
    val detourCap: Float = DEFAULT_DETOUR,
    val onlyLit: Boolean = false,
    val avoidSteps: Boolean = false,
    val preferParks: Boolean = false,
    val avoidBusy: Boolean = false
)

fun Route.routeScoringRoutes(signals: () -> SignalSource, routes: () -> RouteGenerator = { NoRoutes }) {
    post("/routes/compare") {
        val request = runCatching { call.receive<RouteScoreRequest>() }.getOrNull()
        // Routes come from the app's routing provider. The server never makes one up.
        val problem = if (request == null) "Invalid route scoring request" else problemWith(request)
        if (request == null || problem != null) {
            val code = if (request != null && !request.detourCapIsValid()) "INVALID_DETOUR" else "INVALID_REQUEST"
            return@post call.respond(HttpStatusCode.BadRequest, ApiResponse<RouteComparisonDto>(false, error = problem, code = code))
        }

        val source = signals()
        if (!source.hasData) return@post call.respond(HttpStatusCode.ServiceUnavailable, noData)

        val prefs = RoutePreferences(
            detourCap = request.detourCap.toDouble(),
            onlyLit = request.onlyLit,
            avoidSteps = request.avoidSteps,
            preferParks = request.preferParks,
            avoidBusy = request.avoidBusy
        )
        val own = ownRoutes(request, routes())
        val result = RouteScoringEngine.compare(request.candidates + own.map { it.second }, prefs, source, ZonedDateTime.now(DUBLIN))
            ?: return@post call.respond(HttpStatusCode.ServiceUnavailable, noData)
        // The app has Google's routes already, but not the ones we made, so those come back with their paths.
        val paths = own.associate { (generated, candidate) -> candidate.id to generated.path }
        call.respond(HttpStatusCode.OK, ApiResponse(true, data = result.copy(routes = result.routes.map { it.copy(path = paths[it.id]) })))
    }
}

// The server's own routes, as candidates to score. They never crowd out the app's: at most [MAX_CANDIDATES] in all.
private suspend fun ownRoutes(request: RouteScoreRequest, generator: RouteGenerator): List<Pair<GeneratedRoute, CandidateRouteInput>> {
    val from = request.origin ?: return emptyList()
    val to = request.destination ?: return emptyList()
    val generated = withContext(Dispatchers.Default) { generator.routes(from, to, request.avoidSteps) }
    // Google and our router assume different walking speeds, and mixing them would make "extra minutes" meaningless.
    // So our routes are timed at the pace of the routes the app sent.
    val secondsPerMeter = request.candidates.sumOf { it.durationSeconds } / request.candidates.sumOf { it.distanceMeters }
    return generated.take(MAX_CANDIDATES - request.candidates.size)
        .filter { it.path.size in 2..MAX_PATH_POINTS && it.distanceMeters > 0 && it.distanceMeters <= MAX_ROUTE_METERS }
        .mapIndexed { index, route ->
            route to CandidateRouteInput("$OWN_ROUTE_PREFIX$index", route.path, route.distanceMeters, route.distanceMeters * secondsPerMeter)
        }
}

private val noData = ApiResponse<RouteComparisonDto>(false, error = "No scoring data covers these routes yet", code = "SCORING_DATA_UNAVAILABLE")

private fun RouteScoreRequest.detourCapIsValid() = detourCap in MIN_DETOUR..MAX_DETOUR

// Ktor's default JSON accepts NaN and Infinity, so every number is checked for being finite as well as in range.
private fun problemWith(request: RouteScoreRequest): String? {
    val routes = request.candidates
    return when {
        routes.isEmpty() -> "Send at least one candidate route"
        routes.size > MAX_CANDIDATES -> "Send at most $MAX_CANDIDATES candidate routes"
        !request.detourCapIsValid() -> "Detour must be between $MIN_DETOUR and $MAX_DETOUR"
        routes.map { it.id }.toSet().size != routes.size -> "Candidate ids must be unique"
        routes.any { it.id.startsWith(OWN_ROUTE_PREFIX) } -> "Candidate ids can't start with $OWN_ROUTE_PREFIX"
        (request.origin == null) != (request.destination == null) -> "Send both origin and destination, or neither"
        listOfNotNull(request.origin, request.destination).any { !it.isValid() } -> "The origin and destination must be valid latitudes and longitudes"
        else -> routes.firstNotNullOfOrNull(::problemWith)
    }
}

private fun PointDto.isValid() = lat.isFinite() && lat in -90.0..90.0 && lng.isFinite() && lng in -180.0..180.0

private fun problemWith(route: CandidateRouteInput): String? = when {
    route.id.isBlank() || route.id.length > MAX_ID_LENGTH -> "Each candidate needs an id of up to $MAX_ID_LENGTH characters"
    route.path.size !in 2..MAX_PATH_POINTS -> "A route's path must have 2 to $MAX_PATH_POINTS points"
    route.path.any { !it.lat.isFinite() || it.lat !in -90.0..90.0 || !it.lng.isFinite() || it.lng !in -180.0..180.0 } ->
        "A route's path has a point that isn't a valid latitude and longitude"
    !route.distanceMeters.isFinite() || route.distanceMeters <= 0 || route.distanceMeters > MAX_ROUTE_METERS ->
        "A route's distance must be over 0 and at most ${MAX_ROUTE_METERS.toInt()} m"
    !route.durationSeconds.isFinite() || route.durationSeconds <= 0 -> "A route's duration must be over 0"
    route.path.zipWithNext().sumOf { (a, b) -> metersBetween(a, b) } > MAX_ROUTE_METERS ->
        "A route's path is longer than ${MAX_ROUTE_METERS.toInt()} m"
    else -> null
}
