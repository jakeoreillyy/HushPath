package ie.hushpath.app.ui

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// Sealed UI state representing different states of the settings screen
sealed interface SettingsUiState {
    object Loading : SettingsUiState
    data class Success(
        val avoidSteps: Boolean,
        val preferLitStreets: Boolean,
        val preferParks: Boolean,
        val darkThemeOption: String,
        val language: String,
        val savedPlaces: List<String>,
        val userEmail: String?
    ) : SettingsUiState
    object Error : SettingsUiState
    object Empty : SettingsUiState
}

class SettingsViewModel : ViewModel() {
    private val _uiState = MutableStateFlow<SettingsUiState>(
        SettingsUiState.Success(
            avoidSteps = true,
            preferLitStreets = true,
            preferParks = false,
            darkThemeOption = "Follow System",
            language = "English",
            savedPlaces = listOf("Home", "Work", "Cafe"),
            userEmail = null // Default as Guest
        )
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    // Toggle sensory preferences
    fun toggleAvoidSteps(value: Boolean) {
        val currentState = _uiState.value
        if (currentState is SettingsUiState.Success) {
            _uiState.value = currentState.copy(avoidSteps = value)
        }
    }

    fun togglePreferLitStreets(value: Boolean) {
        val currentState = _uiState.value
        if (currentState is SettingsUiState.Success) {
            _uiState.value = currentState.copy(preferLitStreets = value)
        }
    }

    fun togglePreferParks(value: Boolean) {
        val currentState = _uiState.value
        if (currentState is SettingsUiState.Success) {
            _uiState.value = currentState.copy(preferParks = value)
        }
    }
}
