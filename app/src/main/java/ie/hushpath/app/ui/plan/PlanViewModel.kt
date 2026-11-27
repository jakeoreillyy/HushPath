package ie.hushpath.app.ui.plan

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ie.hushpath.app.R
import ie.hushpath.app.data.location.LocationProvider
import ie.hushpath.app.data.location.Origin
import ie.hushpath.app.data.routing.RouteException
import ie.hushpath.app.data.routing.RouteRepository
import ie.hushpath.app.data.routing.metersBetween
import java.io.Serializable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Fixed Dublin coordinates.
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

data class RouteEstimate(
    val minutes: Int,
    val distanceKm: Float,
    val extraMinutes: Int,
    /** The quiet route is the shortest one, so there is no "longer than shortest" to tell. */
    val isSameRoute: Boolean = false
)

const val DEFAULT_DETOUR = 1.5f

val SampleEstimate = RouteEstimate(minutes = 14, distanceKm = 1.1f, extraMinutes = 3)

private fun Exception.toFailure() = when (this) {
    is RouteException.Network -> RouteFailure.NETWORK
    is RouteException.BadKey -> RouteFailure.BAD_KEY
    is RouteException.QuotaExceeded -> RouteFailure.QUOTA
    else -> RouteFailure.OTHER
}

private fun RouteComparison.toEstimate() = RouteEstimate(quiet.minutes, quiet.distanceKm, extraMinutes, isSameRoute)

data class TripChoices(
    /** Where the walk starts. Null means the user's own location. */
    val start: Place? = null,
    val destination: Place? = null,
    val detour: Float = DEFAULT_DETOUR,
    val sensoryOptions: Set<SensoryOption> = emptySet(),
    val route: RouteType = RouteType.QUIET
) : Serializable

sealed interface PlanUiState {
    data object Loading : PlanUiState
    /**
     * [route] is null until a route has been found for the chosen destination, and stays while it's recalculated.
     * [estimate] is that route's summary.
     */
    data class Success(
        val savedPlaces: List<SavedPlace>,
        val estimate: RouteEstimate?,
        val route: RouteComparison? = null
    ) : PlanUiState
    data object Empty : PlanUiState
    data object Error : PlanUiState
}

private const val CHOICES_KEY = "choices"

// How long the choices must stay still before a route is requested, so dragging the slider is one request.
private const val ROUTE_DEBOUNCE_MS = 300L

// Home looks the user up on every return, and fixes wander by a few metres even standing still.
// Moves smaller than this keep the route, so they don't cost a Google request.
private const val ORIGIN_MOVE_METERS = 50.0

// What a route depends on. The chosen route type (quiet or shortest) isn't here: it doesn't change the request.
private data class RouteRequest(
    val start: Place?,
    // Only kept while there is no chosen start, so the user's movements can't change a route from elsewhere.
    val deviceOrigin: RoutePoint?,
    val destination: Place?,
    val detour: Float,
    val sensoryOptions: Set<SensoryOption>,
    val attempt: Int
) {
    /** Where to route from: the chosen start, otherwise the user's location. Null if that isn't known. */
    val from: RoutePoint? get() = if (start != null) start.point else deviceOrigin
}

class PlanViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val locationProvider: LocationProvider,
    private val routeRepository: RouteRepository
) : ViewModel() {

    private val _compareState = MutableStateFlow<RouteCompareUiState>(RouteCompareUiState.Empty)
    val compareState: StateFlow<RouteCompareUiState> = _compareState.asStateFlow()

    // The route the home screen shows on its map and in its estimate. While a changed detour or option is
    // recalculated the last one stays up, so the lines and the row don't vanish and the panel doesn't jump.
    // A new start or destination clears it, as the last one was for another trip.
    private val shownRoute = MutableStateFlow<RouteComparison?>(null)

    val uiState: StateFlow<PlanUiState> = shownRoute
        .map { PlanUiState.Success(savedPlaces = SavedPlace.entries, estimate = it?.toEstimate(), route = it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlanUiState.Success(SavedPlace.entries, estimate = null))

    // Bumped by retryCompare so the same request runs again.
    private val attempt = MutableStateFlow(0)

    val choices: StateFlow<TripChoices> = savedStateHandle.getStateFlow(CHOICES_KEY, TripChoices())

    // Kept here rather than in the home screen, so it outlives navigation and route requests can use it.
    private val _origin = MutableStateFlow<Origin?>(null)

    /** Where the user is, or the city centre when that can't be found. Null until the first lookup finishes. */
    val origin: StateFlow<Origin?> = _origin.asStateFlow()

    private var originLookup: Job? = null

    /** Finds where the user is again. A lookup still running is dropped so it can't overwrite this one. */
    fun refreshOrigin() {
        originLookup?.cancel()
        originLookup = viewModelScope.launch { _origin.value = locationProvider.currentOrigin() }
    }

    /** Finds the user unless that is already done or under way, for screens the app can reopen on before Home. */
    fun lookUpOriginIfMissing() {
        if (_origin.value == null && originLookup?.isActive != true) refreshOrigin()
    }

    private val routeOrigin = origin
        .map { it?.point }
        .distinctUntilChanged { old, new -> old != null && new != null && metersBetween(old, new) < ORIGIN_MOVE_METERS }

    init {
        viewModelScope.launch {
            var lastTrip: Pair<Place?, Place?>? = null
            combine(choices, routeOrigin, attempt) { choices, origin, attempt ->
                RouteRequest(
                    start = choices.start,
                    deviceOrigin = if (choices.start == null) origin else null,
                    destination = choices.destination,
                    detour = choices.detour,
                    sensoryOptions = choices.sensoryOptions,
                    attempt = attempt
                )
            }
                .distinctUntilChanged()
                // Any change cancels the request still running, so an old answer can't replace the new state.
                .collectLatest { request ->
                    val trip = request.start to request.destination
                    if (trip != lastTrip) shownRoute.value = null
                    lastTrip = trip
                    _compareState.value = request.stateWhileWaiting()
                    delay(ROUTE_DEBOUNCE_MS)
                    findRoute(request)
                }
        }
    }

    // A typed name has no point, so there is nothing to route to.
    private fun RouteRequest.stateWhileWaiting() =
        if (destination?.point == null || (start != null && start.point == null)) {
            RouteCompareUiState.Empty
        } else {
            RouteCompareUiState.Loading
        }

    private suspend fun findRoute(request: RouteRequest) {
        val destination = request.destination?.point ?: return
        // Still looking for the user. Loading stays up until the origin arrives and starts a new request.
        val origin = request.from ?: return
        val state = try {
            RouteCompareUiState.Success(
                routeRepository.compare(origin, destination, request.detour, request.sensoryOptions)
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: RouteException.NoRoute) {
            // Nothing went wrong, there just isn't a walking route, so trying again would change nothing.
            RouteCompareUiState.Empty
        } catch (e: Exception) {
            RouteCompareUiState.Error(e.toFailure())
        }
        _compareState.value = state
        shownRoute.value = (state as? RouteCompareUiState.Success)?.comparison
    }

    // A new trip starts from the default route, so last trip's choice doesn't carry over.
    fun chooseDestination(place: Place) = updateChoices {
        it.copy(destination = place, route = TripChoices().route)
    }

    fun clearDestination() = updateChoices { it.copy(destination = null) }

    /** Starts the walk from [place] instead of where the user is, such as the stop they get off a train at. */
    fun chooseStart(place: Place) = updateChoices { it.copy(start = place) }

    /** Goes back to starting from where the user is. */
    fun clearStart() = updateChoices { it.copy(start = null) }

    fun setDetour(detour: Float) = updateChoices { it.copy(detour = detour) }

    fun setSensoryOption(option: SensoryOption, selected: Boolean) = updateChoices {
        val options = if (selected) it.sensoryOptions + option else it.sensoryOptions - option
        it.copy(sensoryOptions = options)
    }

    /** Asks for the same route again, after a failure. */
    fun retryCompare() = attempt.update { it + 1 }

    fun selectRoute(route: RouteType) = updateChoices { it.copy(route = route) }

    private fun updateChoices(change: (TripChoices) -> TripChoices) {
        savedStateHandle[CHOICES_KEY] = change(choices.value)
    }
}
