package ie.hushpath.app.ui.feed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ie.hushpath.app.data.api.ClientApiResponse
import ie.hushpath.app.data.api.ClientSharedWalkDto
import ie.hushpath.app.data.api.HushPathApiClient
import ie.hushpath.app.data.api.SESSION_EXPIRED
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

class FeedViewModel(
    private val apiClient: HushPathApiClient = HushPathApiClient.instance,
    initialIsGuest: Boolean = HushPathApiClient.instance.isGuest
) : ViewModel() {

    private val _isGuest = MutableStateFlow(initialIsGuest)
    val isGuest: StateFlow<Boolean> = _isGuest.asStateFlow()

    private val _uiState = MutableStateFlow<FeedUiState>(
        if (initialIsGuest) FeedUiState.Guest else FeedUiState.Loading
    )
    val uiState: StateFlow<FeedUiState> = _uiState.asStateFlow()

    init {
        loadFeed()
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
