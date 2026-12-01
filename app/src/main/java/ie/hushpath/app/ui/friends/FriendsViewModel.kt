package ie.hushpath.app.ui.friends

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ie.hushpath.app.data.api.ClientApiResponse
import ie.hushpath.app.data.api.ClientFriendDto
import ie.hushpath.app.data.api.HushPathApiClient
import ie.hushpath.app.data.api.SESSION_EXPIRED
import ie.hushpath.app.data.api.errorMessageRes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface FriendsUiState {
    data object Guest : FriendsUiState
    // The login expired, so the user has to log in again before anything loads.
    data object SessionExpired : FriendsUiState
    data object Loading : FriendsUiState
    data object Empty : FriendsUiState
    data class Success(
        val acceptedFriends: List<ClientFriendDto>,
        val pendingRequests: List<ClientFriendDto>
    ) : FriendsUiState
    data object Error : FriendsUiState
}

// One-off result of adding or accepting a friend, shown to the user once.
sealed interface FriendsMessage {
    data object RequestSent : FriendsMessage
    data object RequestAccepted : FriendsMessage
    // A request was rejected, or a friend removed.
    data object FriendRemoved : FriendsMessage
    // messageRes is the translated explanation for the server's failure code, or null to show a generic message.
    data class Failed(@param:StringRes val messageRes: Int?) : FriendsMessage
}

internal fun friendsStateFrom(response: ClientApiResponse<List<ClientFriendDto>>): FriendsUiState {
    if (response.code == SESSION_EXPIRED) return FriendsUiState.SessionExpired
    val friends = response.data
    if (!response.success || friends == null) return FriendsUiState.Error

    val accepted = friends.filter { it.status == "ACCEPTED" }
    val pending = friends.filter { it.status == "PENDING" }
    return if (accepted.isEmpty() && pending.isEmpty()) FriendsUiState.Empty else FriendsUiState.Success(accepted, pending)
}

internal fun friendsMessageFrom(response: ClientApiResponse<String>, onSuccess: FriendsMessage): FriendsMessage =
    if (response.success) onSuccess else FriendsMessage.Failed(errorMessageRes(response.code))

class FriendsViewModel(
    private val apiClient: HushPathApiClient = HushPathApiClient.instance
) : ViewModel() {

    private val _isGuest = MutableStateFlow(apiClient.isGuest)
    val isGuest: StateFlow<Boolean> = _isGuest.asStateFlow()

    private val _uiState = MutableStateFlow<FriendsUiState>(
        if (apiClient.isGuest) FriendsUiState.Guest else FriendsUiState.Loading
    )
    val uiState: StateFlow<FriendsUiState> = _uiState.asStateFlow()

    private val _message = MutableStateFlow<FriendsMessage?>(null)
    val message: StateFlow<FriendsMessage?> = _message.asStateFlow()

    init {
        loadFriends()
    }

    fun loadFriends() {
        if (_isGuest.value) {
            _uiState.value = FriendsUiState.Guest
            return
        }

        viewModelScope.launch {
            _uiState.value = FriendsUiState.Loading
            _uiState.value = friendsStateFrom(apiClient.getFriends())
        }
    }

    fun sendRequest(target: String) =
        runAction(FriendsMessage.RequestSent) { apiClient.sendFriendRequest(target) }

    fun acceptRequest(friendId: String) =
        runAction(FriendsMessage.RequestAccepted) { apiClient.acceptFriendRequest(friendId) }

    // Rejects an incoming request, or unfriends someone: the server treats both as removing the pair.
    fun removeFriend(friendId: String) =
        runAction(FriendsMessage.FriendRemoved) { apiClient.removeFriend(friendId) }

    fun messageShown() {
        _message.value = null
    }

    private fun runAction(onSuccess: FriendsMessage, call: suspend () -> ClientApiResponse<String>) {
        viewModelScope.launch {
            val response = call()
            if (response.code == SESSION_EXPIRED) {
                _uiState.value = FriendsUiState.SessionExpired
                return@launch
            }
            val result = friendsMessageFrom(response, onSuccess)
            _message.value = result
            // The list only needs refreshing when the change actually went through.
            if (result !is FriendsMessage.Failed) loadFriends()
        }
    }
}

val SampleFriendsState = FriendsUiState.Success(
    acceptedFriends = listOf(
        ClientFriendDto("1", "bob_walker", "bob@example.com", "ACCEPTED"),
        ClientFriendDto("2", "sarah_p", "sarah@example.com", "ACCEPTED")
    ),
    pendingRequests = listOf(
        ClientFriendDto("3", "charlie_h", "charlie@example.com", "PENDING"),
        ClientFriendDto("4", "dana_k", "", "PENDING", outgoing = true)
    )
)
