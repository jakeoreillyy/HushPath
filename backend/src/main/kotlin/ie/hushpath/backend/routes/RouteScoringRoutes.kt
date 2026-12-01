package ie.hushpath.backend.routes

import ie.hushpath.backend.models.ApiResponse
import ie.hushpath.backend.scoring.CandidateRouteInput
import ie.hushpath.backend.scoring.PointDto
import ie.hushpath.backend.scoring.RouteComparisonResult
import ie.hushpath.backend.scoring.RouteScoringEngine
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import java.util.Calendar
import kotlinx.serialization.Serializable

@Serializable
data class RouteScoreRequest(
    val origin: PointDto,
    val destination: PointDto,
    val detourCap: Float = 1.5f,
    val onlyLit: Boolean = false,
    val avoidSteps: Boolean = false,
    val currentHour: Int? = null,
    val currentTimeEpochMs: Long? = null,
    val isTrafficFeedLive: Boolean = true,
    val isCrowdFeedLive: Boolean = true,
    val candidates: List<CandidateRouteInput> = emptyList()
)

fun Route.routeScoringRoutes() {
    post("/routes/compare") {
        val request = try {
            call.receive<RouteScoreRequest>()
        } catch (e: Exception) {
            call.respond(
                HttpStatusCode.BadRequest,
                ApiResponse<RouteComparisonResult>(
                    success = false,
                    error = "Invalid route scoring request payload",
                    code = "INVALID_REQUEST"
                )
            )
            return@post
        }

        val candidatesToScore = if (request.candidates.isNotEmpty()) {
            request.candidates
        } else {
            // Generate baseline candidates if none passed (e.g. mock server test)
            val pathShortest = listOf(
                request.origin,
                PointDto((request.origin.lat + request.destination.lat) / 2.0, (request.origin.lng + request.destination.lng) / 2.0),
                request.destination
            )
            val pathQuiet = listOf(
                request.origin,
                PointDto(request.origin.lat + 0.003, request.origin.lng - 0.002),
                PointDto(request.destination.lat + 0.002, request.destination.lng - 0.001),
                request.destination
            )
            listOf(
                CandidateRouteInput("route_shortest", pathShortest, distanceKm = 1.0f, durationMinutes = 10),
                CandidateRouteInput("route_quiet", pathQuiet, distanceKm = 1.3f, durationMinutes = 14)
            )
        }

        val nowEpoch = request.currentTimeEpochMs ?: System.currentTimeMillis()
        val hour = request.currentHour ?: Calendar.getInstance().get(Calendar.HOUR_OF_DAY)

        val result = RouteScoringEngine.compareAndScore(
            candidates = candidatesToScore,
            detourCap = request.detourCap,
            onlyLit = request.onlyLit,
            avoidSteps = request.avoidSteps,
            currentHour = hour,
            currentTimeEpochMs = nowEpoch,
            isTrafficFeedLive = request.isTrafficFeedLive,
            isCrowdFeedLive = request.isCrowdFeedLive
        )

        call.respond(
            HttpStatusCode.OK,
            ApiResponse(
                success = true,
                data = result
            )
        )
    }
}
