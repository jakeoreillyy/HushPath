package ie.hushpath.app.data.session

import ie.hushpath.app.data.api.HushPathApiClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object SessionStore {
    private val _currentUserId = MutableStateFlow<String?>(HushPathApiClient.instance.currentUser?.id)
    val currentUserId: StateFlow<String?> = _currentUserId.asStateFlow()

    fun updateFromApiClient(apiClient: HushPathApiClient = HushPathApiClient.instance) {
        _currentUserId.value = apiClient.currentUser?.id
    }

    fun setUserId(userId: String?) {
        _currentUserId.value = userId
    }

    fun clear() {
        _currentUserId.value = null
    }
}
