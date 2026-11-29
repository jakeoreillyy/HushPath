package ie.hushpath.app.ui.walk

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ie.hushpath.app.core.Maneuver
import ie.hushpath.app.core.RouteComparison
import ie.hushpath.app.core.RoutePoint
import ie.hushpath.app.core.RouteResult
import ie.hushpath.app.core.RouteType
import ie.hushpath.app.data.api.ClientShareWalkRequest
import ie.hushpath.app.data.api.HushPathApiClient
import ie.hushpath.app.data.api.SESSION_EXPIRED
import ie.hushpath.app.data.db.WalkHistoryEntity
import ie.hushpath.app.data.location.TrackedWalk
import ie.hushpath.app.data.location.WalkTracker
import ie.hushpath.app.data.location.estimateSteps
import ie.hushpath.app.data.repository.WalkHistoryWriter
import ie.hushpath.app.ui.plan.RouteCompareUiState
import kotlin.math.ceil
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// The state holds data only. The screen turns it into text with string resources
// so every label follows the app language.
sealed interface WalkInstruction {
    /** [detail] is Google's own wording, which names the street and isn't translated. */
    data class Turn(val maneuver: Maneuver, val distanceMetres: Int, val detail: String?) : WalkInstruction
    data class Arrive(val distanceMetres: Int) : WalkInstruction
    data object Rerouting : WalkInstruction
}

/** Everything is null or empty until it is measured, so the screen never shows a made-up number. */
data class ActiveWalkUiState(
    val instruction: WalkInstruction? = null,
    /** Null when there is nothing to count or estimate steps from. */
    val stepCount: Int? = null,
    /** True when [stepCount] is worked out from the distance walked, because the phone didn't count steps. */
    val stepsEstimated: Boolean = false,
    val minutesLeft: Int? = null
)

enum class ShareState { IDLE, SENDING, SHARED, FAILED, SESSION_EXPIRED }

// Further than this from the route is not just GPS drift.
private const val OFF_ROUTE_METERS = 40.0

// Fixes in a row that must be off the route before it is called lost, so one stray fix doesn't reroute.
private const val OFF_ROUTE_FIXES = 2

// A new route costs a request, so they are not asked for more often than this.
private const val MIN_REROUTE_GAP_MS = 30_000L

// A measured walk shorter than this went nowhere, such as one started by mistake, so it isn't saved.
private const val MIN_SAVED_METERS = 50.0

internal fun buildActiveState(route: RouteResult?, tracked: TrackedWalk, rerouting: Boolean): ActiveWalkUiState {
    val steps = tracked.steps ?: tracked.lastFix?.let { estimateSteps(tracked.distanceMeters) }
    val stepsEstimated = tracked.steps == null && steps != null
    if (route == null) return ActiveWalkUiState(stepCount = steps, stepsEstimated = stepsEstimated)

    // Before the first fix the walker is taken to be at the start of the route.
    val position = (tracked.lastFix ?: route.path.firstOrNull())?.let { locateOnRoute(route.path, it) }
    val remaining = position?.remainingMeters ?: (route.distanceKm * 1000.0)
    val instruction = when {
        rerouting -> WalkInstruction.Rerouting
        position == null || route.steps.isEmpty() -> null
        else -> nextTurn(route, position.alongMeters)
            ?.let { WalkInstruction.Turn(it.step.maneuver, it.distanceMeters, it.step.instruction) }
            ?: WalkInstruction.Arrive(ceil(remaining).toInt())
    }
    return ActiveWalkUiState(
        instruction = instruction,
        stepCount = steps,
        stepsEstimated = stepsEstimated,
        minutesLeft = minutesLeft(route, remaining)
    )
}

