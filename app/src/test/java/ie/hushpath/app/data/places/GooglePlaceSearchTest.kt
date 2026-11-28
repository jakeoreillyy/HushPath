package ie.hushpath.app.data.places

import ie.hushpath.app.ui.plan.Place
import ie.hushpath.app.ui.plan.RoutePoint
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private val Near = RoutePoint(53.3331, -6.2489)

private const val Suggestions = """
    {"suggestions":[
      {"placePrediction":{"placeId":"abc123","text":{"text":"Trinity College Dublin, College Green, Dublin, Ireland"},
        "structuredFormat":{"mainText":{"text":"Trinity College Dublin"},"secondaryText":{"text":"College Green, Dublin"}}}},
      {"queryPrediction":{"text":{"text":"trinity college library"}}},
      {"placePrediction":{"placeId":"def456","text":{"text":"Trinity Street, Dublin"}}}
    ]}
"""

private const val Details = """{"location":{"latitude":53.3438,"longitude":-6.2546}}"""

class GooglePlaceSearchTest {

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")
    private val requests = mutableListOf<HttpRequestData>()
    private var tokens = 0

    // Answers autocomplete and details requests with the given replies, and records every request.
    private fun search(
        suggestions: Pair<HttpStatusCode, String> = HttpStatusCode.OK to Suggestions,
        details: Pair<HttpStatusCode, String> = HttpStatusCode.OK to Details,
        certSha1: String? = "AB12"
    ) = GooglePlaceSearch(
        apiKey = "test-key",
        appPackage = "ie.hushpath.app",
        appCertSha1 = certSha1,
        engine = MockEngine { request ->
            requests += request
            val (status, body) = if (request.url.encodedPath.endsWith(":autocomplete")) suggestions else details
            respond(body, status, jsonHeaders)
        },
        newSessionToken = { "token-${++tokens}" }
    )

    private inline fun <reified T : PlaceSearchException> failureOf(noinline block: suspend () -> Unit): T =
        assertThrows(T::class.java) { runBlocking { block() } }

    private fun bodyOf(request: HttpRequestData) = (request.body as TextContent).text

    @Test
    fun suggestSendsTheTypedTextWithTheKeyAndAppHeaders() = runBlocking {
        search().suggest("trinity", Near)

        val sent = requests.single()
        assertEquals(HttpMethod.Post, sent.method)
        assertEquals("https://places.googleapis.com/v1/places:autocomplete", sent.url.toString())
        assertEquals("test-key", sent.headers["X-Goog-Api-Key"])
        assertEquals("ie.hushpath.app", sent.headers["X-Android-Package"])
        assertEquals("AB12", sent.headers["X-Android-Cert"])

        val body = bodyOf(sent)
        assertTrue(body.contains("\"input\":\"trinity\""))
        assertTrue(body.contains("\"includedRegionCodes\":[\"ie\"]"))
        assertTrue(body.contains("\"sessionToken\":\"token-1\""))
        assertTrue(body.contains("\"latitude\":53.3331"))
        assertTrue(body.contains("\"radius\":20000.0"))
    }

    @Test
    fun suggestWithoutALocationHasNoBias() = runBlocking {
        search().suggest("trinity", near = null)

        assertFalse(bodyOf(requests.single()).contains("locationBias"))
    }

    @Test
    fun theCertHeaderIsLeftOutWhenItCouldNotBeRead() = runBlocking {
        search(certSha1 = null).suggest("trinity", Near)

        assertNull(requests.single().headers["X-Android-Cert"])
    }

    @Test
    fun readsTheSuggestionsAndSkipsQuerySuggestions() = runBlocking {
        val suggestions = search().suggest("trinity", Near)

        assertEquals(
            listOf(
                PlaceSuggestion("abc123", "Trinity College Dublin", "College Green, Dublin"),
                PlaceSuggestion("def456", "Trinity Street, Dublin", null)
            ),
            suggestions
        )
    }

    @Test
    fun nothingTypedMakesNoRequest() = runBlocking {
        assertTrue(search().suggest("   ", Near).isEmpty())

        assertTrue(requests.isEmpty())
    }

    @Test
    fun noMatchesGivesAnEmptyList() = runBlocking {
        val none = search(suggestions = HttpStatusCode.OK to "{}").suggest("zzzz", Near)

        assertTrue(none.isEmpty())
    }

