package ie.hushpath.app.ui.feed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ie.hushpath.app.data.api.HushPathApiClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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
            try {
                val response = apiClient.getWalkFeed()
                if (response.success && response.data != null) {
                    val walks = response.data
                    _uiState.value = if (walks.isEmpty()) {
                        FeedUiState.Empty
                    } else {
                        FeedUiState.Success(walks)
                    }
                } else {
                    _uiState.value = FeedUiState.Empty
                }
            } catch (_: Exception) {
                _uiState.value = FeedUiState.Empty
            }
        }
    }
}
