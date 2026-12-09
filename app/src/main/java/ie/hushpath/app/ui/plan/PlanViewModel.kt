package ie.hushpath.app.ui.plan

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ie.hushpath.app.core.DEFAULT_DETOUR
import ie.hushpath.app.core.Place
import ie.hushpath.app.core.RouteComparison
import ie.hushpath.app.core.RoutePoint
import ie.hushpath.app.core.RouteType
import ie.hushpath.app.core.SavedPlace
import ie.hushpath.app.core.SensoryOption
import ie.hushpath.app.core.toSavedPlace
import ie.hushpath.app.data.location.LocationProvider
import ie.hushpath.app.data.location.Origin
import ie.hushpath.app.data.places.PlaceSearch
import ie.hushpath.app.data.places.PlaceSearchException
import ie.hushpath.app.data.places.PlaceSuggestion
import ie.hushpath.app.data.places.ReverseGeocoder
import ie.hushpath.app.data.routing.RouteException
import ie.hushpath.app.data.routing.RouteRepository
import ie.hushpath.app.data.routing.metersBetween
import java.io.Serializable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import ie.hushpath.app.data.db.SavedPlaceEntity
import ie.hushpath.app.data.repository.HushPathRepository
import ie.hushpath.app.data.session.SessionStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class RouteEstimate(
    val minutes: Int,
    val distanceKm: Float,
    val extraMinutes: Int,
    /** The quiet route is the shortest one, so there is no "longer than shortest" to tell. */
    val isSameRoute: Boolean = false
)

val SampleEstimate = RouteEstimate(minutes = 14, distanceKm = 1.1f, extraMinutes = 3)

private fun Exception.toFailure() = when (this) {
    is RouteException.Network -> RouteFailure.NETWORK
    is RouteException.BadKey -> RouteFailure.BAD_KEY
    is RouteException.QuotaExceeded -> RouteFailure.tQUOTA
    is RouteException.NoKey -> RouteFailure.NO_KEY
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

/** Which place the user is searching for. */
enum class SearchTarget { DESTINATION, START }

/** Why an address search failed, for the screen to put in words. */
enum class SearchFailure { NETWORK, QUOTA, BAD_KEY, OTHER }

sealed interface SuggestionsUiState {
    /** Nothing typed yet, or too little to search for. */
    data object Idle : SuggestionsUiState
    data object Loading : SuggestionsUiState
    /** An empty list means nothing matched. */
    data class Results(val suggestions: List<PlaceSuggestion>) : SuggestionsUiState
    data class Error(val failure: SearchFailure) : SuggestionsUiState
}

/** The address search under one of the search boxes. [target] says which, so the other box shows nothing. */
data class PlaceSearchUiState(
    val target: SearchTarget? = null,
    val suggestions: SuggestionsUiState = SuggestionsUiState.Idle
)

private data class SearchRequest(val target: SearchTarget, val query: String, val attempt: Int)

private fun PlaceSearchException.toSearchFailure() = when (this) {
    is PlaceSearchException.Network -> SearchFailure.NETWORK
    is PlaceSearchException.BadKey -> SearchFailure.BAD_KEY
    is PlaceSearchException.QuotaExceeded -> SearchFailure.QUOTA
    else -> SearchFailure.OTHER
}

private const val CHOICES_KEY = "choices"

// Fewer characters match too much to be worth a request.
private const val MIN_SEARCH_LENGTH = 3

// The most a map tap waits to learn what the spot is called, so a slow lookup doesn't hold up the route.
private const val NAME_LOOKUP_TIMEOUT_MS = 1_500L

// How long typing must pause before suggestions are requested, so a typed word is one request.
private const val SEARCH_DEBOUNCE_MS = 300L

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
    val attempt: Int,
    // Where a walk in progress went off its route, which beats where the trip was planned from.
    val walkOrigin: RoutePoint? = null
) {
    /** Where to route from: where the walk is, else the chosen start, else the user's location. Null if unknown. */
    val from: RoutePoint? get() = walkOrigin ?: if (start != null) start.point else deviceOrigin
}

