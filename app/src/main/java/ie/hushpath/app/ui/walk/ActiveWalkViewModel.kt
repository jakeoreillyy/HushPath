package ie.hushpath.app.ui.walk

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// The state holds data only. The screen turns it into text with string resources
// so every label follows the app language.
sealed interface WalkInstruction {
    data class TurnLeft(val streetName: String, val distanceMetres: Int) : WalkInstruction
    data object Rerouting : WalkInstruction
}

enum class WeatherCondition { RAIN }

// atMillis is when the condition is expected, in epoch milliseconds. The screen formats it
// with the app language and the phone's 12/24-hour setting.
data class WalkWeather(val condition: WeatherCondition, val atMillis: Long)

sealed interface ActiveWalkUiState {
    data object Loading : ActiveWalkUiState
    data class Active(
        val instruction: WalkInstruction = WalkInstruction.TurnLeft("Wicklow St", 40),
        val stepCount: Int = 1240,
        val minutesLeft: Int = 6,
        // Sample forecast: rain in 30 minutes.
        val weather: WalkWeather = WalkWeather(WeatherCondition.RAIN, System.currentTimeMillis() + 30 * 60_000L),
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
            _uiState.value = current.copy(instruction = WalkInstruction.Rerouting)
        }
    }
}
