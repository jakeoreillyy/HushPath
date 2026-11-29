package ie.hushpath.app.data.routing

import ie.hushpath.app.core.Maneuver
import ie.hushpath.app.core.RoutePoint
import ie.hushpath.app.core.RouteStep
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.cio.CIO
import io.ktor.client.engine.cio.endpoint
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.ContentConvertException
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One walking route as Google describes it, before the app decides which is quiet or shortest. */
data class WalkingRoute(
    val path: List<RoutePoint>,
    val distanceMeters: Int,
    val durationSeconds: Int,
    val steps: List<RouteStep> = emptyList()
)

private const val COMPUTE_ROUTES_URL = "https://routes.googleapis.com/directions/v2:computeRoutes"

// Only ask for what is used: Google bills by the fields requested.
private const val FIELD_MASK = "routes.distanceMeters,routes.duration,routes.polyline.encodedPolyline," +
    "routes.legs.steps.endLocation,routes.legs.steps.navigationInstruction"

/**
 * Asks the Google Routes API for walking routes, including alternatives where Google has them.
 * A key restricted to this Android app is only accepted with [appPackage] and [appCertSha1] sent along.
 * Tests pass a mock engine instead of the real network one.
 */
class GoogleRoutesClient(
    private val apiKey: String,
    private val appPackage: String,
    private val appCertSha1: String?,
    engine: HttpClientEngine = CIO.create {
        requestTimeout = 10_000
        endpoint {
            connectTimeout = 5_000
            socketTimeout = 10_000
        }
    }
) {
    private val client = HttpClient(engine) {
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
    }

    /** At least one route, or throws a [RouteException]. */
    suspend fun walkingRoutes(origin: RoutePoint, destination: RoutePoint): List<WalkingRoute> {
        val response = try {
            client.post(COMPUTE_ROUTES_URL) {
                header("X-Goog-Api-Key", apiKey)
                header("X-Goog-FieldMask", FIELD_MASK)
                header("X-Android-Package", appPackage)
                appCertSha1?.let { header("X-Android-Cert", it) }
                contentType(ContentType.Application.Json)
                setBody(
                    ComputeRoutesRequest(
                        origin = Waypoint.at(origin),
                        destination = Waypoint.at(destination),
                        travelMode = "WALK",
                        computeAlternativeRoutes = true
                    )
                )
            }
        } catch (e: Exception) {
            // Not only IOException: offline, CIO fails the DNS lookup with UnresolvedAddressException.
            currentCoroutineContext().ensureActive() // let real cancellation through
            throw RouteException.Network(e)
        }

        when (response.status) {
            HttpStatusCode.OK -> Unit
            HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden -> throw RouteException.BadKey()
            // Google reports a wrong key as a 400 rather than a 401.
            HttpStatusCode.BadRequest if "API_KEY_INVALID" in response.bodyAsText() -> throw RouteException.BadKey()
            HttpStatusCode.TooManyRequests -> throw RouteException.QuotaExceeded()
            else -> throw RouteException.Failed(response.status.value)
        }

        // Ktor wraps every decoding error, including malformed JSON, in a ContentConvertException.
        val routes = try {
            response.body<ComputeRoutesResponse>().routes
        } catch (e: ContentConvertException) {
            throw RouteException.Failed(response.status.value, e)
        }.mapNotNull { it.toWalkingRoute() }

        // Google answers 200 with an empty body when there is no route.
        if (routes.isEmpty()) throw RouteException.NoRoute()
        return routes
    }

    private fun RouteDto.toWalkingRoute(): WalkingRoute? {
        val encoded = polyline?.encodedPolyline ?: return null
        val seconds = duration?.removeSuffix("s")?.toDoubleOrNull() ?: return null
        val path = try {
            PolylineDecoder.decode(encoded)
        } catch (_: IllegalArgumentException) {
            return null
        }
        val steps = legs.flatMap { it.steps }.mapNotNull { it.toRouteStep() }
        return WalkingRoute(path, distanceMeters, seconds.toInt(), steps)
    }

    // A step without an end point can't be placed on the route, so it is left out.
    private fun StepDto.toRouteStep(): RouteStep? {
        val end = endLocation?.latLng ?: return null
        return RouteStep(
            maneuver = navigationInstruction?.maneuver.toManeuver(),
            instruction = navigationInstruction?.instructions?.takeIf { it.isNotBlank() },
            end = RoutePoint(end.latitude, end.longitude)
        )
    }
}

@Serializable
private data class ComputeRoutesRequest(
    val origin: Waypoint,
    val destination: Waypoint,
    val travelMode: String,
    val computeAlternativeRoutes: Boolean
)

@Serializable
private data class Waypoint(val location: WaypointLocation) {
    companion object {
        fun at(point: RoutePoint) = Waypoint(WaypointLocation(LatLng(point.lat, point.lng)))
    }
}

@Serializable
private data class WaypointLocation(val latLng: LatLng)

@Serializable
private data class LatLng(val latitude: Double, val longitude: Double)

@Serializable
private data class ComputeRoutesResponse(val routes: List<RouteDto> = emptyList())

@Serializable
private data class RouteDto(
    val distanceMeters: Int = 0,
    // Google sends durations as text, like "843s".
    val duration: String? = null,
    val polyline: PolylineDto? = null,
    val legs: List<LegDto> = emptyList()
)

@Serializable
private data class LegDto(val steps: List<StepDto> = emptyList())

@Serializable
private data class StepDto(
    val endLocation: WaypointLocation? = null,
    val navigationInstruction: NavigationInstructionDto? = null
)

@Serializable
private data class NavigationInstructionDto(val maneuver: String? = null, val instructions: String? = null)

// Google names many maneuvers (TURN_SLIGHT_LEFT, KEEP_RIGHT, UTURN_LEFT...). Only the direction matters here.
internal fun String?.toManeuver(): Maneuver = when {
    this == null -> Maneuver.STRAIGHT
    startsWith("UTURN") -> Maneuver.U_TURN
    endsWith("LEFT") -> Maneuver.LEFT
    endsWith("RIGHT") -> Maneuver.RIGHT
    else -> Maneuver.STRAIGHT
}

@Serializable
private data class PolylineDto(val encodedPolyline: String? = null)
