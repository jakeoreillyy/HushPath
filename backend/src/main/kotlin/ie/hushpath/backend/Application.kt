package ie.hushpath.backend

import ie.hushpath.backend.db.DatabaseFactory
import ie.hushpath.backend.routes.authRoutes
import ie.hushpath.backend.routes.friendRoutes
import ie.hushpath.backend.routes.routeScoringRoutes
import ie.hushpath.backend.routes.userRoutes
import ie.hushpath.backend.routes.walkRoutes
import ie.hushpath.backend.security.JwtConfig
import ie.hushpath.backend.models.ApiResponse
import ie.hushpath.backend.geo.Area
import ie.hushpath.backend.ingest.FeedRunner
import ie.hushpath.backend.ingest.Http
import ie.hushpath.backend.ingest.dataFeeds
import ie.hushpath.backend.routing.RouteGenerator
import ie.hushpath.backend.routing.WalkingRoutes
import ie.hushpath.backend.scoring.ScoringData
import ie.hushpath.backend.scoring.SignalSource
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.http.content.HttpStatusCodeContent
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

private const val DEFAULT_PORT = 8080

fun main() {
    embeddedServer(CIO, port = resolvePort(System.getenv("PORT")), host = "0.0.0.0") {
        module()
        startDataFeeds()
    }.start(wait = true)
}

// How often to reload the scoring data even when no feed has run, so data whose TTL has run out stops counting.
private val SCORING_DATA_RELOAD = 15.minutes

/** Fetches the route scoring data on each feed's schedule, for the life of the server. Tests never start this. */
fun Application.startDataFeeds() {
    val feeds = dataFeeds(Area.configured())
    val ttls = feeds.associate { it.name to it.ttl }
    val http = Http()
    monitor.subscribe(ApplicationStopped) { http.close() }
    launch {
        while (isActive) {
            ScoringData.reload(ttls)
            delay(SCORING_DATA_RELOAD)
        }
    }
    FeedRunner(http, onSuccess = { ScoringData.reload(ttls) }).start(this, feeds)
    // Reading the street map takes a minute or two, so routes of our own are ready a little after the server is.
    launch(Dispatchers.IO) { WalkingRoutes.load() }
}

// Hosts such as Render and Railway say which port to listen on in PORT. A bad value stops the server starting,
// since quietly listening on the default would leave the host with nothing to route to.
internal fun resolvePort(value: String?): Int {
    if (value.isNullOrBlank()) return DEFAULT_PORT
    val port = value.trim().toIntOrNull()
    require(port != null && port in 1..65535) { "PORT must be a number from 1 to 65535, not \"$value\"" }
    return port
}

// [signals] is where route scoring gets its data and [routes] where it gets routes of its own. Tests pass their own.
fun Application.module(routes: () -> RouteGenerator = { WalkingRoutes.current }, signals: () -> SignalSource = { ScoringData.current }) {
    DatabaseFactory.init()

    install(ContentNegotiation) {
        json()
    }

    // Every failure leaves as the usual ApiResponse with a stable code, never a default error page.
    install(StatusPages) {
        exception<BadRequestException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, ApiResponse<Unit>(false, error = "Invalid request", code = "INVALID_REQUEST"))
        }
        exception<Throwable> { call, cause ->
            call.application.environment.log.error("Unhandled error on ${call.request.local.method.value} ${call.request.local.uri}", cause)
            call.respond(HttpStatusCode.InternalServerError, ApiResponse<Unit>(false, error = "Something went wrong", code = "INTERNAL_ERROR"))
        }
        // Fills in Ktor's own empty 404/405 (no such route or method); a route's own 404 keeps its ApiResponse.
        // ROUTE_NOT_FOUND, since the app already reads NOT_FOUND as "no such user".
        status(HttpStatusCode.NotFound, HttpStatusCode.MethodNotAllowed) { status ->
            if (content is HttpStatusCodeContent) {
                val code = if (status == HttpStatusCode.NotFound) "ROUTE_NOT_FOUND" else "METHOD_NOT_ALLOWED"
                call.respond(status, ApiResponse<Unit>(false, error = status.description, code = code))
            }
        }
    }

    install(Authentication) {
        jwt("auth-jwt") {
            realm = JwtConfig.realm
            verifier(JwtConfig.verifier)
            challenge { scheme, realm ->
                // A 401 must say how to authenticate, as Ktor's default challenge did.
                call.response.header(HttpHeaders.WWWAuthenticate, "$scheme realm=\"$realm\"")
                call.respond(HttpStatusCode.Unauthorized, ApiResponse<Unit>(false, error = "Unauthorized", code = "UNAUTHORIZED"))
            }
            validate { credential ->
                if (credential.payload.getClaim("userId").asString() != null) {
                    JWTPrincipal(credential.payload)
                } else null
            }
        }
    }

    routing {
        authRoutes()
        friendRoutes()
        walkRoutes()
        userRoutes()
        routeScoringRoutes(signals, routes)
    }
}
