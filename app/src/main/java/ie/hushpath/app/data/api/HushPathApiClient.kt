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
// `code` is a stable identifier for a failure (see ApiErrors.kt), `error` is the server's English text.
data class ClientApiResponse<T>(
    val success: Boolean,
    val data: T? = null,
    val error: String? = null,
    val code: String? = null
)

// The server address comes from BuildConfig (set API_BASE_URL in local.properties to use a physical device).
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
        crossinline call: suspend (String) -> HttpResponse
    ): ClientApiResponse<T> {
        val sentToken = authToken
        val urlsToTry = mutableListOf(baseUrl)
        if (baseUrl.contains("10.0.2.2")) {
            urlsToTry.add(baseUrl.replace("10.0.2.2", "127.0.0.1"))
            urlsToTry.add(baseUrl.replace("10.0.2.2", "localhost"))
        } else if (baseUrl.contains("127.0.0.1")) {
            urlsToTry.add(baseUrl.replace("127.0.0.1", "10.0.2.2"))
            urlsToTry.add(baseUrl.replace("127.0.0.1", "localhost"))
        }

        var lastResult: ClientApiResponse<T>? = null
        for (url in urlsToTry.distinct()) {
            try {
                val response = call(url)
                if (authenticated && response.status == HttpStatusCode.Unauthorized) {
                    if (authToken == sentToken) authToken = null
                    return ClientApiResponse(false, code = SESSION_EXPIRED)
                }
                val body = runCatching { response.body<ClientApiResponse<T>>() }.getOrNull()
                if (body != null) {
                    return body
                }
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive() // let real cancellation through; a timeout is just a failed request
                android.util.Log.e("HushPathApi", "Request failed for $url", e)
                lastResult = ClientApiResponse(false)
            }
        }
        return lastResult ?: ClientApiResponse(false)
    }

    suspend fun register(request: ClientAuthRequest): ClientApiResponse<ClientAuthResponse> {
        val response = safeRequest<ClientAuthResponse>(authenticated = false) { url ->
            client.post("$url/auth/register") {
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
        val response = safeRequest<ClientAuthResponse>(authenticated = false) { url ->
            client.post("$url/auth/login") {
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
        return safeRequest { url ->
            client.get("$url/user/preferences") {
                authToken?.let { bearerAuth(it) }
            }
        }
    }

    suspend fun saveUserPreferences(preferences: ClientUserPreferencesDto): ClientApiResponse<ClientUserPreferencesDto> {
        return safeRequest { url ->
            client.put("$url/user/preferences") {
                contentType(ContentType.Application.Json)
                authToken?.let { bearerAuth(it) }
                setBody(preferences)
            }
        }
    }

    suspend fun getFriends(): ClientApiResponse<List<ClientFriendDto>> {
        return safeRequest { url ->
            client.get("$url/friends") {
                authToken?.let { bearerAuth(it) }
            }
        }
    }

    // The server replies with a text message in `data`, so these are typed String (Unit can't decode a JSON string).
    suspend fun sendFriendRequest(target: String): ClientApiResponse<String> {
        return safeRequest { url ->
            client.post("$url/friends/request") {
                contentType(ContentType.Application.Json)
                authToken?.let { bearerAuth(it) }
                setBody(ClientFriendRequestDto(target))
            }
        }
    }

    suspend fun acceptFriendRequest(friendId: String): ClientApiResponse<String> {
        return safeRequest { url ->
            client.post("$url/friends/accept") {
                contentType(ContentType.Application.Json)
                authToken?.let { bearerAuth(it) }
                setBody(ClientAcceptFriendDto(friendId))
            }
        }
    }

    suspend fun shareWalk(request: ClientShareWalkRequest): ClientApiResponse<String> {
        return safeRequest { url ->
            client.post("$url/walks/share") {
                contentType(ContentType.Application.Json)
                authToken?.let { bearerAuth(it) }
                setBody(request)
            }
        }
    }

    suspend fun getWalkFeed(): ClientApiResponse<List<ClientSharedWalkDto>> {
        return safeRequest { url ->
            client.get("$url/walks/feed") {
                authToken?.let { bearerAuth(it) }
            }
        }
    }
}
