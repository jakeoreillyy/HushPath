package ie.hushpath.app.data.routing

import ie.hushpath.app.core.Maneuver
import ie.hushpath.app.core.RoutePoint
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import java.io.IOException
import java.nio.channels.UnresolvedAddressException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private val Origin = RoutePoint(53.3331, -6.2489)
private val Destination = RoutePoint(53.3438, -6.2546)

// Google's documented example polyline, three points.
private const val ENCODED = "_p~iF~ps|U_ulLnnqC_mqNvxq`@"

private val TwoRoutes = """
    {"routes":[
      {"distanceMeters":1100,"duration":"843s","polyline":{"encodedPolyline":"$ENCODED"}},
      {"distanceMeters":900,"duration":"660s","polyline":{"encodedPolyline":"_p~iF~ps|U"}}
    ]}
""".trimIndent()

class GoogleRoutesClientTest {

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")

    private fun clientReplying(
        status: HttpStatusCode,
        body: String = "",
        certSha1: String? = "AB12",
        onRequest: (HttpRequestData) -> Unit = {}
    ) = GoogleRoutesClient(
        apiKey = "test-key",
        appPackage = "ie.hushpath.app",
        appCertSha1 = certSha1,
        engine = MockEngine { request ->
            onRequest(request)
            respond(body, status, jsonHeaders)
        }
    )

    private inline fun <reified T : RouteException> failureOf(client: GoogleRoutesClient): T =
        assertThrows(T::class.java) { runBlocking { client.walkingRoutes(Origin, Destination) } }

    private fun clientThrowing(error: Exception) = GoogleRoutesClient(
        apiKey = "test-key",
        appPackage = "ie.hushpath.app",
        appCertSha1 = null,
        engine = MockEngine { throw error }
    )

    @Test
    fun sendsAWalkingRequestWithTheKeyAndAppHeaders() = runBlocking {
        var request: HttpRequestData? = null
        val client = clientReplying(HttpStatusCode.OK, TwoRoutes) { request = it }

        client.walkingRoutes(Origin, Destination)

        val sent = request!!
        assertEquals(HttpMethod.Post, sent.method)
        assertEquals("https://routes.googleapis.com/directions/v2:computeRoutes", sent.url.toString())
        assertEquals("test-key", sent.headers["X-Goog-Api-Key"])
        assertTrue(sent.headers["X-Goog-FieldMask"]!!.contains("routes.polyline.encodedPolyline"))
        assertEquals("ie.hushpath.app", sent.headers["X-Android-Package"])
        assertEquals("AB12", sent.headers["X-Android-Cert"])

        val body = (sent.body as TextContent).text
        assertTrue(body.contains("\"travelMode\":\"WALK\""))
        assertTrue(body.contains("\"computeAlternativeRoutes\":true"))
        assertTrue(body.contains("\"latitude\":53.3331"))
        assertTrue(body.contains("\"longitude\":-6.2546"))
    }

    @Test
    fun leavesOutTheCertHeaderWhenItCouldNotBeRead() = runBlocking {
        var request: HttpRequestData? = null
        val client = clientReplying(HttpStatusCode.OK, TwoRoutes, certSha1 = null) { request = it }

        client.walkingRoutes(Origin, Destination)

        assertNull(request!!.headers["X-Android-Cert"])
    }

    @Test
    fun readsEveryRoute() = runBlocking {
        val routes = clientReplying(HttpStatusCode.OK, TwoRoutes).walkingRoutes(Origin, Destination)

        assertEquals(2, routes.size)
        assertEquals(1100, routes[0].distanceMeters)
        assertEquals(843, routes[0].durationSeconds)
        assertEquals(
            listOf(RoutePoint(38.5, -120.2), RoutePoint(40.7, -120.95), RoutePoint(43.252, -126.453)),
            routes[0].path
        )
        assertEquals(660, routes[1].durationSeconds)
    }

    @Test
    fun skipsARouteWithNoPolyline() = runBlocking {
        val body = """{"routes":[{"distanceMeters":5,"duration":"9s"},
            {"distanceMeters":1100,"duration":"843s","polyline":{"encodedPolyline":"$ENCODED"}}]}"""

        val routes = clientReplying(HttpStatusCode.OK, body).walkingRoutes(Origin, Destination)

        assertEquals(1, routes.size)
        assertEquals(1100, routes[0].distanceMeters)
    }

    @Test
    fun anEmptyAnswerMeansNoRoute() {
        failureOf<RouteException.NoRoute>(clientReplying(HttpStatusCode.OK, "{}"))
    }

