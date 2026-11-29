package ie.hushpath.app.ui.walk

import ie.hushpath.app.core.RouteComparison
import ie.hushpath.app.core.RoutePoint
import ie.hushpath.app.core.RouteResult
import ie.hushpath.app.core.RouteType
import ie.hushpath.app.data.api.HushPathApiClient
import ie.hushpath.app.data.db.WalkHistoryEntity
import ie.hushpath.app.data.location.WalkTracker
import ie.hushpath.app.data.repository.WalkHistoryWriter
import ie.hushpath.app.ui.plan.RouteCompareUiState
import ie.hushpath.app.ui.plan.RouteFailure
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WalkRerouteTest {

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private var now = 0L
    private val tracker = WalkTracker { now }

    private val walks = object : WalkHistoryWriter {
        override suspend fun insertWalk(walk: WalkHistoryEntity) = Unit
    }
    private val client = HushPathApiClient("http://test", MockEngine { respond("", HttpStatusCode.OK) })

    private fun viewModel() = ActiveWalkViewModel(walks, client, clock = { now }, tracker = tracker)

    // About 100 m and 120 m north of the route.
    private val offRoute1 = RoutePoint(53.3509, -6.255)
    private val offRoute2 = RoutePoint(53.3511, -6.255)

    // What the plan reports, as the screen passes it on.
    private fun ActiveWalkViewModel.found(route: RouteResult, type: RouteType = RouteType.QUIET) =
        onRouteState(RouteCompareUiState.Success(RouteComparison(route, route.copy(steps = emptyList()), null)), type)

    private fun ActiveWalkViewModel.searching() = onRouteState(RouteCompareUiState.Loading, RouteType.QUIET)

    private val ActiveWalkViewModel.instruction get() = uiState.value.instruction

    private fun TestScope.collectRequests(vm: ActiveWalkViewModel): List<RoutePoint?> {
        val requests = mutableListOf<RoutePoint?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.rerouteRequests.toList(requests) }
        return requests
    }

    @Test
    fun leavingTheRouteForTwoFixesAsksForANewRouteFromThere() = runTest {
        val vm = viewModel()
        val requests = collectRequests(vm)
        vm.found(EastRoute)

        tracker.onFix(Middle, 5f)
        tracker.onFix(offRoute1, 5f)
        assertTrue(requests.isEmpty())
        tracker.onFix(offRoute2, 5f)

        assertEquals(listOf<RoutePoint?>(offRoute2), requests)
    }

    @Test
    fun aWalkerNeverOnTheRouteIsNotRerouted() = runTest {
        val vm = viewModel()
        val requests = collectRequests(vm)
        vm.found(EastRoute)

        tracker.onFix(offRoute1, 5f)
        tracker.onFix(offRoute2, 5f)

        assertTrue(requests.isEmpty())
    }

    @Test
    fun reroutingShowsWhileThePlanSearchesAndEndsWithTheNewRoute() = runTest {
        val vm = viewModel()
        vm.found(EastRoute)
        vm.triggerReroute()

        vm.searching()
        assertEquals(WalkInstruction.Rerouting, vm.instruction)
        vm.found(EastRoute.copy(minutes = 4))

        assertTrue(vm.instruction is WalkInstruction.Turn)
        assertEquals(4, vm.route.value!!.minutes)
    }

    @Test
    fun theWalkKeepsItsPlanThroughAReroute() = runTest {
        val vm = viewModel()
        vm.found(EastRoute)
        vm.triggerReroute()
        vm.searching()
        vm.found(EastRoute.copy(minutes = 4))

        assertEquals(4, vm.route.value!!.minutes)
        // Sharing and saving describe the walk as planned, not just the rest of it.
        assertEquals(EastRoute, vm.planned.value!!.quiet)
    }

    @Test
    fun aWalkBeingStoppedIsNotRerouted() = runTest {
        val vm = viewModel()
        val requests = collectRequests(vm)
        vm.found(EastRoute)
        tracker.onFix(Middle, 5f)

        vm.stopWalk(null, "Home", "Trinity")
        tracker.onFix(offRoute1, 5f)
        tracker.onFix(offRoute2, 5f)
        vm.triggerReroute()

        assertTrue(requests.isEmpty())
    }

    @Test
    fun aFailedSearchEndsTheReroutingAndKeepsTheRoute() = runTest {
        val vm = viewModel()
        vm.found(EastRoute)
        vm.triggerReroute()
        vm.searching()

        vm.onRouteState(RouteCompareUiState.Error(RouteFailure.NETWORK), RouteType.QUIET)

        assertTrue(vm.instruction is WalkInstruction.Turn)
        assertEquals(EastRoute, vm.route.value)
    }

    @Test
    fun aSecondRerouteDuringTheSearchStillEndsWithIt() = runTest {
        val vm = viewModel()
        vm.found(EastRoute)
        vm.triggerReroute()
        vm.searching()
        vm.triggerReroute()

        // No route found: the plan goes straight from searching to empty.
        vm.onRouteState(RouteCompareUiState.Empty, RouteType.QUIET)

        assertTrue(vm.instruction is WalkInstruction.Turn)
    }

    @Test
    fun theChosenRouteTypeIsTheOneFollowed() = runTest {
        val vm = viewModel()

        // The shortest route here has no steps, so there are no turns to follow on it.
        vm.found(EastRoute, RouteType.SHORTEST)

        assertNull(vm.instruction)
    }

    @Test
    fun theRerouteButtonWithoutAFixAsksAgainFromTheSameStart() = runTest {
        val vm = viewModel()
        val requests = collectRequests(vm)

        vm.triggerReroute()

        assertEquals(listOf<RoutePoint?>(null), requests)
    }

    @Test
    fun aRequestMadeWhileTheScreenIsNotListeningIsKeptForIt() = runTest {
        val vm = viewModel()
        vm.triggerReroute()

        val requests = collectRequests(vm)

        assertEquals(listOf<RoutePoint?>(null), requests)
    }

    @Test
    fun retryBeforeAnyRerouteAsksAgainFromThePlannedStart() = runTest {
        val vm = viewModel()
        val requests = collectRequests(vm)
        vm.found(EastRoute)
        tracker.onFix(Middle, 5f)

        vm.retryRoute()

        assertEquals(listOf<RoutePoint?>(null), requests)
    }

    @Test
    fun retryAfterAFailedRerouteAsksFromWhereTheWalkerIsNow() = runTest {
        val vm = viewModel()
        val requests = collectRequests(vm)
        vm.found(EastRoute)
        tracker.onFix(Middle, 5f)
        tracker.onFix(offRoute1, 5f)
        tracker.onFix(offRoute2, 5f)
        vm.searching()
        vm.onRouteState(RouteCompareUiState.Error(RouteFailure.NETWORK), RouteType.QUIET)
        // Walked on another 100 m or so while the reroute failed.
        val further = RoutePoint(53.3520, -6.255)
        tracker.onFix(further, 5f)

        vm.retryRoute()

        assertEquals(listOf<RoutePoint?>(offRoute2, further), requests)
    }

    @Test
    fun routesAreNotAskedForMoreOftenThanEveryHalfMinute() = runTest {
        val vm = viewModel()
        val requests = collectRequests(vm)
        vm.found(EastRoute)
        tracker.onFix(Middle, 5f)
        tracker.onFix(offRoute1, 5f)
        tracker.onFix(offRoute2, 5f)
        vm.found(EastRoute.copy(minutes = 9))
        // Back on the new route, then off it again straight away.
        tracker.onFix(Middle, 5f)
        tracker.onFix(offRoute1, 5f)
        tracker.onFix(offRoute2, 5f)

        assertEquals(1, requests.size)
    }
}
