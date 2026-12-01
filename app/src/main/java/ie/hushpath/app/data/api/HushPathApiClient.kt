package ie.hushpath.app.data.api

import ie.hushpath.app.BuildConfig
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ClientUserDto(val id: String, val username: String, val email: String, val isGuest: Boolean = false)

@Serializable
data class ClientAuthRequest(val email: String, val password: String, val username: String? = null)

@Serializable
data class ClientAuthResponse(val token: String, val user: ClientUserDto)

@Serializable
data class ClientFriendRequestDto(val targetEmailOrUsername: String)

@Serializable
data class ClientAcceptFriendDto(val friendId: String)

@Serializable
data class ClientFriendDto(val id: String, val username: String, val email: String, val status: String, val outgoing: Boolean = false)

@Serializable
data class ClientShareWalkRequest(
    val destination: String,
    val distanceKm: Float,
    val durationMinutes: Int,
    val sensoryTags: String
)

@Serializable
data class ClientSharedWalkDto(
    val id: Long,
    val senderId: String,
    val senderName: String,
    val destination: String,
    val distanceKm: Float,
    val durationMinutes: Int,
    val sensoryTags: String,
    val timestamp: Long
)

@Serializable
data class ClientUserPreferencesDto(
    val avoidSteps: Boolean = false,
    val litStreets: Boolean = false,
    val preferParks: Boolean = false,
    val avoidBusy: Boolean = false,
    val defaultDetour: Float = 1.5f
)

@Serializable
data class ClientPoint(val lat: Double, val lng: Double)

@Serializable
data class ClientCandidateRoute(val id: String, val path: List<ClientPoint>, val distanceMeters: Double, val durationSeconds: Double)

@Serializable
data class ClientRouteCompareRequest(
    val candidates: List<ClientCandidateRoute>,
    // With these the server also works out walking routes of its own and scores them with the candidates.
    val origin: ClientPoint,
    val destination: ClientPoint,
    val detourCap: Float,
    val onlyLit: Boolean,
    val avoidSteps: Boolean,
    val preferParks: Boolean,
    val avoidBusy: Boolean
)

@Serializable
data class ClientScoredRoute(
    val id: String,
    val distanceMeters: Double,
    val durationSeconds: Double,
    /** Null when no data covers the route. */
    val quietScore: Int? = null,
    val shortScore: Int,
    val confidence: Int,
    val extraMinutes: Int,
    val isShortest: Boolean,
    val isRecommended: Boolean,
    /** Only for routes the server worked out itself (id starting "own-"): the app has the paths of Google's. */
    val path: List<ClientPoint>? = null
)

// `notice` stays a string so a value this app doesn't know yet doesn't make the whole reply unreadable.
@Serializable
data class ClientRouteComparison(val routes: List<ClientScoredRoute>, val notice: String? = null)

@Serializable
// `code` is a stable identifier for a failure (see ApiErrors.kt), `error` is the server's English text.
data class ClientApiResponse<T>(
    val success: Boolean,
    val data: T? = null,
    val error: String? = null,
    val code: String? = null
)

