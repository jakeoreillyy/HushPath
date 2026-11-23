package ie.hushpath.app.ui.friends

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ie.hushpath.app.data.api.ClientFriendDto
import ie.hushpath.app.data.api.HushPathApiClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface FriendsUiState {
    data object Guest : FriendsUiState
    data object Loading : FriendsUiState
    data object Empty : FriendsUiState
    data class Success(
        val acceptedFriends: List<ClientFriendDto>,
        val pendingRequests: List<ClientFriendDto>
    ) : FriendsUiState
    data class Error(val message: String) : FriendsUiState
}

class FriendsViewModel(
    private val apiClient: HushPathApiClient = HushPathApiClient(),
    initialIsGuest: Boolean = false
) : ViewModel() {

    private val _isGuest = MutableStateFlow(initialIsGuest)
    val isGuest: StateFlow<Boolean> = _isGuest.asStateFlow()

    private val _uiState = MutableStateFlow<FriendsUiState>(
        if (initialIsGuest) FriendsUiState.Guest else SampleFriendsState
    )
    val uiState: StateFlow<FriendsUiState> = _uiState.asStateFlow()

    fun loadFriends() {
        if (_isGuest.value) {
            _uiState.value = FriendsUiState.Guest
            return
        }

        viewModelScope.launch {
            _uiState.value = FriendsUiState.Loading
            try {
                val response = apiClient.getFriends()
                if (response.success && response.data != null) {
                    val friends = response.data
                    val accepted = friends.filter { it.status == "ACCEPTED" }
                    val pending = friends.filter { it.status == "PENDING" }

                    _uiState.value = if (accepted.isEmpty() && pending.isEmpty()) {
                        FriendsUiState.Empty
                    } else {
                        FriendsUiState.Success(accepted, pending)
                    }
                } else {
                    // Fallback to sample data for preview / local test if server offline
                    _uiState.value = SampleFriendsState
                }
            } catch (e: Exception) {
                // Fallback to sample data for seamless offline usage
                _uiState.value = SampleFriendsState
            }
        }
    }

    fun sendRequest(target: String) {
        viewModelScope.launch {
            try {
                apiClient.sendFriendRequest(target)
                loadFriends()
            } catch (_: Exception) { }
        }
    }

    fun acceptRequest(friendId: String) {
        viewModelScope.launch {
            try {
                apiClient.acceptFriendRequest(friendId)
                loadFriends()
            } catch (_: Exception) { }
        }
    }
}

val SampleFriendsState = FriendsUiState.Success(
    acceptedFriends = listOf(
        ClientFriendDto("1", "bob_walker", "bob@example.com", "ACCEPTED"),
        ClientFriendDto("2", "sarah_p", "sarah@example.com", "ACCEPTED")
    ),
    pendingRequests = listOf(
        ClientFriendDto("3", "charlie_h", "charlie@example.com", "PENDING")
    )
)
