package ie.hushpath.app.ui.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ie.hushpath.app.data.api.ClientUserPreferencesDto
import ie.hushpath.app.data.api.HushPathApiClient
import ie.hushpath.app.data.db.SavedPlaceEntity
import ie.hushpath.app.data.db.UserPreferencesEntity
import ie.hushpath.app.data.repository.HushPathRepository
import ie.hushpath.app.data.session.SessionStore
import ie.hushpath.app.ui.plan.SavedPlace
import ie.hushpath.app.ui.plan.toSavedPlace
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

// The state holds data only. The screen turns these into text with string resources.
enum class ThemeOption { FOLLOW_SYSTEM, LIGHT, DARK }

enum class AppLanguage(val tag: String, val flag: String) {
    ENGLISH("en", "🇬🇧"),
    IRISH("ga", "🇮🇪")
}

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

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModel(
    private val repository: HushPathRepository? = null,
    private val apiClient: HushPathApiClient = HushPathApiClient.instance,
    private val currentUserIdFlow: Flow<String?> = SessionStore.currentUserId
) : ViewModel() {

    private val currentUserId: String
        get() = apiClient.currentUser?.id ?: SessionStore.currentUserId.value ?: HushPathApiClient.GUEST_USER_ID

    private val _uiState = MutableStateFlow<SettingsUiState>(
        SettingsUiState.Success(
            avoidSteps = false,
            preferLitStreets = false,
            preferParks = false,
            darkThemeOption = ThemeStore.load(),
            savedPlaces = emptyList(),
            userEmail = apiClient.currentUser?.email
        )
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        // Load preferences from local DB
        repository?.let { repo ->
            viewModelScope.launch {
                repo.getPreferences(currentUserId).collect { prefs ->
                    if (prefs != null) {
                        val current = _uiState.value
                        if (current is SettingsUiState.Success) {
                            _uiState.value = current.copy(
                                avoidSteps = prefs.avoidSteps,
                                preferLitStreets = prefs.litStreets,
                                preferParks = prefs.preferParks,
                                userEmail = apiClient.currentUser?.email
                            )
                        }
                    }
                }
            }
        }

        // Collect saved places for current user
        viewModelScope.launch {
            currentUserIdFlow.flatMapLatest { userId ->
                if (userId != null && repository != null) {
                    repository.getSavedPlaces(userId)
                } else {
                    flowOf(emptyList())
                }
            }.collect { entities ->
                val current = _uiState.value
                if (current is SettingsUiState.Success) {
                    _uiState.value = current.copy(
                        savedPlaces = entities.map { it.toSavedPlace() },
                        userEmail = apiClient.currentUser?.email
                    )
                }
            }
        }

        // Fetch preferences from backend if authenticated
        if (apiClient.authToken != null) {
            viewModelScope.launch {
                val response = apiClient.getUserPreferences()
                if (response.success && response.data != null) {
                    val prefs = response.data
                    val current = _uiState.value
                    if (current is SettingsUiState.Success) {
                        _uiState.value = current.copy(
                            avoidSteps = prefs.avoidSteps,
                            preferLitStreets = prefs.litStreets,
                            preferParks = prefs.preferParks,
                            userEmail = apiClient.currentUser?.email
                        )
                        savePreferencesToDb(_uiState.value as SettingsUiState.Success)
                    }
                }
            }
        }
    }

    // AppCompat saves the language choice and applies it to the app.
    fun setLanguage(language: AppLanguage) =
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language.tag))

    fun setThemeOption(option: ThemeOption) {
        val currentState = _uiState.value
        if (currentState is SettingsUiState.Success) {
            val newState = currentState.copy(darkThemeOption = option)
            _uiState.value = newState
            savePreferences(newState)
            ThemeStore.set(option)
        }
    }

    fun toggleAvoidSteps(value: Boolean) {
        val currentState = _uiState.value
        if (currentState is SettingsUiState.Success) {
            val newState = currentState.copy(avoidSteps = value)
            _uiState.value = newState
            savePreferences(newState)
        }
    }

    fun togglePreferLitStreets(value: Boolean) {
        val currentState = _uiState.value
        if (currentState is SettingsUiState.Success) {
            val newState = currentState.copy(preferLitStreets = value)
            _uiState.value = newState
            savePreferences(newState)
        }
    }

    fun togglePreferParks(value: Boolean) {
        val currentState = _uiState.value
        if (currentState is SettingsUiState.Success) {
            val newState = currentState.copy(preferParks = value)
            _uiState.value = newState
            savePreferences(newState)
        }
    }

    fun deleteSavedPlace(placeId: Long) {
        repository?.let { repo ->
            viewModelScope.launch {
                repo.deleteSavedPlace(placeId)
            }
        }
    }

    fun addSavedPlace(
        name: String,
        address: String,
        latitude: Double,
        longitude: Double,
        iconResName: String = "ic_location_on"
    ) {
        val userId = apiClient.currentUser?.id ?: SessionStore.currentUserId.value ?: return
        repository?.let { repo ->
            viewModelScope.launch {
                repo.insertSavedPlace(
                    SavedPlaceEntity(
                        userId = userId,
                        name = name,
                        address = address,
                        latitude = latitude,
                        longitude = longitude,
                        iconResName = iconResName
                    )
                )
            }
        }
    }

    fun logout() {
        apiClient.authToken = null
        apiClient.currentUser = null
        apiClient.isGuest = true
        SessionStore.clear()
        // Drop the email so the screen shows the signed-out state straight away.
        (_uiState.value as? SettingsUiState.Success)?.let { _uiState.value = it.copy(userEmail = null) }
    }

    private fun savePreferences(state: SettingsUiState.Success) {
        savePreferencesToDb(state)
        // Sync preferences to backend if authenticated
        if (apiClient.authToken != null) {
            viewModelScope.launch {
                apiClient.saveUserPreferences(
                    ClientUserPreferencesDto(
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

    private fun savePreferencesToDb(state: SettingsUiState.Success) {
        repository?.let { repo ->
            viewModelScope.launch {
                repo.savePreferences(
                    UserPreferencesEntity(
                        userId = currentUserId,
                        avoidSteps = state.avoidSteps,
                        litStreets = state.preferLitStreets,
                        preferParks = state.preferParks,
                        avoidBusy = false,
                        defaultDetour = 1.5f,
                        themeOption = state.darkThemeOption.name
                    )
                )
            }
        }
    }
}
