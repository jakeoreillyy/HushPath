package ie.hushpath.backend.models

import kotlinx.serialization.Serializable

@Serializable
data class UserDto(
    val id: String,
    val username: String,
    val email: String,
    val isGuest: Boolean = false
)

@Serializable
data class AuthRequest(
    val email: String,
    val password: String,
    val username: String? = null
)

@Serializable
data class AuthResponse(
    val token: String,
    val user: UserDto
)

@Serializable
data class FriendRequestDto(
    val targetEmailOrUsername: String
)

@Serializable
data class AcceptFriendDto(
    val friendId: String
)

@Serializable
data class FriendDto(
    val id: String,
    val username: String,
    val email: String, // blank on a request the current user sent until it is ACCEPTED
    val status: String, // PENDING, ACCEPTED
    val outgoing: Boolean // true when the current user sent the request
)

@Serializable
data class ShareWalkRequest(
    val destination: String,
    val distanceKm: Float,
    val durationMinutes: Int,
    val sensoryTags: String
)

@Serializable
data class SharedWalkDto(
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
data class UserPreferencesDto(
    val avoidSteps: Boolean = false,
    val litStreets: Boolean = false,
    val preferParks: Boolean = false,
    val avoidBusy: Boolean = false,
    val defaultDetour: Float = 1.5f
)

@Serializable
data class ApiResponse<T>(
    val success: Boolean,
    val data: T? = null,
    val error: String? = null,
    // Stable identifier for a failure so clients can show their own translated message instead of `error`.
    val code: String? = null
)
