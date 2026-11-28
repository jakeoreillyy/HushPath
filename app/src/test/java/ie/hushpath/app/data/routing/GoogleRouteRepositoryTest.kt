package ie.hushpath.app.data.routing

import ie.hushpath.app.ui.plan.RoutePoint
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

private val From = RoutePoint(53.3331, -6.2489)
private val To = RoutePoint(53.3438, -6.2546)

// A quick route and a longer one. The quick one bends by 44°, under the 45° that counts as a turn,
// so neither has a turn and the quick one is both the shortest and the quiet route.
private val Replies = """
    {"routes":[
      {"distanceMeters":900,"duration":"660s","polyline":{"encodedPolyline":"_p~iF~ps|U_ulLnnqC_mqNvxq`@"}},
      {"distanceMeters":1100,"duration":"843s","polyline":{"encodedPolyline":"_p~iF~ps|U_ulLnnqC"}}
    ]}
""".trimIndent()

class GoogleRouteRepositoryTest {

    private var requests = 0
    private var clock = 0L

    private fun repository() = GoogleRouteRepository(
        client = GoogleRoutesClient(
            apiKey = "test-key",
            appPackage = "ie.hushpath.app",
            appCertSha1 = null,
            engine = MockEngine {
                requests++
                respond(Replies, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        ),
        now = { clock }
    )

    @Test
    fun comparesTheRoutesGoogleReturns() = runBlocking {
        val comparison = repository().compare(From, To, detour = 1.5f, sensoryOptions = emptySet())

        assertEquals(0.9f, comparison.shortest.distanceKm)
        assertEquals(11, comparison.shortest.minutes)
        assertEquals(comparison.shortest, comparison.quiet)
    }

    @Test
    fun changingTheDetourReusesTheRoutesAlreadyFetched() = runBlocking {
        val repository = repository()

        repository.compare(From, To, detour = 1.0f, sensoryOptions = emptySet())
        repository.compare(From, To, detour = 1.8f, sensoryOptions = emptySet())

        assertEquals(1, requests)
    }

    @Test
    fun aDifferentTripFetchesAgain() = runBlocking {
        val repository = repository()

        repository.compare(From, To, detour = 1.5f, sensoryOptions = emptySet())
        repository.compare(From, RoutePoint(53.35, -6.26), detour = 1.5f, sensoryOptions = emptySet())

        assertEquals(2, requests)
    }

    @Test
    fun oldRoutesAreFetchedAgain() = runBlocking {
        val repository = repository()

        repository.compare(From, To, detour = 1.5f, sensoryOptions = emptySet())
        clock = 6 * 60_000L
        repository.compare(From, To, detour = 1.5f, sensoryOptions = emptySet())

        assertEquals(2, requests)
    }
}
