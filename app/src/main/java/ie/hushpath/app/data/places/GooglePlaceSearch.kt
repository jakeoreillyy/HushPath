package ie.hushpath.app.data.places

import android.content.Context
import ie.hushpath.app.BuildConfig
import ie.hushpath.app.core.Place
import ie.hushpath.app.core.RoutePoint
import ie.hushpath.app.core.SavedPlace
import ie.hushpath.app.data.appCertSha1
import ie.hushpath.app.data.hasMapsKey
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.cio.CIO
import io.ktor.client.engine.cio.endpoint
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.serialization.ContentConvertException
import io.ktor.serialization.kotlinx.json.json
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private const val AUTOCOMPLETE_URL = "https://places.googleapis.com/v1/places:autocomplete"
private const val PLACE_URL = "https://places.googleapis.com/v1/places"

// The app is for walking around Ireland, so suggestions come from there, nearest to the user first.
private const val REGION = "ie"
private const val BIAS_RADIUS_METERS = 20_000.0

// A place's location is all that is needed: the name comes from the suggestion the user picked.
private const val DETAILS_FIELD_MASK = "location"

/**
 * Address suggestions from the Google Places API (New). Suggestions and the lookup of the one picked
 * share a session token, which Google bills as one search instead of one request per keystroke.
 * A key restricted to this Android app is only accepted with [appPackage] and [appCertSha1] sent along.
 * Tests pass a mock engine instead of the real network one.
 */
class GooglePlaceSearch(
    private val apiKey: String,
    private val appPackage: String,
    private val appCertSha1: String?,
    engine: HttpClientEngine = CIO.create {
        requestTimeout = 10_000
        endpoint {
            connectTimeout = 5_000
            socketTimeout = 10_000
        }
    },
    private val newSessionToken: () -> String = { UUID.randomUUID().toString() }
) : PlaceSearch {

    private val client = HttpClient(engine) {
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
    }

    // Lasts from the first suggestion typed until a place is picked.
    @Volatile
    private var sessionToken: String? = null

    override suspend fun suggest(query: String, near: RoutePoint?): List<PlaceSuggestion> {
        val text = query.trim()
        if (text.isEmpty()) return emptyList()

        val token = sessionToken ?: newSessionToken().also { sessionToken = it }
        val response = send {
            client.post(AUTOCOMPLETE_URL) {
                addKeyHeaders()
                contentType(ContentType.Application.Json)
                setBody(
                    AutocompleteRequest(
                        input = text,
                        sessionToken = token,
                        includedRegionCodes = listOf(REGION),
                        locationBias = near?.let {
                            LocationBias(Circle(LatLng(it.lat, it.lng), BIAS_RADIUS_METERS))
                        }
                    )
                )
            }
        }
        return decode<AutocompleteResponse>(response).suggestions.mapNotNull { it.placePrediction?.toSuggestion() }
    }

    override suspend fun resolve(suggestion: PlaceSuggestion): Place {
        // Google ends the session once it gets a details request, even one that fails, so the next
        // thing typed is a new search.
        val token = sessionToken.also { sessionToken = null }
        val response = send {
            client.get("$PLACE_URL/${suggestion.id.encodeURLPathPart()}") {
                addKeyHeaders()
                header("X-Goog-FieldMask", DETAILS_FIELD_MASK)
                token?.let { parameter("sessionToken", it) }
            }
        }
        val location = decode<PlaceDto>(response).location ?: throw PlaceSearchException.NotFound()
        return Place(suggestion.title, RoutePoint(location.latitude, location.longitude))
    }

    private fun HttpRequestBuilder.addKeyHeaders() {
        header("X-Goog-Api-Key", apiKey)
        header("X-Android-Package", appPackage)
        appCertSha1?.let { header("X-Android-Cert", it) }
    }

    private suspend fun send(request: suspend () -> HttpResponse): HttpResponse {
        val response = try {
            request()
        } catch (e: Exception) {
            // Not only IOException: offline, CIO fails the DNS lookup with UnresolvedAddressException.
            currentCoroutineContext().ensureActive() // let real cancellation through
            throw PlaceSearchException.Network(e)
        }

        when (response.status) {
            HttpStatusCode.OK -> Unit
            HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden -> throw PlaceSearchException.BadKey()
            // Google reports a wrong key as a 400 rather than a 401.
            HttpStatusCode.BadRequest if "API_KEY_INVALID" in response.bodyAsText() ->
                throw PlaceSearchException.BadKey()
            HttpStatusCode.TooManyRequests -> throw PlaceSearchException.QuotaExceeded()
            HttpStatusCode.NotFound -> throw PlaceSearchException.NotFound()
            else -> throw PlaceSearchException.Failed(response.status.value)
        }
        return response
    }

    // Ktor wraps every decoding error, including malformed JSON, in a ContentConvertException.
    private suspend inline fun <reified T> decode(response: HttpResponse): T = try {
        response.body<T>()
    } catch (e: ContentConvertException) {
        throw PlaceSearchException.Failed(response.status.value, e)
    }

    private fun PredictionDto.toSuggestion(): PlaceSuggestion? {
        val title = structuredFormat?.mainText?.text ?: text?.text ?: return null
        return PlaceSuggestion(id = placeId, title = title, subtitle = structuredFormat?.secondaryText?.text)
    }
}

private var sharedSearch: PlaceSearch? = null
private val sharedSearchLock = Any()

/**
 * Google Places search when the app has a Maps key, otherwise a search of the saved places. One for the
 * whole app, so its HTTP client (never closed) is made once rather than per activity.
 */
fun sharedPlaceSearch(context: Context, savedPlacesProvider: () -> List<Place> = { emptyList() }): PlaceSearch = synchronized(sharedSearchLock) {
    sharedSearch ?: run {
        val app = context.applicationContext
        if (hasMapsKey) {
            GooglePlaceSearch(BuildConfig.MAPS_API_KEY, app.packageName, appCertSha1(app))
        } else {
            MockPlaceSearch(savedPlacesProvider)
        }
    }.also { sharedSearch = it }
}

@Serializable
private data class AutocompleteRequest(
    val input: String,
    val sessionToken: String,
    val includedRegionCodes: List<String>,
    val locationBias: LocationBias? = null
)

@Serializable
private data class LocationBias(val circle: Circle)

@Serializable
private data class Circle(val center: LatLng, val radius: Double)

@Serializable
private data class LatLng(val latitude: Double, val longitude: Double)

@Serializable
private data class AutocompleteResponse(val suggestions: List<SuggestionDto> = emptyList())

// Query suggestions have no placePrediction and no place to go to. Google only sends them when asked
// with includeQueryPredictions, which this app doesn't, but they are skipped in case that changes.
@Serializable
private data class SuggestionDto(val placePrediction: PredictionDto? = null)

@Serializable
private data class PredictionDto(
    val placeId: String,
    val text: TextDto? = null,
    val structuredFormat: StructuredFormatDto? = null
)

@Serializable
private data class StructuredFormatDto(val mainText: TextDto? = null, val secondaryText: TextDto? = null)

@Serializable
private data class TextDto(val text: String? = null)

@Serializable
private data class PlaceDto(val location: LatLng? = null)
