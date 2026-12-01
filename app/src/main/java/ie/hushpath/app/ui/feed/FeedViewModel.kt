package ie.hushpath.app.ui.feed

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ie.hushpath.app.data.api.ClientApiResponse
import ie.hushpath.app.data.api.ClientSharedWalkDto
import ie.hushpath.app.data.api.HushPathApiClient
import ie.hushpath.app.data.api.SESSION_EXPIRED
import ie.hushpath.app.data.api.errorMessageRes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal fun feedStateFrom(response: ClientApiResponse<List<ClientSharedWalkDto>>): FeedUiState {
    val walks = response.data
    return when {
        response.code == SESSION_EXPIRED -> FeedUiState.SessionExpired
        !response.success || walks == null -> FeedUiState.Error
        walks.isEmpty() -> FeedUiState.Empty
        else -> FeedUiState.Success(walks)
    }
}

// One-off result of deleting or rejecting a walk, shown to the user once.
sealed interface FeedMessage {
    data object WalkDeleted : FeedMessage
    data object WalkRejected : FeedMessage
    // messageRes is the translated explanation for the server's failure code, or null to show a generic message.
    data class Failed(@param:StringRes val messageRes: Int?) : FeedMessage
}

internal fun feedMessageFrom(response: ClientApiResponse<String>, onSuccess: FeedMessage): FeedMessage =
    if (response.success) onSuccess else FeedMessage.Failed(errorMessageRes(response.code))

class FeedViewModel(
    private val apiClient: HushPathApiClient = HushPathApiClient.instance
) : ViewModel() {

    private val _isGuest = MutableStateFlow(apiClient.isGuest)
    val isGuest: StateFlow<Boolean> = _isGuest.asStateFlow()

    private val _uiState = MutableStateFlow<FeedUiState>(
        if (apiClient.isGuest) FeedUiState.Guest else FeedUiState.Loading
    )
    val uiState: StateFlow<FeedUiState> = _uiState.asStateFlow()

    private val _message = MutableStateFlow<FeedMessage?>(null)
    val message: StateFlow<FeedMessage?> = _message.asStateFlow()

    // Whose walks the user may delete; anyone else's can only be rejected.
    val currentUserId: String? get() = apiClient.currentUser?.id

    init {
        loadFeed()
    }

    // Deletes the user's own walk for everyone.
    fun deleteWalk(walkId: Long) =
        runAction(FeedMessage.WalkDeleted) { apiClient.deleteWalk(walkId) }

    // Hides a friend's walk from the user's own feed.
    fun rejectWalk(walkId: Long) =
        runAction(FeedMessage.WalkRejected) { apiClient.rejectWalk(walkId) }

    fun messageShown() {
        _message.value = null
    }

    private fun runAction(onSuccess: FeedMessage, call: suspend () -> ClientApiResponse<String>) {
        viewModelScope.launch {
            val response = call()
            if (response.code == SESSION_EXPIRED) {
                _uiState.value = FeedUiState.SessionExpired
                return@launch
            }
            _message.value = feedMessageFrom(response, onSuccess)
            // Refresh either way (a "not found" means the feed was out of date), but in place: the loading spinner
            // would reset the list's scroll position, and a failed refresh should keep the walks already shown.
            val refreshed = feedStateFrom(apiClient.getWalkFeed())
            if (refreshed != FeedUiState.Error) _uiState.value = refreshed
        }
    }

    fun loadFeed() {
        if (_isGuest.value) {
            _uiState.value = FeedUiState.Guest
            return
        }

        viewModelScope.launch {
            _uiState.value = FeedUiState.Loading
            _uiState.value = feedStateFrom(apiClient.getWalkFeed())
        }
    }
}