    @Test
    fun resolveFindsTheLocationAndKeepsTheNameThePickedSuggestionHad() = runBlocking {
        val place = search().resolve(PlaceSuggestion("abc123", "Trinity College Dublin"))

        assertEquals(Place("Trinity College Dublin", RoutePoint(53.3438, -6.2546)), place)
        val sent = requests.single()
        assertEquals(HttpMethod.Get, sent.method)
        assertEquals("https://places.googleapis.com/v1/places/abc123", sent.url.toString().substringBefore("?"))
        assertEquals("location", sent.headers["X-Goog-FieldMask"])
        assertEquals("test-key", sent.headers["X-Goog-Api-Key"])
    }

    @Test
    fun typingAndPickingShareOneSessionThenTheNextSearchStartsANewOne() = runBlocking {
        val search = search()

        search.suggest("tri", Near)
        search.suggest("trin", Near)
        search.resolve(PlaceSuggestion("abc123", "Trinity College Dublin"))
        search.suggest("phoe", Near)

        assertTrue(bodyOf(requests[0]).contains("\"sessionToken\":\"token-1\""))
        assertTrue(bodyOf(requests[1]).contains("\"sessionToken\":\"token-1\""))
        assertEquals("token-1", requests[2].url.parameters["sessionToken"])
        assertTrue(bodyOf(requests[3]).contains("\"sessionToken\":\"token-2\""))
    }

    @Test
    fun aFailedPickStillEndsTheSession() = runBlocking {
        val search = search(details = HttpStatusCode.NotFound to """{"error":{}}""")

        search.suggest("tri", Near)
        failureOf<PlaceSearchException.NotFound> { search.resolve(PlaceSuggestion("gone", "Gone")) }
        search.suggest("phoe", Near)

        assertTrue(bodyOf(requests[2]).contains("\"sessionToken\":\"token-2\""))
    }

    @Test
    fun aPlaceWithNoLocationIsNotFound() {
        val search = search(details = HttpStatusCode.OK to "{}")

        failureOf<PlaceSearchException.NotFound> { search.resolve(PlaceSuggestion("abc123", "Trinity")) }
    }

    @Test
    fun anUnknownPlaceIsNotFound() {
        val search = search(details = HttpStatusCode.NotFound to """{"error":{}}""")

        failureOf<PlaceSearchException.NotFound> { search.resolve(PlaceSuggestion("gone", "Gone")) }
    }

    @Test
    fun forbiddenMeansBadKey() {
        val search = search(suggestions = HttpStatusCode.Forbidden to """{"error":{}}""")

        failureOf<PlaceSearchException.BadKey> { search.suggest("trinity", Near) }
    }

    @Test
    fun anInvalidKeyReportedAsBadRequestMeansBadKey() {
        val body = """{"error":{"code":400,"details":[{"reason":"API_KEY_INVALID"}]}}"""
        val search = search(suggestions = HttpStatusCode.BadRequest to body)

        failureOf<PlaceSearchException.BadKey> { search.suggest("trinity", Near) }
    }

    @Test
    fun otherBadRequestsAreAFailureWithTheStatus() {
        val search = search(suggestions = HttpStatusCode.BadRequest to """{"error":{}}""")

        assertEquals(400, failureOf<PlaceSearchException.Failed> { search.suggest("trinity", Near) }.status)
    }

    @Test
    fun tooManyRequestsMeansQuotaExceeded() {
        val search = search(suggestions = HttpStatusCode.TooManyRequests to "")

        failureOf<PlaceSearchException.QuotaExceeded> { search.suggest("trinity", Near) }
    }

    @Test
    fun serverErrorsAreAFailureWithTheStatus() {
        val search = search(suggestions = HttpStatusCode.InternalServerError to "")

        assertEquals(500, failureOf<PlaceSearchException.Failed> { search.suggest("trinity", Near) }.status)
    }

    @Test
    fun aGarbledAnswerIsAFailure() {
        val search = search(suggestions = HttpStatusCode.OK to "not json")

        failureOf<PlaceSearchException.Failed> { search.suggest("trinity", Near) }
    }

    @Test
    fun noConnectionIsANetworkError() {
        val search = GooglePlaceSearch(
            apiKey = "test-key",
            appPackage = "ie.hushpath.app",
            appCertSha1 = null,
            engine = MockEngine { throw IOException("offline") }
        )

        failureOf<PlaceSearchException.Network> { search.suggest("trinity", Near) }
    }
}
