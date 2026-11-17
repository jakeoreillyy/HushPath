package ie.hushpath.app.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface ActiveWalkUiState {
    data object Loading : ActiveWalkUiState
    data class Active(
        val turnInstruction: String = "Turn left onto Wicklow St, in 40 m",
        val stepCount: String = "1,240",
        val timeLeft: String = "6 min",
        val weather: String = "Rain 15:30",
        val destinationName: String = "Grand Canal Dock"
    ) : ActiveWalkUiState
}

class ActiveWalkViewModel(
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val _uiState = MutableStateFlow<ActiveWalkUiState>(ActiveWalkUiState.Active())
    val uiState: StateFlow<ActiveWalkUiState> = _uiState.asStateFlow()

    fun updateRouteInfo(destination: String?) {
        if (!destination.isNullOrBlank()) {
            val current = _uiState.value
            if (current is ActiveWalkUiState.Active) {
                _uiState.value = current.copy(destinationName = destination)
            }
        }
    }

    fun triggerReroute() {
        val current = _uiState.value
        if (current is ActiveWalkUiState.Active) {
            _uiState.value = current.copy(turnInstruction = "Recalculating route... Head north")
        }
    }
}
