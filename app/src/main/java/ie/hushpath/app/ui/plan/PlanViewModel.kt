package ie.hushpath.app.ui.plan

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ie.hushpath.app.R
import ie.hushpath.app.data.location.LocationProvider
import ie.hushpath.app.data.location.Origin
import java.io.Serializable
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// Fixed Dublin coordinates until users can set their own saved places.
enum class SavedPlace(
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
    val point: RoutePoint
) {
    HOME(R.string.saved_place_home, R.drawable.ic_home, RoutePoint(53.3331, -6.2489)),
    WORK(R.string.saved_place_work, R.drawable.ic_work, RoutePoint(53.3438, -6.2546)),
    CAFE(R.string.saved_place_cafe, R.drawable.ic_local_cafe, RoutePoint(53.3412, -6.2631))
}

enum class SensoryOption(@param:StringRes val label: Int) {
    AVOID_STEPS(R.string.sensory_avoid_steps),
    LIT_STREETS(R.string.sensory_lit_streets),
    PREFER_PARKS(R.string.sensory_prefer_parks),
    AVOID_BUSY(R.string.sensory_avoid_busy)
}

data class RouteEstimate(val minutes: Int, val distanceKm: Float, val extraMinutes: Int)

const val DEFAULT_DETOUR = 1.5f

val SampleEstimate = RouteEstimate(minutes = 14, distanceKm = 1.1f, extraMinutes = 3)

data class TripChoices(
    val destination: Place? = null,
    val detour: Float = DEFAULT_DETOUR,
    val sensoryOptions: Set<SensoryOption> = emptySet(),
    val route: RouteType = RouteType.QUIET
) : Serializable

sealed interface PlanUiState {
    data object Loading : PlanUiState
    data class Success(val savedPlaces: List<SavedPlace>, val estimate: RouteEstimate) : PlanUiState
    data object Empty : PlanUiState
    data object Error : PlanUiState
}

private const val CHOICES_KEY = "choices"

class PlanViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val locationProvider: LocationProvider
) : ViewModel() {

    private val _uiState = MutableStateFlow<PlanUiState>(
        PlanUiState.Success(savedPlaces = SavedPlace.entries, estimate = SampleEstimate)
    )
    val uiState: StateFlow<PlanUiState> = _uiState.asStateFlow()

    private val _compareState = MutableStateFlow<RouteCompareUiState>(
        RouteCompareUiState.Success(SampleRouteComparison)
    )
    val compareState: StateFlow<RouteCompareUiState> = _compareState.asStateFlow()

    val choices: StateFlow<TripChoices> = savedStateHandle.getStateFlow(CHOICES_KEY, TripChoices())

    // Kept here rather than in the home screen, so it outlives navigation and route requests can use it.
    private val _origin = MutableStateFlow<Origin?>(null)

    /** Where the walk starts. Null until the first lookup finishes. */
    val origin: StateFlow<Origin?> = _origin.asStateFlow()

    private var originLookup: Job? = null

    /** Finds where the user is again. A lookup still running is dropped so it can't overwrite this one. */
    fun refreshOrigin() {
        originLookup?.cancel()
        originLookup = viewModelScope.launch { _origin.value = locationProvider.currentOrigin() }
    }

    // A new trip starts from the default route, so last trip's choice doesn't carry over.
    fun chooseDestination(place: Place) = updateChoices {
        it.copy(destination = place, route = TripChoices().route)
    }

    fun clearDestination() = updateChoices { it.copy(destination = null) }

    fun setDetour(detour: Float) = updateChoices { it.copy(detour = detour) }

    fun setSensoryOption(option: SensoryOption, selected: Boolean) = updateChoices {
        val options = if (selected) it.sensoryOptions + option else it.sensoryOptions - option
        it.copy(sensoryOptions = options)
    }

    // Fake data never fails, so this just restores the sample. Real routing will re-run the search.
    fun retryCompare() {
        _compareState.value = RouteCompareUiState.Success(SampleRouteComparison)
    }

    fun selectRoute(route: RouteType) = updateChoices { it.copy(route = route) }

    private fun updateChoices(change: (TripChoices) -> TripChoices) {
        savedStateHandle[CHOICES_KEY] = change(choices.value)
    }
}
