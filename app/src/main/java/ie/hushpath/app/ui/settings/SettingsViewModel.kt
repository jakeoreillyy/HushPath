package ie.hushpath.app.ui.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import ie.hushpath.app.ui.plan.SavedPlace
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// The state holds data only. The screen turns these into text with string resources.
enum class ThemeOption { FOLLOW_SYSTEM, LIGHT, DARK }

enum class AppLanguage(val tag: String) { ENGLISH("en"), IRISH("ga") }

// Sealed UI state representing different states of the settings screen
sealed interface SettingsUiState {
    object Loading : SettingsUiState
    data class Success(
        val avoidSteps: Boolean,
        val preferLitStreets: Boolean,
        val preferParks: Boolean,
        val darkThemeOption: ThemeOption,
        val savedPlaces: List<SavedPlace>,
        val userEmail: String?
    ) : SettingsUiState
    object Error : SettingsUiState
}

class SettingsViewModel : ViewModel() {
    private val _uiState = MutableStateFlow<SettingsUiState>(
        SettingsUiState.Success(
            avoidSteps = true,
            preferLitStreets = true,
            preferParks = false,
            darkThemeOption = ThemeOption.FOLLOW_SYSTEM,
            savedPlaces = listOf(SavedPlace.HOME, SavedPlace.WORK, SavedPlace.CAFE),
            userEmail = null // Default as Guest
        )
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    // AppCompat saves the language choice and applies it to the app.
    fun setLanguage(language: AppLanguage) =
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language.tag))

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