// Sharing and saving run in viewModelScope, so rotating the phone doesn't cancel them mid-request.
class ActiveWalkViewModel(
    private val walks: WalkHistoryWriter,
    private val apiClient: HushPathApiClient = HushPathApiClient.instance,
    private val clock: () -> Long = System::currentTimeMillis,
    private val tracker: WalkTracker = WalkTracker.shared
) : ViewModel() {

    private val _shareState = MutableStateFlow(ShareState.IDLE)
    val shareState: StateFlow<ShareState> = _shareState.asStateFlow()

    // True once the walk is saved and the user may leave. The screen navigates on it.
    private val _walkEnded = MutableStateFlow(false)
    val walkEnded: StateFlow<Boolean> = _walkEnded.asStateFlow()

    /** Only signed-in users have a token, so guests never see the share button. */
    val canShare: Boolean get() = apiClient.authToken != null

    // The last routes found, kept through a reroute that is loading or failed so the walk keeps its route.
    // Held here rather than in the screen, so it outlives a rotation.
    private val comparison = MutableStateFlow<RouteComparison?>(null)
    private val routeType = MutableStateFlow(RouteType.QUIET)

    /** The route being followed: the one the user chose, or the reroute that replaced it. */
    val route: StateFlow<RouteResult?> = combine(comparison, routeType) { comparison, type -> comparison?.route(type) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // The routes found when the walk began. A reroute only covers the rest of the walk, so sharing and saving
    // describe this plan instead.
    private val _planned = MutableStateFlow<RouteComparison?>(null)
    val planned: StateFlow<RouteComparison?> = _planned.asStateFlow()

    // True while the plan is looking for a route, which during a walk is a reroute or a retry of one.
    private val rerouting = MutableStateFlow(false)

    val uiState: StateFlow<ActiveWalkUiState> = combine(route, tracker.state, rerouting, ::buildActiveState)
        .stateIn(viewModelScope, SharingStarted.Eagerly, ActiveWalkUiState())

    // Where to route from, or null to ask again from the same start. The screen answers it, as the route is its.
    // A channel keeps a request made while the screen isn't collecting (during a rotation) until it is again.
    private val _rerouteRequests = Channel<RoutePoint?>(Channel.CONFLATED)
    val rerouteRequests: Flow<RoutePoint?> = _rerouteRequests.receiveAsFlow()

    private var lastRerouteAt: Long? = null

    // Set on the first stop, so confirming again (Back reopens the dialog) during the save can't save the walk
    // twice, and nothing reroutes a walk that is ending.
    private var stopping = false

    // Per route: the walker must have been on it before leaving it counts, so a start chosen far from
    // the walker (a train stop still to reach) doesn't swap the route for one from where they stand.
    private var watchedRoute: RouteResult? = null
    private var hasBeenOnRoute = false
    private var offRouteFixes = 0

    init {
        tracker.begin()
        viewModelScope.launch {
            combine(route, tracker.state) { route, tracked -> route to tracked.lastFix }
                .distinctUntilChanged()
                .collect { (route, position) -> watchRoute(route, position) }
        }
    }

    private fun watchRoute(route: RouteResult?, position: RoutePoint?) {
        if (route !== watchedRoute) {
            watchedRoute = route
            hasBeenOnRoute = false
            offRouteFixes = 0
        }
        if (route == null || position == null) return
        val off = locateOnRoute(route.path, position)?.offRouteMeters ?: return
        if (off <= OFF_ROUTE_METERS) {
            hasBeenOnRoute = true
            offRouteFixes = 0
            return
        }
        if (!hasBeenOnRoute) return
        offRouteFixes++
        val lastAt = lastRerouteAt
        val waited = lastAt == null || clock() - lastAt >= MIN_REROUTE_GAP_MS
        if (offRouteFixes >= OFF_ROUTE_FIXES && !rerouting.value && waited) requestReroute(position)
    }

    private fun requestReroute(from: RoutePoint?) {
        // Once the walk is stopping, a reroute would leave the plan routing from where it ended.
        if (stopping) return
        lastRerouteAt = clock()
        _rerouteRequests.trySend(from)
    }

    /** The reroute button: a route from where the walker is, or from the same start if that isn't known. */
    fun triggerReroute() = requestReroute(tracker.state.value.lastFix)

    /**
     * Retry on the route status: after a failed reroute, from where the walker is now rather than where the
     * reroute was asked. Before any reroute, the same route is asked for again, from the planned start.
     */
    fun retryRoute() = requestReroute(tracker.state.value.lastFix.takeIf { lastRerouteAt != null })

    /**
     * Tells the walk the plan's route [state] and which route [type] the user chose. Rerouting shows for as
     * long as the plan is searching, so it ends however the search does: a new route, none, or a failure.
     */
    fun onRouteState(state: RouteCompareUiState, type: RouteType) {
        if (state is RouteCompareUiState.Success) {
            comparison.value = state.comparison
            _planned.compareAndSet(null, state.comparison)
        }
        routeType.value = type
        rerouting.value = state is RouteCompareUiState.Loading
    }

    /** Shares the planned walk: it is shared during the walk, when what was measured is only part of it. */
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

    /**
     * Saves the walk to the history (when there is a [summary] to save and the walk went somewhere), then sets
     * [walkEnded]. The [summary] is the plan: what was measured on the walk replaces it where there is any.
     */
    fun stopWalk(summary: WalkSummary?, startName: String, destination: String) {
        if (stopping) return
        stopping = true
        // Measured now, before anything else can change it.
        val result = tracker.result()
        val walked = summary?.takeUnless { result.hadFix && result.distanceMeters < MIN_SAVED_METERS }?.withWalked(result)
        viewModelScope.launch {
            walked?.let {
                walks.insertWalk(
                    WalkHistoryEntity(
                        userId = apiClient.localUserId,
                        startLocation = startName,
                        destination = destination,
                        distanceKm = it.distanceKm,
                        durationMinutes = it.durationMinutes,
                        sensoryTags = it.sensoryTags,
                        timestamp = clock(),
                        score = it.score,
                        steps = it.steps
                    )
                )
            }
            _walkEnded.value = true
        }
    }
}
