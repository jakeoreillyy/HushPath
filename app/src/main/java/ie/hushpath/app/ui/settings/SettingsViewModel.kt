package ie.hushpath.app.ui.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ie.hushpath.app.data.db.UserPreferencesEntity
import ie.hushpath.app.data.repository.HushPathRepository
import ie.hushpath.app.ui.plan.SavedPlace
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// The state holds data only. The screen turns these into text with string resources.
enum class ThemeOption { FOLLOW_SYSTEM, LIGHT, DARK }

enum class AppLanguage(val tag: String) { ENGLISH("en"), IRISH("ga") }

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

class SettingsViewModel(
    private val repository: HushPathRepository? = null,
    private val currentUserId: String = "local_user"
) : ViewModel() {

    private val _uiState = MutableStateFlow<SettingsUiState>(
        SettingsUiState.Success(
            avoidSteps = true,
            preferLitStreets = true,
            preferParks = false,
            darkThemeOption = ThemeOption.FOLLOW_SYSTEM,
            savedPlaces = listOf(SavedPlace.HOME, SavedPlace.WORK, SavedPlace.CAFE),
            userEmail = null
        )
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        repository?.let { repo ->
            viewModelScope.launch {
                repo.getPreferences(currentUserId).collect { prefs ->
                    if (prefs != null) {
                        val current = _uiState.value
                        if (current is SettingsUiState.Success) {
                            _uiState.value = current.copy(
                                avoidSteps = prefs.avoidSteps,
                                preferLitStreets = prefs.litStreets,
                                preferParks = prefs.preferParks
                            )
                        }
                    }
                }
            }
        }
    }

    // AppCompat saves the language choice and applies it to the app.
    fun setLanguage(language: AppLanguage) =
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language.tag))

    fun toggleAvoidSteps(value: Boolean) {
        val currentState = _uiState.value
        if (currentState is SettingsUiState.Success) {
            _uiState.value = currentState.copy(avoidSteps = value)
            savePreferences(currentState.copy(avoidSteps = value))
        }
    }

    fun togglePreferLitStreets(value: Boolean) {
        val currentState = _uiState.value
        if (currentState is SettingsUiState.Success) {
            _uiState.value = currentState.copy(preferLitStreets = value)
            savePreferences(currentState.copy(preferLitStreets = value))
        }
    }

    fun togglePreferParks(value: Boolean) {
        val currentState = _uiState.value
        if (currentState is SettingsUiState.Success) {
            _uiState.value = currentState.copy(preferParks = value)
            savePreferences(currentState.copy(preferParks = value))
        }
    }

    private fun savePreferences(state: SettingsUiState.Success) {
        repository?.let { repo ->
            viewModelScope.launch {
                repo.savePreferences(
                    UserPreferencesEntity(
                        userId = currentUserId,
                        avoidSteps = state.avoidSteps,
                        litStreets = state.preferLitStreets,
                        preferParks = state.preferParks,
                        avoidBusy = false,
                        defaultDetour = 1.5f
                    )
                )
            }
        }
    }
}
