package ie.hushpath.app.ui.walk

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ie.hushpath.app.data.api.ClientShareWalkRequest
import ie.hushpath.app.data.api.HushPathApiClient
import ie.hushpath.app.data.api.SESSION_EXPIRED
import ie.hushpath.app.data.db.WalkHistoryEntity
import ie.hushpath.app.data.repository.WalkHistoryWriter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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

enum class ShareState { IDLE, SENDING, SHARED, FAILED, SESSION_EXPIRED }

// Sharing and saving run in viewModelScope, so rotating the phone doesn't cancel them mid-request.
class ActiveWalkViewModel(
    private val walks: WalkHistoryWriter,
    private val apiClient: HushPathApiClient = HushPathApiClient.instance,
    private val clock: () -> Long = System::currentTimeMillis
) : ViewModel() {

    private val _shareState = MutableStateFlow(ShareState.IDLE)
    val shareState: StateFlow<ShareState> = _shareState.asStateFlow()

    // True once the walk is saved and the user may leave. The screen navigates on it.
    private val _walkEnded = MutableStateFlow(false)
    val walkEnded: StateFlow<Boolean> = _walkEnded.asStateFlow()

    /** Only signed-in users have a token, so guests never see the share button. */
    val canShare: Boolean get() = apiClient.authToken != null

    fun shareWalk(destination: String, summary: WalkSummary) {
        if (_shareState.value == ShareState.SENDING) return
        _shareState.value = ShareState.SENDING
        viewModelScope.launch {
            val response = apiClient.shareWalk(
                ClientShareWalkRequest(
                    destination = destination,
                    distanceKm = summary.distanceKm,
                    durationMinutes = summary.durationMinutes,
                    sensoryTags = summary.sensoryTags
                )
            )
            _shareState.value = when {
                response.success -> ShareState.SHARED
                response.code == SESSION_EXPIRED -> ShareState.SESSION_EXPIRED
                else -> ShareState.FAILED
            }
        }
    }

    // Set on the first stop, so confirming again (Back reopens the dialog) during the save can't save the walk twice.
    private var stopping = false

    /** Saves the walk to the history (when there is a [summary] to save), then sets [walkEnded]. */
    fun stopWalk(summary: WalkSummary?, startName: String, destination: String) {
        if (stopping) return
        stopping = true
        viewModelScope.launch {
            summary?.let {
                walks.insertWalk(
                    WalkHistoryEntity(
                        userId = apiClient.localUserId,
                        startLocation = startName,
                        destination = destination,
                        distanceKm = it.distanceKm,
                        durationMinutes = it.durationMinutes,
                        sensoryTags = it.sensoryTags,
                        timestamp = clock(),
                        score = it.score
                    )
                )
            }
            _walkEnded.value = true
        }
    }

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