    @Test
    fun routesWithNothingUsableMeanNoRoute() {
        val body = """{"routes":[{"distanceMeters":5}]}"""

        failureOf<RouteException.NoRoute>(clientReplying(HttpStatusCode.OK, body))
    }

    @Test
    fun forbiddenMeansBadKey() {
        failureOf<RouteException.BadKey>(clientReplying(HttpStatusCode.Forbidden, """{"error":{}}"""))
    }

    @Test
    fun anInvalidKeyReportedAsBadRequestMeansBadKey() {
        val body = """{"error":{"code":400,"details":[{"reason":"API_KEY_INVALID"}]}}"""

        failureOf<RouteException.BadKey>(clientReplying(HttpStatusCode.BadRequest, body))
    }

    @Test
    fun otherBadRequestsAreAFailureWithTheStatus() {
        val error = failureOf<RouteException.Failed>(clientReplying(HttpStatusCode.BadRequest, """{"error":{}}"""))

        assertEquals(400, error.status)
    }

    @Test
    fun tooManyRequestsMeansQuotaExceeded() {
        failureOf<RouteException.QuotaExceeded>(clientReplying(HttpStatusCode.TooManyRequests))
    }

    @Test
    fun serverErrorsAreAFailureWithTheStatus() {
        val error = failureOf<RouteException.Failed>(clientReplying(HttpStatusCode.InternalServerError))

        assertEquals(500, error.status)
    }

    @Test
    fun aGarbledAnswerIsAFailure() {
        failureOf<RouteException.Failed>(clientReplying(HttpStatusCode.OK, "not json"))
    }

    @Test
    fun noConnectionIsANetworkError() {
        failureOf<RouteException.Network>(clientThrowing(IOException("connection reset")))
    }

    // What CIO really throws when the phone is offline: the DNS lookup fails, and it is not an IOException.
    @Test
    fun anUnresolvableHostIsANetworkError() {
        failureOf<RouteException.Network>(clientThrowing(UnresolvedAddressException()))
    }

    @Test
    fun asksForTheTurnByTurnSteps() = runBlocking {
        var request: HttpRequestData? = null
        val client = clientReplying(HttpStatusCode.OK, TwoRoutes) { request = it }

        client.walkingRoutes(Origin, Destination)

        val mask = request!!.headers["X-Goog-FieldMask"]!!
        assertTrue(mask.contains("routes.legs.steps.navigationInstruction"))
        assertTrue(mask.contains("routes.legs.steps.endLocation"))
    }

    @Test
    fun readsTheStepsOfARoute() = runBlocking {
        val body = """
            {"routes":[{"distanceMeters":900,"duration":"660s","polyline":{"encodedPolyline":"$ENCODED"},
              "legs":[{"steps":[
                {"endLocation":{"latLng":{"latitude":53.34,"longitude":-6.26}},
                 "navigationInstruction":{"maneuver":"DEPART","instructions":"Head north on Main St"}},
                {"endLocation":{"latLng":{"latitude":53.35,"longitude":-6.25}},
                 "navigationInstruction":{"maneuver":"TURN_SLIGHT_LEFT","instructions":"Slight left onto Side St"}},
                {"navigationInstruction":{"maneuver":"TURN_RIGHT"}}
              ]}]}]}
        """.trimIndent()

        val steps = clientReplying(HttpStatusCode.OK, body).walkingRoutes(Origin, Destination).single().steps

        // The third step has no end point, so it can't be placed on the route and is left out.
        assertEquals(2, steps.size)
        assertEquals(Maneuver.STRAIGHT, steps[0].maneuver)
        assertEquals("Head north on Main St", steps[0].instruction)
        assertEquals(RoutePoint(53.34, -6.26), steps[0].end)
        assertEquals(Maneuver.LEFT, steps[1].maneuver)
        assertEquals(RoutePoint(53.35, -6.25), steps[1].end)
    }

    @Test
    fun aRouteWithoutLegsHasNoSteps() = runBlocking {
        val routes = clientReplying(HttpStatusCode.OK, TwoRoutes).walkingRoutes(Origin, Destination)

        assertTrue(routes.all { it.steps.isEmpty() })
    }

    @Test
    fun maneuverNamesReduceToADirection() {
        assertEquals(Maneuver.LEFT, "TURN_SHARP_LEFT".toManeuver())
        assertEquals(Maneuver.LEFT, "KEEP_LEFT".toManeuver())
        assertEquals(Maneuver.RIGHT, "RAMP_RIGHT".toManeuver())
        assertEquals(Maneuver.U_TURN, "UTURN_LEFT".toManeuver())
        assertEquals(Maneuver.STRAIGHT, "STRAIGHT".toManeuver())
        assertEquals(Maneuver.STRAIGHT, null.toManeuver())
    }
}
