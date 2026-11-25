package ie.hushpath.app.data.api

import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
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
data class ClientFriendDto(val id: String, val username: String, val email: String, val status: String)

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
data class ClientApiResponse<T>(val success: Boolean, val data: T? = null, val error: String? = null)

class HushPathApiClient(var baseUrl: String = "http://10.0.2.2:8080") {
    var authToken: String? = null
    var isGuest: Boolean = false

    companion object {
        val instance = HushPathApiClient()
    }

    private val client = HttpClient(CIO) {
        engine {
            requestTimeout = 10_000
            endpoint {
                connectTimeout = 5_000
                socketTimeout = 10_000
            }
        }
        install(ContentNegotiation) {
            json(Json {
                ignoreUnknownKeys = true
                isLenient = true
            })
        }
    }

    private suspend inline fun <reified T> safeRequest(
        crossinline call: suspend (String) -> ClientApiResponse<T>
    ): ClientApiResponse<T> {
        val urlsToTry = mutableListOf(baseUrl)
        if (baseUrl.contains("10.0.2.2")) {
            urlsToTry.add(baseUrl.replace("10.0.2.2", "127.0.0.1"))
            urlsToTry.add(baseUrl.replace("10.0.2.2", "localhost"))
        } else if (baseUrl.contains("127.0.0.1")) {
            urlsToTry.add(baseUrl.replace("127.0.0.1", "10.0.2.2"))
            urlsToTry.add(baseUrl.replace("127.0.0.1", "localhost"))
        }

        // Only a host that can't be reached falls through to the next one. Once the server answers,
        // its reply (including a refusal such as "User not found") is the result.
        for (url in urlsToTry.distinct()) {
            val response = try {
                call(url)
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive() // let real cancellation through; a timeout is just a failed try
                continue
            }
            this.baseUrl = url
            return response
        }
        // No server reply: error stays null so each screen shows its own translated message, not exception text.
        return ClientApiResponse(false)
    }

    suspend fun register(request: ClientAuthRequest): ClientApiResponse<ClientAuthResponse> {
        val response = safeRequest<ClientAuthResponse> { url ->
            client.post("$url/auth/register") {
                contentType(ContentType.Application.Json)
                setBody(request)
            }.body()
        }

        if (response.success && response.data != null) {
            this.authToken = response.data.token
            this.isGuest = false
        }
        return response
    }

    suspend fun login(request: ClientAuthRequest): ClientApiResponse<ClientAuthResponse> {
        val response = safeRequest<ClientAuthResponse> { url ->
            client.post("$url/auth/login") {
                contentType(ContentType.Application.Json)
                setBody(request)
            }.body()
        }

        if (response.success && response.data != null) {
            this.authToken = response.data.token
            this.isGuest = false
        }
        return response
    }

    suspend fun getFriends(): ClientApiResponse<List<ClientFriendDto>> {
        return safeRequest { url ->
            client.get("$url/friends") {
                authToken?.let { bearerAuth(it) }
            }.body()
        }
    }

    // The server replies with a text message in `data`, so these are typed String (Unit can't decode a JSON string).
    suspend fun sendFriendRequest(target: String): ClientApiResponse<String> {
        return safeRequest { url ->
            client.post("$url/friends/request") {
                contentType(ContentType.Application.Json)
                authToken?.let { bearerAuth(it) }
                setBody(ClientFriendRequestDto(target))
            }.body()
        }
    }

    suspend fun acceptFriendRequest(friendId: String): ClientApiResponse<String> {
        return safeRequest { url ->
            client.post("$url/friends/accept") {
                contentType(ContentType.Application.Json)
                authToken?.let { bearerAuth(it) }
                setBody(ClientAcceptFriendDto(friendId))
            }.body()
        }
    }

    suspend fun shareWalk(request: ClientShareWalkRequest): ClientApiResponse<String> {
        return safeRequest { url ->
            client.post("$url/walks/share") {
                contentType(ContentType.Application.Json)
                authToken?.let { bearerAuth(it) }
                setBody(request)
            }.body()
        }
    }

    suspend fun getWalkFeed(): ClientApiResponse<List<ClientSharedWalkDto>> {
        return safeRequest { url ->
            client.get("$url/walks/feed") {
                authToken?.let { bearerAuth(it) }
            }.body()
        }
    }
}