@OptIn(ExperimentalCoroutinesApi::class)
class PlanViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val locationProvider: LocationProvider,
    private val routeRepository: RouteRepository,
    private val placeSearch: PlaceSearch,
    private val reverseGeocoder: ReverseGeocoder,
    private val repository: HushPathRepository? = null,
    private val currentUserIdFlow: StateFlow<String?> = SessionStore.currentUserId
) : ViewModel() {

    private val _compareState = MutableStateFlow<RouteCompareUiState>(RouteCompareUiState.Empty)
    val compareState: StateFlow<RouteCompareUiState> = _compareState.asStateFlow()

    // The route the home screen shows on its map and in its estimate. While a changed detour or option is
    // recalculated the last one stays up, so the lines and the row don't vanish and the panel doesn't jump.
    // A new start or destination clears it, as the last one was for another trip.
    private val shownRoute = MutableStateFlow<RouteComparison?>(null)

    val savedPlaces: StateFlow<List<SavedPlace>> = currentUserIdFlow
        .flatMapLatest { userId ->
            if (userId != null && repository != null) {
                repository.getSavedPlaces(userId).map { entities ->
                    entities.map { it.toSavedPlace() }
                }
            } else {
                flowOf(emptyList())
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val uiState: StateFlow<PlanUiState> = combine(savedPlaces, shownRoute) { places, route ->
        PlanUiState.Success(savedPlaces = places, estimate = route?.toEstimate(), route = route)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, PlanUiState.Success(savedPlaces = emptyList(), estimate = null))

    fun saveSavedPlace(name: String, place: Place, iconResName: String = "ic_location_on") {
        val userId = currentUserIdFlow.value ?: return
        val point = place.point ?: return
        val repo = repository ?: return
        viewModelScope.launch {
            repo.insertSavedPlace(
                SavedPlaceEntity(
                    userId = userId,
                    name = name.ifBlank { place.name },
                    address = place.name,
                    latitude = point.lat,
                    longitude = point.lng,
                    iconResName = iconResName
                )
            )
        }
    }

    fun deleteSavedPlace(savedPlace: SavedPlace) {
        val repo = repository ?: return
        viewModelScope.launch {
            repo.deleteSavedPlace(savedPlace.id)
        }
    }

    // Bumped by retryCompare so the same request runs again.
    private val attempt = MutableStateFlow(0)

    // Set while a walk is rerouted from where it left its route. Not part of the trip choices: it is dropped
    // when the walk ends or the trip changes, so the planned start is never lost.
    private val walkOrigin = MutableStateFlow<RoutePoint?>(null)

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
            combine(choices, routeOrigin, attempt, walkOrigin) { choices, origin, attempt, walkOrigin ->
                RouteRequest(
                    start = choices.start,
                    deviceOrigin = if (choices.start == null) origin else null,
                    destination = choices.destination,
                    detour = choices.detour,
                    sensoryOptions = choices.sensoryOptions,
                    attempt = attempt,
                    walkOrigin = walkOrigin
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

    private val _search = MutableStateFlow(PlaceSearchUiState())

    /** Suggestions for what the user is typing in one of the search boxes. */
    val search: StateFlow<PlaceSearchUiState> = _search.asStateFlow()

    // Null when no search is wanted. A new value cancels the search still running.
    private val searchRequest = MutableStateFlow<SearchRequest?>(null)

    // The suggestion being looked up. Kept after a failure, so retrySearch can look it up again.
    private var pick: Pair<SearchTarget, PlaceSuggestion>? = null

    private var resolveJob: Job? = null

    init {
        viewModelScope.launch {
            searchRequest.collectLatest { request ->
                if (request == null) return@collectLatest
                if (request.query.length < MIN_SEARCH_LENGTH) {
                    _search.value = PlaceSearchUiState(request.target)
                    return@collectLatest
                }
                _search.value = PlaceSearchUiState(request.target, SuggestionsUiState.Loading)
                delay(SEARCH_DEBOUNCE_MS)
                val suggestions = try {
                    SuggestionsUiState.Results(placeSearch.suggest(request.query, origin.value?.point))
                } catch (e: PlaceSearchException) {
                    SuggestionsUiState.Error(e.toSearchFailure())
                }
                _search.value = PlaceSearchUiState(request.target, suggestions)
            }
        }
    }

    /** Looks for places matching [query], to fill in the search box for [target]. */
    fun searchPlaces(target: SearchTarget, query: String) {
        stopPick()
        // Trimmed, so the space typed between words keeps the search under way instead of starting the same one.
        searchRequest.value = SearchRequest(target, query.trim(), searchRequest.value?.attempt ?: 0)
    }

    /** Asks again for what failed: the suggestions, or where the picked suggestion is. */
    fun retrySearch() {
        pick?.let { (target, suggestion) -> return pickSuggestion(target, suggestion) }
        val request = searchRequest.value ?: return
        searchRequest.value = request.copy(attempt = request.attempt + 1)
    }

    /** Stops searching and drops the suggestions, such as when the user closes the search box. */
    fun clearSearch() {
        stopPick()
        searchRequest.value = null
        _search.value = PlaceSearchUiState()
    }

    /** Makes [suggestion] the destination or start for [target], once its location is found. */
    fun pickSuggestion(target: SearchTarget, suggestion: PlaceSuggestion) {
        stopPick()
        // Newer than a map tap for the same box still being named, which would otherwise replace it if named first.
        taps.remove(target)?.cancel()
        pick = target to suggestion
        // Stops the search under way, so its answer can't replace the suggestions shown while this resolves.
        searchRequest.value = null
        _search.value = PlaceSearchUiState(target, SuggestionsUiState.Loading)
        resolveJob = viewModelScope.launch {
            try {
                val place = placeSearch.resolve(suggestion)
                // Found, so there is nothing to retry, and choosing it below doesn't drop it as an older pick.
                pick = null
                when (target) {
                    SearchTarget.DESTINATION -> chooseDestination(place)
                    SearchTarget.START -> chooseStart(place)
                }
                _search.value = PlaceSearchUiState()
            } catch (e: PlaceSearchException) {
                _search.value = PlaceSearchUiState(target, SuggestionsUiState.Error(e.toSearchFailure()))
            }
        }
    }

    private fun stopPick() {
        resolveJob?.cancel()
        pick = null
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

    // The map taps being named, by what each will become, so choosing something else for that can drop its tap.
    private val taps = mutableMapOf<SearchTarget, Job>()

    /** Makes the spot the user tapped the destination, named by its address or [fallbackName] if it has none. */
    fun chooseDestinationAt(point: RoutePoint, fallbackName: String) =
        chooseAt(SearchTarget.DESTINATION, point, fallbackName)

    /** Makes the spot the user tapped the start, named by its address or [fallbackName] if it has none. */
    fun chooseStartAt(point: RoutePoint, fallbackName: String) =
        chooseAt(SearchTarget.START, point, fallbackName)

    // Chosen once the name is known, so the route isn't asked for twice, once under each name.
    private fun chooseAt(target: SearchTarget, point: RoutePoint, fallbackName: String) {
        taps.remove(target)?.cancel()
        taps[target] = viewModelScope.launch {
            val name = withTimeoutOrNull(NAME_LOOKUP_TIMEOUT_MS) { reverseGeocoder.nameAt(point) } ?: fallbackName
            // Named, so choosing below doesn't drop it as an older tap.
            taps.remove(target)
            val place = Place(name, point)
            when (target) {
                SearchTarget.DESTINATION -> chooseDestination(place)
                SearchTarget.START -> chooseStart(place)
            }
        }
    }

    // A new trip starts from the default route, so last trip's choice doesn't carry over.
    fun chooseDestination(place: Place) = choose(SearchTarget.DESTINATION) {
        it.copy(destination = place, route = TripChoices().route)
    }

    fun clearDestination() = choose(SearchTarget.DESTINATION) { it.copy(destination = null) }

    /** Starts the walk from [place] instead of where the user is, such as the stop they get off a train at. */
    fun chooseStart(place: Place) = choose(SearchTarget.START) { it.copy(start = place) }

    /** Goes back to starting from where the user is. */
    fun clearStart() = choose(SearchTarget.START) { it.copy(start = null) }

    // The user's own choice of start or destination, such as a saved place or a map tap, beats a suggestion
    // for it still being looked up, which would otherwise replace this choice when it's found.
    private fun choose(target: SearchTarget, change: (TripChoices) -> TripChoices) {
        if (pick?.first == target) clearSearch()
        taps.remove(target)?.cancel()
        walkOrigin.value = null
        updateChoices(change)
    }

    /**
     * Forgets the trip and anything still being looked up for it, so the next person to use the app doesn't
     * inherit it. Where the user is isn't part of the trip: it belongs to the device, not the account.
     */
    fun clearTrip() {
        clearSearch()
        // Map taps still being named, which would otherwise choose a place after this.
        taps.values.forEach { it.cancel() }
        taps.clear()
        walkOrigin.value = null
        // The route request under way is dropped with the choices it was for, and the shown route with it.
        savedStateHandle[CHOICES_KEY] = TripChoices()
    }

    fun setDetour(detour: Float) = updateChoices { it.copy(detour = detour) }

    fun setSensoryOption(option: SensoryOption, selected: Boolean) = updateChoices {
        val options = if (selected) it.sensoryOptions + option else it.sensoryOptions - option
        it.copy(sensoryOptions = options)
    }

    /** Finds a new route to the same destination from [point], for a walk that has left its route. */
    fun rerouteFrom(point: RoutePoint) {
        walkOrigin.value = point
        // A new route is wanted even if the walker is back where the last request was made from.
        attempt.update { it + 1 }
    }

    /** Goes back to routing from the planned start, once the walk the reroutes were for has ended. */
    fun endReroutes() {
        walkOrigin.value = null
    }

    /** Asks for the same route again, after a failure. */
    fun retryCompare() = attempt.update { it + 1 }

    fun selectRoute(route: RouteType) = updateChoices { it.copy(route = route) }

    private fun updateChoices(change: (TripChoices) -> TripChoices) {
        savedStateHandle[CHOICES_KEY] = change(choices.value)
    }
}
