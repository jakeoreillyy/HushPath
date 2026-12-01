package ie.hushpath.backend

import ie.hushpath.backend.db.DatabaseFactory
import ie.hushpath.backend.db.DatabaseFactory.dbQuery
import ie.hushpath.backend.db.FriendsTable
import ie.hushpath.backend.db.UserPreferencesTable
import ie.hushpath.backend.db.UsersTable
import ie.hushpath.backend.db.WalksTable
import ie.hushpath.backend.models.ApiResponse
import ie.hushpath.backend.models.AuthRequest
import ie.hushpath.backend.models.AuthResponse
import ie.hushpath.backend.routes.RouteScoreRequest
import ie.hushpath.backend.routing.GeneratedRoute
import ie.hushpath.backend.routing.RouteGenerator
import ie.hushpath.backend.scoring.CandidateRouteInput
import ie.hushpath.backend.scoring.NearbyRoad
import ie.hushpath.backend.scoring.PointDto
import ie.hushpath.backend.scoring.PointInputs
import ie.hushpath.backend.scoring.RouteComparisonDto
import ie.hushpath.backend.scoring.SignalSource
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.sql.deleteAll
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RouteScoringRoutesTest {

    @Before
    fun cleanDatabase() {
        DatabaseFactory.init()
        clearTables()
    }

    @After
    fun removePreferences() {
        clearTables()
    }

    private fun clearTables() {
        runBlocking {
            dbQuery {
                UserPreferencesTable.deleteAll()
                WalksTable.deleteAll()
                FriendsTable.deleteAll()
                UsersTable.deleteAll()
            }
        }
    }

    // A made-up city for the tests: streets east of -6.265 are lit main roads, those west of it unlit paths.
    private val city = object : SignalSource {
        override val hasData = true
        override fun at(point: PointDto, time: ZonedDateTime) =
            if (point.lng > -6.265) PointInputs(roads = listOf(NearbyRoad("primary", 5.0)), lit = true, greenShare = 0.0)
            else PointInputs(roads = emptyList(), lit = false, greenShare = 0.9)
    }

    private fun route(id: String, lng: Double, meters: Double = 800.0) = CandidateRouteInput(
        id = id,
        path = listOf(PointDto(53.33, lng), PointDto(53.33 + meters / 111_320, lng)),
        distanceMeters = meters,
        durationSeconds = meters / 1.3
    )

    private val road = route("road", -6.260)
    private val path = route("path", -6.280, 900.0)

    private fun ApplicationTestBuilder.jsonClient() = createClient { install(ContentNegotiation) { json() } }

    private suspend fun HttpClient.registerToken(): String = post("/auth/register") {
        contentType(ContentType.Application.Json)
        setBody(AuthRequest("alice@hushpath.ie", "correct-horse-battery", "alice"))
    }.body<ApiResponse<AuthResponse>>().data!!.token

    private suspend fun HttpClient.compare(token: String?, request: RouteScoreRequest): HttpResponse = post("/routes/compare") {
        contentType(ContentType.Application.Json)
        token?.let { bearerAuth(it) }
        setBody(request)
    }

    // The JSON is written by hand here, as the client can't encode a NaN the way a careless caller might send one.
    private suspend fun HttpClient.compareRaw(token: String, json: String): HttpResponse = post("/routes/compare") {
        contentType(ContentType.Application.Json)
        bearerAuth(token)
        setBody(json)
    }

    @Test
    fun `a guest gets the same scores as a signed-in user`() = testApplication {
        application { module { city } }
        val client = jsonClient()

        val guest = client.compare(null, RouteScoreRequest(listOf(road, path))).body<ApiResponse<RouteComparisonDto>>().data!!
        val member = client.compare(client.registerToken(), RouteScoreRequest(listOf(road, path))).body<ApiResponse<RouteComparisonDto>>().data!!

        assertEquals(member, guest)
        assertEquals(2, guest.routes.size)
    }

    @Test
    fun `a request with no candidate routes is rejected rather than given made-up routes`() = testApplication {
        application { module { city } }
        val client = jsonClient()
        val response = client.compare(client.registerToken(), RouteScoreRequest(candidates = emptyList()))

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals("INVALID_REQUEST", response.body<ApiResponse<Unit>>().code)
    }

    @Test
    fun `bad numbers, an out-of-range detour and repeated ids are rejected`() = testApplication {
        application { module { city } }
        val client = jsonClient()
        val token = client.registerToken()

        val nan = """{"candidates":[{"id":"a","path":[{"lat":NaN,"lng":-6.26},{"lat":53.34,"lng":-6.26}],"distanceMeters":800,"durationSeconds":600}]}"""
        assertEquals(HttpStatusCode.BadRequest, client.compareRaw(token, nan).status)

        val tooFar = client.compare(token, RouteScoreRequest(listOf(road), detourCap = 3f))
        assertEquals(HttpStatusCode.BadRequest, tooFar.status)
        assertEquals("INVALID_DETOUR", tooFar.body<ApiResponse<Unit>>().code)

        assertEquals(HttpStatusCode.BadRequest, client.compare(token, RouteScoreRequest(listOf(road, road))).status)
        assertEquals(HttpStatusCode.BadRequest, client.compare(token, RouteScoreRequest(listOf(road.copy(distanceMeters = 0.0)))).status)
    }

    @Test
    fun `nothing is scored before any data has loaded`() = testApplication {
        application { module() }
        val client = jsonClient()
        val response = client.compare(client.registerToken(), RouteScoreRequest(listOf(road)))

        assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
        assertEquals("SCORING_DATA_UNAVAILABLE", response.body<ApiResponse<Unit>>().code)
    }

    @Test
    fun `routes come back scored with the quieter one recommended`() = testApplication {
        application { module { city } }
        val client = jsonClient()
        val response = client.compare(client.registerToken(), RouteScoreRequest(listOf(road, path), onlyLit = false))
        val result = response.body<ApiResponse<RouteComparisonDto>>().data!!

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(listOf("path", "road"), result.routes.map { it.id })
        assertTrue(result.routes.first().isRecommended)
        assertTrue(result.routes.all { it.quietScore != null && it.confidence > 0 })
    }

    @Test
    fun `the settings in the request decide which routes are allowed`() = testApplication {
        application { module { city } }
        val client = jsonClient()

        val lit = client.compare(null, RouteScoreRequest(listOf(road, path), onlyLit = true)).body<ApiResponse<RouteComparisonDto>>().data!!
        assertEquals(listOf("road"), lit.routes.map { it.id })
        assertTrue(lit.onlyLit)

        val any = client.compare(null, RouteScoreRequest(listOf(road, path), onlyLit = false)).body<ApiResponse<RouteComparisonDto>>().data!!
        assertEquals(2, any.routes.size)
    }

    // A generator that proposes the quiet path along longitude -6.280, whatever it is asked.
    private val quietPathGenerator = RouteGenerator { _, _, _ ->
        listOf(GeneratedRoute(path.path, path.distanceMeters))
    }

    private val from = PointDto(53.330, -6.260)
    private val to = PointDto(53.337, -6.260)

    @Test
    fun `routes the server works out are scored with the app's, and come back with their paths`() = testApplication {
        application { module({ quietPathGenerator }) { city } }
        val client = jsonClient()

        val result = client.compare(null, RouteScoreRequest(listOf(road), origin = from, destination = to)).body<ApiResponse<RouteComparisonDto>>().data!!

        assertEquals(setOf("road", "own-0"), result.routes.map { it.id }.toSet())
        assertEquals("own-0", result.routes.first { it.isRecommended }.id)
        assertEquals(path.path, result.routes.first { it.id == "own-0" }.path)
        // Timed at the pace of the app's route (road: 800 m in 800 / 1.3 s), not at a speed of its own.
        assertEquals(path.distanceMeters / 1.3, result.routes.first { it.id == "own-0" }.durationSeconds, 1e-6)
        assertNull(result.routes.first { it.id == "road" }.path)
    }

    @Test
    fun `without an origin and destination the server adds no routes of its own`() = testApplication {
        application { module({ quietPathGenerator }) { city } }

        val result = jsonClient().compare(null, RouteScoreRequest(listOf(road))).body<ApiResponse<RouteComparisonDto>>().data!!

        assertEquals(listOf("road"), result.routes.map { it.id })
    }

    @Test
    fun `an origin without a destination, or an id the server keeps for its own routes, is rejected`() = testApplication {
        application { module({ quietPathGenerator }) { city } }
        val client = jsonClient()

        assertEquals(HttpStatusCode.BadRequest, client.compare(null, RouteScoreRequest(listOf(road), origin = from)).status)
        assertEquals(HttpStatusCode.BadRequest, client.compare(null, RouteScoreRequest(listOf(road.copy(id = "own-7")), origin = from, destination = to)).status)
    }
}