// The server address comes from BuildConfig: http://localhost:8080 by default (needs `adb reverse tcp:8080 tcp:8080`),
// or API_BASE_URL in local.properties for a hosted server.
// Tests pass a mock engine instead of the real network one.
class HushPathApiClient(
    val baseUrl: String = BuildConfig.API_BASE_URL,
    engine: HttpClientEngine = CIO.create {
        requestTimeout = 10_000
        endpoint {
            connectTimeout = 5_000
            socketTimeout = 10_000
        }
    }
) {
    var authToken: String? = null
    var currentUser: ClientUserDto? = null
    var isGuest: Boolean = false

    // Owner of locally stored data: the signed-in user's id, or a shared bucket for guests.
    val localUserId: String
        get() = currentUser?.id ?: GUEST_USER_ID

    companion object {
        const val GUEST_USER_ID = "local_user"
        val instance = HushPathApiClient()
    }

    // Drops any token from an earlier login in this process, so a guest can't use signed-in features.
    fun continueAsGuest() {
        authToken = null
        currentUser = null
        isGuest = true
        ie.hushpath.app.data.session.SessionStore.clear()
    }

    private val client = HttpClient(engine) {
        expectSuccess = false
        install(ContentNegotiation) {
            json(Json {
                ignoreUnknownKeys = true
                isLenient = true
            })
        }
    }

    // `authenticated` is false for login and register, whose 401 means wrong credentials, not an expired session.
    private suspend inline fun <reified T> safeRequest(
        authenticated: Boolean = true,
        crossinline call: suspend () -> HttpResponse
    ): ClientApiResponse<T> {
        val sentToken = authToken
        // One request to the configured address. Retrying other addresses could send a register or share twice.
        return try {
            val response = call()
            if (authenticated && response.status == HttpStatusCode.Unauthorized) {
                if (authToken == sentToken) authToken = null
                return ClientApiResponse(false, code = SESSION_EXPIRED)
            }
            runCatching { response.body<ClientApiResponse<T>>() }.getOrNull() ?: ClientApiResponse(false)
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive() // let real cancellation through; a timeout is just a failed request
            android.util.Log.e("HushPathApi", "Request failed for $baseUrl", e)
            ClientApiResponse(false)
        }
    }

    suspend fun register(request: ClientAuthRequest): ClientApiResponse<ClientAuthResponse> {
        val response = safeRequest<ClientAuthResponse>(authenticated = false) {
            client.post("$baseUrl/auth/register") {
                contentType(ContentType.Application.Json)
                setBody(request)
            }
        }

        if (response.success && response.data != null) {
            this.authToken = response.data.token
            this.currentUser = response.data.user
            this.isGuest = false
            ie.hushpath.app.data.session.SessionStore.setUserId(response.data.user.id)
        }
        return response
    }

    suspend fun login(request: ClientAuthRequest): ClientApiResponse<ClientAuthResponse> {
        val response = safeRequest<ClientAuthResponse>(authenticated = false) {
            client.post("$baseUrl/auth/login") {
                contentType(ContentType.Application.Json)
                setBody(request)
            }
        }

        if (response.success && response.data != null) {
            this.authToken = response.data.token
            this.currentUser = response.data.user
            this.isGuest = false
            ie.hushpath.app.data.session.SessionStore.setUserId(response.data.user.id)
        }
        return response
    }

    suspend fun getUserPreferences(): ClientApiResponse<ClientUserPreferencesDto> {
        return safeRequest {
            client.get("$baseUrl/user/preferences") {
                authToken?.let { bearerAuth(it) }
            }
        }
    }

    suspend fun saveUserPreferences(preferences: ClientUserPreferencesDto): ClientApiResponse<ClientUserPreferencesDto> {
        return safeRequest {
            client.put("$baseUrl/user/preferences") {
                contentType(ContentType.Application.Json)
                authToken?.let { bearerAuth(it) }
                setBody(preferences)
            }
        }
    }

    // Needs no login, so guests get scores too. A 503 comes back as code SCORING_DATA_UNAVAILABLE.
    suspend fun compareRoutes(request: ClientRouteCompareRequest): ClientApiResponse<ClientRouteComparison> {
        return safeRequest(authenticated = false) {
            client.post("$baseUrl/routes/compare") {
                contentType(ContentType.Application.Json)
                setBody(request)
            }
        }
    }

    suspend fun getFriends(): ClientApiResponse<List<ClientFriendDto>> {
        return safeRequest {
            client.get("$baseUrl/friends") {
                authToken?.let { bearerAuth(it) }
            }
        }
    }

    // The server replies with a text message in `data`, so these are typed String (Unit can't decode a JSON string).
    suspend fun sendFriendRequest(target: String): ClientApiResponse<String> {
        return safeRequest {
            client.post("$baseUrl/friends/request") {
                contentType(ContentType.Application.Json)
                authToken?.let { bearerAuth(it) }
                setBody(ClientFriendRequestDto(target))
            }
        }
    }

    suspend fun acceptFriendRequest(friendId: String): ClientApiResponse<String> {
        return safeRequest {
            client.post("$baseUrl/friends/accept") {
                contentType(ContentType.Application.Json)
                authToken?.let { bearerAuth(it) }
                setBody(ClientAcceptFriendDto(friendId))
            }
        }
    }

    // Rejects an incoming request, or removes a friend: the server drops the pair's row either way.
    suspend fun removeFriend(friendId: String): ClientApiResponse<String> {
        return safeRequest {
            client.delete("$baseUrl/friends/${friendId.encodeURLPathPart()}") {
                authToken?.let { bearerAuth(it) }
            }
        }
    }

    // Deletes one of the user's own walks, for them and for every friend who could see it.
    suspend fun deleteWalk(walkId: Long): ClientApiResponse<String> {
        return safeRequest {
            client.delete("$baseUrl/walks/$walkId") {
                authToken?.let { bearerAuth(it) }
            }
        }
    }

    // Hides a friend's walk from the user's own feed only.
    suspend fun rejectWalk(walkId: Long): ClientApiResponse<String> {
        return safeRequest {
            client.post("$baseUrl/walks/$walkId/reject") {
                authToken?.let { bearerAuth(it) }
            }
        }
    }

    suspend fun shareWalk(request: ClientShareWalkRequest): ClientApiResponse<String> {
        return safeRequest {
            client.post("$baseUrl/walks/share") {
                contentType(ContentType.Application.Json)
                authToken?.let { bearerAuth(it) }
                setBody(request)
            }
        }
    }

    suspend fun getWalkFeed(): ClientApiResponse<List<ClientSharedWalkDto>> {
        return safeRequest {
            client.get("$baseUrl/walks/feed") {
                authToken?.let { bearerAuth(it) }
            }
        }
    }
}
