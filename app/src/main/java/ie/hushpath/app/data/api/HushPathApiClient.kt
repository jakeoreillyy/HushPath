package ie.hushpath.app.data.api

import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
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

class HushPathApiClient(private val baseUrl: String = "http://10.0.2.2:8080") {
    var authToken: String? = null
    var isGuest: Boolean = false

    companion object {
        val instance = HushPathApiClient()
    }

    private val client = HttpClient(CIO) {
        install(ContentNegotiation) {
            json(Json {
                ignoreUnknownKeys = true
                isLenient = true
            })
        }
    }

    suspend fun register(request: ClientAuthRequest): ClientApiResponse<ClientAuthResponse> {
        val response = runCatching {
            client.post("$baseUrl/auth/register") {
                contentType(ContentType.Application.Json)
                setBody(request)
            }.body<ClientApiResponse<ClientAuthResponse>>()
        }.getOrElse { ClientApiResponse(false, error = it.message) }

        if (response.success && response.data != null) {
            this.authToken = response.data.token
            this.isGuest = false
        }
        return response
    }

    suspend fun login(request: ClientAuthRequest): ClientApiResponse<ClientAuthResponse> {
        val response = runCatching {
            client.post("$baseUrl/auth/login") {
                contentType(ContentType.Application.Json)
                setBody(request)
            }.body<ClientApiResponse<ClientAuthResponse>>()
        }.getOrElse { ClientApiResponse(false, error = it.message) }

        if (response.success && response.data != null) {
            this.authToken = response.data.token
            this.isGuest = false
        }
        return response
    }

    suspend fun getFriends(): ClientApiResponse<List<ClientFriendDto>> {
        return runCatching {
            client.get("$baseUrl/friends") {
                authToken?.let { bearerAuth(it) }
            }.body<ClientApiResponse<List<ClientFriendDto>>>()
        }.getOrElse { ClientApiResponse(false, error = it.message) }
    }

    suspend fun sendFriendRequest(target: String): ClientApiResponse<Unit> {
        return runCatching {
            client.post("$baseUrl/friends/request") {
                contentType(ContentType.Application.Json)
                authToken?.let { bearerAuth(it) }
                setBody(ClientFriendRequestDto(target))
            }.body<ClientApiResponse<Unit>>()
        }.getOrElse { ClientApiResponse(false, error = it.message) }
    }

    suspend fun acceptFriendRequest(friendId: String): ClientApiResponse<Unit> {
        return runCatching {
            client.post("$baseUrl/friends/accept") {
                contentType(ContentType.Application.Json)
                authToken?.let { bearerAuth(it) }
                setBody(ClientAcceptFriendDto(friendId))
            }.body<ClientApiResponse<Unit>>()
        }.getOrElse { ClientApiResponse(false, error = it.message) }
    }

    suspend fun shareWalk(request: ClientShareWalkRequest): ClientApiResponse<Unit> {
        return runCatching {
            client.post("$baseUrl/walks/share") {
                contentType(ContentType.Application.Json)
                authToken?.let { bearerAuth(it) }
                setBody(request)
            }.body<ClientApiResponse<Unit>>()
        }.getOrElse { ClientApiResponse(false, error = it.message) }
    }

    suspend fun getWalkFeed(): ClientApiResponse<List<ClientSharedWalkDto>> {
        return runCatching {
            client.get("$baseUrl/walks/feed") {
                authToken?.let { bearerAuth(it) }
            }.body<ClientApiResponse<List<ClientSharedWalkDto>>>()
        }.getOrElse { ClientApiResponse(false, error = it.message) }
    }
}
