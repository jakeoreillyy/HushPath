package ie.hushpath.app.ui.plan

import androidx.lifecycle.SavedStateHandle
import ie.hushpath.app.core.DEFAULT_DETOUR
import ie.hushpath.app.core.DublinCityCentre
import ie.hushpath.app.core.Place
import ie.hushpath.app.core.RouteComparison
import ie.hushpath.app.core.RoutePoint
import ie.hushpath.app.core.RouteType
import ie.hushpath.app.core.SampleRouteComparison
import ie.hushpath.app.core.SavedPlace
import ie.hushpath.app.core.SensoryOption
import ie.hushpath.app.data.location.FallbackReason
import ie.hushpath.app.data.location.LocationProvider
import ie.hushpath.app.data.location.Origin
import ie.hushpath.app.data.places.PlaceSearch
import ie.hushpath.app.data.places.PlaceSearchException
import ie.hushpath.app.data.places.PlaceSuggestion
import ie.hushpath.app.data.places.ReverseGeocoder
import ie.hushpath.app.data.routing.RouteException
import ie.hushpath.app.data.routing.RouteRepository
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private val Trinity = Place("Trinity College", RoutePoint(53.3438, -6.2546))
private val Work = Place("Work", RoutePoint(53.3438, -6.2546))
// Not at Trinity, which shares Work's point, so a start test can tell the origin from the destination.
private val Station = Place("Pearse Station", RoutePoint(53.3434, -6.2486))
private val AtHome = Origin(RoutePoint(53.3331, -6.2489))
private val NoPermission = Origin(DublinCityCentre, FallbackReason.PERMISSION_DENIED)

/** Each lookup waits until the test answers it, so a test controls when, and in which order, they finish. */
private class FakeLocationProvider : LocationProvider {
    val lookups = mutableListOf<CompletableDeferred<Origin>>()

    override suspend fun currentOrigin(): Origin = CompletableDeferred<Origin>().also { lookups += it }.await()
}

/** Each request waits until the test answers it, so a test controls when, and in which order, they finish. */
private class FakeRouteRepository : RouteRepository {
    class Call(
        val origin: RoutePoint,
        val destination: RoutePoint,
        val detour: Float,
        val sensoryOptions: Set<SensoryOption>,
        val answer: CompletableDeferred<RouteComparison> = CompletableDeferred()
    )

    val calls = mutableListOf<Call>()

    override suspend fun compare(
        origin: RoutePoint,
        destination: RoutePoint,
        detour: Float,
        sensoryOptions: Set<SensoryOption>
    ): RouteComparison {
        val call = Call(origin, destination, detour, sensoryOptions)
        calls += call
        return call.answer.await()
    }
}

/** Each suggestion and resolve request waits until the test answers it. */
private class FakePlaceSearch : PlaceSearch {
    class Suggest(val query: String, val near: RoutePoint?) {
        val answer = CompletableDeferred<List<PlaceSuggestion>>()
    }

    val suggests = mutableListOf<Suggest>()
    val resolves = mutableListOf<Pair<PlaceSuggestion, CompletableDeferred<Place>>>()

    override suspend fun suggest(query: String, near: RoutePoint?): List<PlaceSuggestion> {
        val call = Suggest(query, near)
        suggests += call
        return call.answer.await()
    }

    override suspend fun resolve(suggestion: PlaceSuggestion): Place {
        val answer = CompletableDeferred<Place>()
        resolves += suggestion to answer
        return answer.await()
    }
}

/** Each lookup waits until the test answers it. */
private class FakeReverseGeocoder : ReverseGeocoder {
    val lookups = mutableListOf<Pair<RoutePoint, CompletableDeferred<String?>>>()

    override suspend fun nameAt(point: RoutePoint): String? =
        CompletableDeferred<String?>().also { lookups += point to it }.await()
}

private val PearseSuggestion = PlaceSuggestion(id = "pearse", title = "Pearse Station", subtitle = "Dublin 2")

private val QuickerRoute = SampleRouteComparison.copy(
    quiet = SampleRouteComparison.quiet.copy(minutes = 9)
)

// Longer than the view model's debounce, so a pending request has been sent.
private const val SETTLE_MS = 400L

@OptIn(ExperimentalCoroutinesApi::class)
class PlanViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun runCoroutinesAtOnce() = Dispatchers.setMain(dispatcher)

    @After
    fun restoreMainDispatcher() = Dispatchers.resetMain()

    private fun newViewModel(
        savedState: SavedStateHandle = SavedStateHandle(),
        location: FakeLocationProvider = FakeLocationProvider(),
        routes: FakeRouteRepository = FakeRouteRepository(),
        places: FakePlaceSearch = FakePlaceSearch(),
        names: FakeReverseGeocoder = FakeReverseGeocoder()
    ) = PlanViewModel(savedState, location, routes, places, names)

    // A view model that already knows where the user is, as the home screen would have arranged.
    private fun newViewModelAtHome(routes: FakeRouteRepository, savedState: SavedStateHandle = SavedStateHandle()): PlanViewModel {
        val location = FakeLocationProvider()
        val viewModel = newViewModel(savedState, location, routes)
        viewModel.refreshOrigin()
        location.lookups.single().complete(AtHome)
        return viewModel
    }

    // Lets the debounce pass, so any change made so far has been sent as a request.
    private fun settle() {
        dispatcher.scheduler.advanceTimeBy(SETTLE_MS)
        dispatcher.scheduler.runCurrent()
    }

    @Test
    fun withNoDestinationThereIsNoRouteAndNoEstimate() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)
        settle()

        assertEquals(RouteCompareUiState.Empty, viewModel.compareState.value)
        assertNull((viewModel.uiState.value as PlanUiState.Success).estimate)
        assertTrue(routes.calls.isEmpty())
    }

    @Test
    fun choosingADestinationLoadsThenShowsTheRoute() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)

        viewModel.chooseDestination(Work)
        assertEquals(RouteCompareUiState.Loading, viewModel.compareState.value)
        settle()

        val call = routes.calls.single()
        assertEquals(AtHome.point, call.origin)
        assertEquals(Work.point, call.destination)
        assertEquals(DEFAULT_DETOUR, call.detour)
        assertEquals(RouteCompareUiState.Loading, viewModel.compareState.value)

        call.answer.complete(SampleRouteComparison)

        assertEquals(RouteCompareUiState.Success(SampleRouteComparison), viewModel.compareState.value)
        assertEquals(SampleEstimate, (viewModel.uiState.value as PlanUiState.Success).estimate)
    }

    @Test
    fun theEstimateSaysWhenTheQuietRouteIsTheShortest() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)
        viewModel.chooseDestination(Work)
        settle()

        val shortest = SampleRouteComparison.shortest
        routes.calls.single().answer.complete(SampleRouteComparison.copy(quiet = shortest))

        assertEquals(
            RouteEstimate(shortest.minutes, shortest.distanceKm, extraMinutes = 0, isSameRoute = true),
            (viewModel.uiState.value as PlanUiState.Success).estimate
        )
    }

    @Test
    fun noRequestIsMadeUntilTheUsersLocationIsKnown() {
        val routes = FakeRouteRepository()
        val location = FakeLocationProvider()
        val viewModel = newViewModel(location = location, routes = routes)

        viewModel.chooseDestination(Work)
        settle()

        assertTrue(routes.calls.isEmpty())
        assertEquals(RouteCompareUiState.Loading, viewModel.compareState.value)

        viewModel.refreshOrigin()
        location.lookups.single().complete(NoPermission)
        settle()

        // The city centre fallback is still somewhere to start from.
        assertEquals(DublinCityCentre, routes.calls.single().origin)
    }

    @Test
    fun aDestinationWithNoLocationHasNothingToRoute() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)

        viewModel.chooseDestination(Place("Somewhere typed", point = null))
        settle()

        assertEquals(RouteCompareUiState.Empty, viewModel.compareState.value)
        assertTrue(routes.calls.isEmpty())
    }

    @Test
    fun clearingTheDestinationClearsTheRoute() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)
        viewModel.chooseDestination(Work)
        settle()
        routes.calls.single().answer.complete(SampleRouteComparison)

        viewModel.clearDestination()

        assertEquals(RouteCompareUiState.Empty, viewModel.compareState.value)
        assertNull((viewModel.uiState.value as PlanUiState.Success).estimate)
    }

    @Test
    fun draggingTheSliderMakesOneRequestWithTheFinalValue() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)
        viewModel.chooseDestination(Work)
        settle()
        routes.calls.single().answer.complete(SampleRouteComparison)

        viewModel.setDetour(1.2f)
        dispatcher.scheduler.advanceTimeBy(100)
        viewModel.setDetour(1.4f)
        dispatcher.scheduler.advanceTimeBy(100)
        viewModel.setDetour(1.8f)
        settle()

        assertEquals(2, routes.calls.size)
        assertEquals(1.8f, routes.calls.last().detour)
    }

    @Test
    fun togglingASensoryOptionRecalculates() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)
        viewModel.chooseDestination(Work)
        settle()
        routes.calls.single().answer.complete(SampleRouteComparison)

        viewModel.setSensoryOption(SensoryOption.LIT_STREETS, selected = true)
        settle()

        assertEquals(setOf(SensoryOption.LIT_STREETS), routes.calls.last().sensoryOptions)
        assertEquals(2, routes.calls.size)
    }

    @Test
    fun switchingBetweenQuietAndShortestDoesNotAskAgain() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)
        viewModel.chooseDestination(Work)
        settle()
        routes.calls.single().answer.complete(SampleRouteComparison)

        viewModel.selectRoute(RouteType.SHORTEST)
        settle()

        assertEquals(1, routes.calls.size)
        assertEquals(RouteCompareUiState.Success(SampleRouteComparison), viewModel.compareState.value)
    }

    @Test
    fun aSlowOldRequestCannotReplaceANewerOne() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)
        viewModel.chooseDestination(Work)
        settle()
        viewModel.chooseDestination(Trinity)
        settle()

        routes.calls[1].answer.complete(QuickerRoute)
        routes.calls[0].answer.complete(SampleRouteComparison)

        assertEquals(2, routes.calls.size)
        assertEquals(RouteCompareUiState.Success(QuickerRoute), viewModel.compareState.value)
    }

    @Test
    fun anOldAnswerArrivingAfterClearingIsIgnored() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)
        viewModel.chooseDestination(Work)
        settle()

        viewModel.clearDestination()
        routes.calls.single().answer.complete(SampleRouteComparison)
        settle()

        assertEquals(RouteCompareUiState.Empty, viewModel.compareState.value)
    }

    @Test
    fun anOldAnswerArrivingWhileTheSliderSettlesIsIgnored() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)
        viewModel.chooseDestination(Work)
        settle()

        viewModel.setDetour(1.9f)
        routes.calls.single().answer.complete(SampleRouteComparison)

        assertEquals(RouteCompareUiState.Loading, viewModel.compareState.value)
    }

    @Test
    fun aFailedRequestShowsAnErrorAndRetryAsksAgain() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)
        viewModel.chooseDestination(Work)
        settle()

        routes.calls.single().answer.completeExceptionally(RouteException.Network(IOException("offline")))
        assertEquals(RouteCompareUiState.Error(RouteFailure.NETWORK), viewModel.compareState.value)

        viewModel.retryCompare()
        assertEquals(RouteCompareUiState.Loading, viewModel.compareState.value)
        settle()
        assertEquals(2, routes.calls.size)
        assertEquals(Work.point, routes.calls.last().destination)

        routes.calls.last().answer.complete(SampleRouteComparison)
        assertEquals(RouteCompareUiState.Success(SampleRouteComparison), viewModel.compareState.value)
    }

    @Test
    fun aWalkIsReroutedFromWhereItIsThenPlannedFromItsStartAgain() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)
        viewModel.chooseStart(Station)
        viewModel.chooseDestination(Work)
        settle()
        routes.calls.single().answer.complete(SampleRouteComparison)
        val offRoute = RoutePoint(53.3450, -6.2500)

        viewModel.rerouteFrom(offRoute)
        settle()
        assertEquals(offRoute, routes.calls.last().origin)
        assertEquals(Work.point, routes.calls.last().destination)
        // From the same point again: a walker back where the last reroute was still gets a new route.
        viewModel.rerouteFrom(offRoute)
        settle()
        assertEquals(3, routes.calls.size)

        viewModel.endReroutes()
        settle()

        assertEquals(Station.point, routes.calls.last().origin)
    }

    @Test
    fun anUnexpectedFailureIsAnErrorToo() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)
        viewModel.chooseDestination(Work)
        settle()

        routes.calls.single().answer.completeExceptionally(IllegalStateException("boom"))

        assertEquals(RouteCompareUiState.Error(RouteFailure.OTHER), viewModel.compareState.value)
    }

    @Test
    fun noWalkingRouteIsEmptyNotAnError() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)
        viewModel.chooseDestination(Work)
        settle()

        routes.calls.single().answer.completeExceptionally(RouteException.NoRoute())

        assertEquals(RouteCompareUiState.Empty, viewModel.compareState.value)
    }

    @Test
    fun eachKindOfFailureIsTold() {
        val failures = mapOf(
            RouteException.BadKey() to RouteFailure.BAD_KEY,
            RouteException.QuotaExceeded() to RouteFailure.QUOTA,
            RouteException.Failed(500) to RouteFailure.OTHER
        )
        failures.forEach { (exception, expected) ->
            val routes = FakeRouteRepository()
            val viewModel = newViewModelAtHome(routes)
            viewModel.chooseDestination(Work)
            settle()

            routes.calls.single().answer.completeExceptionally(exception)

            assertEquals(RouteCompareUiState.Error(expected), viewModel.compareState.value)
        }
    }

    @Test
    fun aDestinationRestoredFromSavedStateIsRoutedAgain() {
        val savedState = SavedStateHandle()
        newViewModelAtHome(FakeRouteRepository(), savedState).chooseDestination(Work)
        val routes = FakeRouteRepository()

        val restored = newViewModelAtHome(routes, savedState)
        settle()

        assertEquals(Work.point, routes.calls.single().destination)
        assertEquals(RouteCompareUiState.Loading, restored.compareState.value)
    }

    @Test
    fun aScreenReopenedBeforeHomeStillFindsTheUserAndTheRoute() {
        val savedState = SavedStateHandle()
        newViewModel(savedState).chooseDestination(Work)
        val location = FakeLocationProvider()
        val routes = FakeRouteRepository()

        val restored = newViewModel(savedState, location, routes)
        restored.lookUpOriginIfMissing()
        location.lookups.single().complete(AtHome)
        settle()

        assertEquals(AtHome.point, routes.calls.single().origin)
        assertEquals(Work.point, routes.calls.single().destination)
    }

    @Test
    fun lookingUpIfMissingLeavesARunningOrFinishedLookupAlone() {
        val location = FakeLocationProvider()
        val viewModel = newViewModel(location = location)

        viewModel.refreshOrigin()
        viewModel.lookUpOriginIfMissing()
        assertEquals(1, location.lookups.size)

        location.lookups.single().complete(AtHome)
        viewModel.lookUpOriginIfMissing()
        assertEquals(1, location.lookups.size)
    }

    @Test
    fun aSmallMoveOfTheUserKeepsTheRoute() {
        val routes = FakeRouteRepository()
        val location = FakeLocationProvider()
        val viewModel = newViewModel(location = location, routes = routes)
        viewModel.refreshOrigin()
        location.lookups.last().complete(AtHome)
        viewModel.chooseDestination(Work)
        settle()
        routes.calls.single().answer.complete(SampleRouteComparison)

        // About 11 m away: the kind of wander a new fix has standing still.
        viewModel.refreshOrigin()
        location.lookups.last().complete(Origin(RoutePoint(53.3332, -6.2489)))
        settle()

        assertEquals(1, routes.calls.size)
        assertEquals(RouteCompareUiState.Success(SampleRouteComparison), viewModel.compareState.value)
    }

    @Test
    fun aRealMoveOfTheUserAsksAgain() {
        val routes = FakeRouteRepository()
        val location = FakeLocationProvider()
        val viewModel = newViewModel(location = location, routes = routes)
        viewModel.refreshOrigin()
        location.lookups.last().complete(AtHome)
        viewModel.chooseDestination(Work)
        settle()
        routes.calls.single().answer.complete(SampleRouteComparison)

        // About 220 m away.
        val moved = RoutePoint(53.3351, -6.2489)
        viewModel.refreshOrigin()
        location.lookups.last().complete(Origin(moved))
        settle()

        assertEquals(2, routes.calls.size)
        assertEquals(moved, routes.calls.last().origin)
    }

    @Test
    fun aChosenStartIsUsedInsteadOfTheUsersLocation() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)
        viewModel.chooseStart(Station)
        viewModel.chooseDestination(Work)
        settle()

        assertEquals(Station.point, routes.calls.last().origin)
        assertEquals(Work.point, routes.calls.last().destination)
    }

    @Test
    fun aChosenStartNeedsNoLocationAtAll() {
        val routes = FakeRouteRepository()
        // The lookup never finishes, as when the user is underground on a train.
        val viewModel = newViewModel(routes = routes)
        viewModel.chooseStart(Station)
        viewModel.chooseDestination(Work)
        settle()

        assertEquals(Station.point, routes.calls.single().origin)
    }

    @Test
    fun changingTheStartAsksAgain() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)
        viewModel.chooseDestination(Work)
        settle()
        routes.calls.single().answer.complete(SampleRouteComparison)

        viewModel.chooseStart(Station)
        settle()

        assertEquals(2, routes.calls.size)
        assertEquals(Station.point, routes.calls.last().origin)
    }

    @Test
    fun changingTheStartClearsTheRouteAndEstimateUntilTheNewRouteArrives() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)
        viewModel.chooseDestination(Work)
        settle()
        routes.calls.single().answer.complete(SampleRouteComparison)

        viewModel.chooseStart(Station)
        assertEquals(RouteCompareUiState.Loading, viewModel.compareState.value)
        assertNull((viewModel.uiState.value as PlanUiState.Success).route)
        assertNull((viewModel.uiState.value as PlanUiState.Success).estimate)

        settle()
        routes.calls.last().answer.complete(QuickerRoute)
        assertEquals(QuickerRoute, (viewModel.uiState.value as PlanUiState.Success).route)
        assertEquals(9, (viewModel.uiState.value as PlanUiState.Success).estimate?.minutes)
    }

    @Test
    fun clearingTheStartGoesBackToTheUsersLocation() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)
        viewModel.chooseStart(Station)
        viewModel.chooseDestination(Work)
        settle()

        viewModel.clearStart()
        settle()

        assertEquals(AtHome.point, routes.calls.last().origin)
        assertNull(viewModel.choices.value.start)
    }

    @Test
    fun theUsersMovesDoNotChangeARouteFromAChosenStart() {
        val routes = FakeRouteRepository()
        val location = FakeLocationProvider()
        val viewModel = newViewModel(location = location, routes = routes)
        viewModel.chooseStart(Station)
        viewModel.chooseDestination(Work)
        settle()
        routes.calls.single().answer.complete(SampleRouteComparison)

        viewModel.refreshOrigin()
        location.lookups.last().complete(Origin(RoutePoint(53.40, -6.30)))
        settle()

        assertEquals(1, routes.calls.size)
    }

    @Test
    fun aStartWithNoLocationHasNothingToRouteFrom() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)
        viewModel.chooseStart(Place("Somewhere typed", point = null))
        viewModel.chooseDestination(Work)
        settle()

        assertEquals(RouteCompareUiState.Empty, viewModel.compareState.value)
        assertTrue(routes.calls.isEmpty())
    }

    @Test
    fun clearingTheDestinationKeepsTheStart() {
        val viewModel = newViewModel()
        viewModel.chooseStart(Station)
        viewModel.chooseDestination(Work)

        viewModel.clearDestination()

        assertEquals(Station, viewModel.choices.value.start)
    }

    @Test
    fun theRouteAndEstimateStayUpWhileAChangedDetourIsRecalculated() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)
        viewModel.chooseDestination(Work)
        settle()
        routes.calls.single().answer.complete(SampleRouteComparison)

        viewModel.setDetour(1.8f)
        assertEquals(RouteCompareUiState.Loading, viewModel.compareState.value)
        assertEquals(SampleRouteComparison, (viewModel.uiState.value as PlanUiState.Success).route)
        assertEquals(SampleEstimate, (viewModel.uiState.value as PlanUiState.Success).estimate)

        settle()
        routes.calls.last().answer.complete(QuickerRoute)
        assertEquals(QuickerRoute, (viewModel.uiState.value as PlanUiState.Success).route)
        assertEquals(9, (viewModel.uiState.value as PlanUiState.Success).estimate?.minutes)
    }

    @Test
    fun aFailedRecalculationClearsTheRouteAndEstimate() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)
        viewModel.chooseDestination(Work)
        settle()
        routes.calls.single().answer.complete(SampleRouteComparison)

        viewModel.setDetour(1.8f)
        settle()
        routes.calls.last().answer.completeExceptionally(RouteException.NoRoute())

        assertNull((viewModel.uiState.value as PlanUiState.Success).route)
        assertNull((viewModel.uiState.value as PlanUiState.Success).estimate)
    }

    @Test
    fun originIsPublishedOnceTheLookupFinishes() {
        val location = FakeLocationProvider()
        val viewModel = newViewModel(location = location)
        assertNull(viewModel.origin.value)

        viewModel.refreshOrigin()
        location.lookups.single().complete(AtHome)

        assertEquals(AtHome, viewModel.origin.value)
    }

    @Test
    fun aSlowEarlierLookupCannotOverwriteANewerOne() {
        val location = FakeLocationProvider()
        val viewModel = newViewModel(location = location)

        viewModel.refreshOrigin()
        viewModel.refreshOrigin()
        location.lookups[1].complete(NoPermission)
        location.lookups[0].complete(AtHome)

        assertEquals(NoPermission, viewModel.origin.value)
    }

    @Test
    fun startsWithNoSavedPlacesForGuestAndNoChoices() {
        val viewModel = newViewModel()

        val state = viewModel.uiState.value
        assertTrue(state is PlanUiState.Success)
        assertEquals(emptyList<SavedPlace>(), (state as PlanUiState.Success).savedPlaces)

        val choices = viewModel.choices.value
        assertNull(choices.destination)
        assertEquals(DEFAULT_DETOUR, choices.detour)
        assertTrue(choices.sensoryOptions.isEmpty())
    }

    @Test
    fun compareDifferenceIsRounded() {
        val comparison = SampleRouteComparison

        assertEquals(3, comparison.extraMinutes)
        assertEquals(0.2f, comparison.extraKm)
    }

    @Test
    fun routeDefaultsToQuietAndCanBeSwitched() {
        val viewModel = newViewModel()
        assertEquals(RouteType.QUIET, viewModel.choices.value.route)

        viewModel.selectRoute(RouteType.SHORTEST)

        assertEquals(RouteType.SHORTEST, viewModel.choices.value.route)
    }

    @Test
    fun chooseDestinationResetsRouteToDefault() {
        val viewModel = newViewModel()
        viewModel.chooseDestination(Trinity)
        viewModel.selectRoute(RouteType.SHORTEST)

        viewModel.chooseDestination(Work)

        assertEquals(Work, viewModel.choices.value.destination)
        assertEquals(RouteType.QUIET, viewModel.choices.value.route)
    }

    @Test
    fun chooseAndClearDestination() {
        val viewModel = newViewModel()

        viewModel.chooseDestination(Trinity)
        assertEquals(Trinity, viewModel.choices.value.destination)

        viewModel.clearDestination()
        assertNull(viewModel.choices.value.destination)
    }

    @Test
    fun setDetour() {
        val viewModel = newViewModel()

        viewModel.setDetour(1.8f)

        assertEquals(1.8f, viewModel.choices.value.detour)
    }

    @Test
    fun tickAndUntickSensoryOptions() {
        val viewModel = newViewModel()

        viewModel.setSensoryOption(SensoryOption.PREFER_PARKS, selected = true)
        viewModel.setSensoryOption(SensoryOption.AVOID_STEPS, selected = true)
        viewModel.setSensoryOption(SensoryOption.PREFER_PARKS, selected = false)

        assertEquals(setOf(SensoryOption.AVOID_STEPS), viewModel.choices.value.sensoryOptions)
    }

    @Test
    fun clearingTheTripForgetsTheChoicesTheRouteAndTheSearch() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)
        viewModel.chooseStart(Station)
        viewModel.chooseDestination(Work)
        viewModel.setDetour(1.8f)
        viewModel.setSensoryOption(SensoryOption.LIT_STREETS, selected = true)
        settle()
        routes.calls.single().answer.complete(SampleRouteComparison)
        viewModel.searchPlaces(SearchTarget.DESTINATION, "Pearse")

        viewModel.clearTrip()

        assertEquals(TripChoices(), viewModel.choices.value)
        assertEquals(RouteCompareUiState.Empty, viewModel.compareState.value)
        assertNull((viewModel.uiState.value as PlanUiState.Success).route)
        assertNull((viewModel.uiState.value as PlanUiState.Success).estimate)
        assertEquals(PlaceSearchUiState(), viewModel.search.value)
    }

    @Test
    fun clearingTheTripKeepsWhereTheUserIs() {
        val viewModel = newViewModelAtHome(FakeRouteRepository())
        viewModel.chooseDestination(Work)

        viewModel.clearTrip()

        assertEquals(AtHome, viewModel.origin.value)
    }

    @Test
    fun aRouteAnsweredAfterClearingTheTripIsIgnored() {
        val routes = FakeRouteRepository()
        val viewModel = newViewModelAtHome(routes)
        viewModel.chooseDestination(Work)
        settle()

        viewModel.clearTrip()
        routes.calls.single().answer.complete(SampleRouteComparison)
        settle()

        assertEquals(RouteCompareUiState.Empty, viewModel.compareState.value)
        assertNull((viewModel.uiState.value as PlanUiState.Success).route)
    }

    @Test
    fun aMapTapNamedAfterClearingTheTripChoosesNothing() {
        val names = FakeReverseGeocoder()
        val viewModel = newViewModel(names = names)
        viewModel.chooseDestinationAt(Station.point!!, "Selected location")

        viewModel.clearTrip()
        names.lookups.single().second.complete("12 Pearse Street")

        assertNull(viewModel.choices.value.destination)
    }

    @Test
    fun aSuggestionResolvedAfterClearingTheTripChoosesNothing() {
        val places = FakePlaceSearch()
        val viewModel = newViewModel(places = places)
        viewModel.pickSuggestion(SearchTarget.DESTINATION, PearseSuggestion)

        viewModel.clearTrip()
        places.resolves.single().second.complete(Station)

        assertNull(viewModel.choices.value.destination)
        assertEquals(PlaceSearchUiState(), viewModel.search.value)
    }

    @Test
    fun clearingDestinationKeepsOtherChoices() {
        val viewModel = newViewModel()
        viewModel.setDetour(1.2f)
        viewModel.setSensoryOption(SensoryOption.LIT_STREETS, selected = true)
        viewModel.chooseDestination(Work)

        viewModel.clearDestination()

        assertEquals(1.2f, viewModel.choices.value.detour)
        assertEquals(setOf(SensoryOption.LIT_STREETS), viewModel.choices.value.sensoryOptions)
    }

    @Test
    fun choicesAreRestoredFromSavedState() {
        val savedState = SavedStateHandle()
        newViewModel(savedState).run {
            chooseDestination(Work)
            setSensoryOption(SensoryOption.LIT_STREETS, selected = true)
        }

        val restored = newViewModel(savedState)

        assertEquals(Work, restored.choices.value.destination)
        assertEquals(setOf(SensoryOption.LIT_STREETS), restored.choices.value.sensoryOptions)
    }

    @Test
    fun choicesSurviveSerialization() {
        val viewModel = newViewModel()
        viewModel.chooseStart(Station)
        viewModel.chooseDestination(Work)
        viewModel.setDetour(1.2f)
        viewModel.setSensoryOption(SensoryOption.LIT_STREETS, selected = true)
        viewModel.setSensoryOption(SensoryOption.AVOID_BUSY, selected = true)
        viewModel.setSensoryOption(SensoryOption.AVOID_BUSY, selected = false)
        val choices = viewModel.choices.value

        val bytes = ByteArrayOutputStream().also { ObjectOutputStream(it).writeObject(choices) }.toByteArray()
        val restored = ObjectInputStream(ByteArrayInputStream(bytes)).readObject()

        assertEquals(choices, restored)
    }

    private fun PlanViewModel.suggestions() = search.value.suggestions

    @Test
    fun typingTooLittleSearchesForNothing() {
        val places = FakePlaceSearch()
        val viewModel = newViewModel(places = places)

        viewModel.searchPlaces(SearchTarget.DESTINATION, "Pe")
        settle()

        assertEquals(SuggestionsUiState.Idle, viewModel.suggestions())
        assertTrue(places.suggests.isEmpty())
    }

    @Test
    fun typingSearchesAfterAPauseAndShowsTheSuggestions() {
        val places = FakePlaceSearch()
        val viewModel = newViewModel(places = places)

        viewModel.searchPlaces(SearchTarget.DESTINATION, "Pearse")
        assertEquals(SuggestionsUiState.Loading, viewModel.suggestions())
        assertTrue(places.suggests.isEmpty())
        settle()

        assertEquals("Pearse", places.suggests.single().query)
        places.suggests.single().answer.complete(listOf(PearseSuggestion))

        assertEquals(SearchTarget.DESTINATION, viewModel.search.value.target)
        assertEquals(SuggestionsUiState.Results(listOf(PearseSuggestion)), viewModel.suggestions())
    }

    @Test
    fun keepingOnTypingIsOneSearch() {
        val places = FakePlaceSearch()
        val viewModel = newViewModel(places = places)

        viewModel.searchPlaces(SearchTarget.DESTINATION, "Pea")
        viewModel.searchPlaces(SearchTarget.DESTINATION, "Pear")
        viewModel.searchPlaces(SearchTarget.DESTINATION, "Pearse")
        settle()

        assertEquals("Pearse", places.suggests.single().query)
    }

    @Test
    fun searchesFavourPlacesNearTheUser() {
        val places = FakePlaceSearch()
        val location = FakeLocationProvider()
        val viewModel = newViewModel(location = location, places = places)
        viewModel.refreshOrigin()
        location.lookups.single().complete(AtHome)

        viewModel.searchPlaces(SearchTarget.START, "Pearse")
        settle()

        assertEquals(AtHome.point, places.suggests.single().near)
    }

    @Test
    fun searchesWorkBeforeTheUserIsFound() {
        val places = FakePlaceSearch()
        val viewModel = newViewModel(places = places)

        viewModel.searchPlaces(SearchTarget.START, "Pearse")
        settle()

        assertNull(places.suggests.single().near)
    }

    @Test
    fun anOlderSearchCannotReplaceANewerOne() {
        val places = FakePlaceSearch()
        val viewModel = newViewModel(places = places)

        viewModel.searchPlaces(SearchTarget.DESTINATION, "Pearse")
        settle()
        viewModel.searchPlaces(SearchTarget.DESTINATION, "Pearse Street")
        settle()
        places.suggests[0].answer.complete(listOf(PearseSuggestion))
        assertEquals(SuggestionsUiState.Loading, viewModel.suggestions())

        places.suggests[1].answer.complete(emptyList())
        assertEquals(SuggestionsUiState.Results(emptyList()), viewModel.suggestions())
    }

    @Test
    fun aFailedSearchSaysWhyAndCanBeRetried() {
        val places = FakePlaceSearch()
        val viewModel = newViewModel(places = places)

        viewModel.searchPlaces(SearchTarget.DESTINATION, "Pearse")
        settle()
        places.suggests.single().answer.completeExceptionally(PlaceSearchException.QuotaExceeded())
        assertEquals(SuggestionsUiState.Error(SearchFailure.QUOTA), viewModel.suggestions())

        viewModel.retrySearch()
        settle()
        assertEquals(2, places.suggests.size)
        places.suggests.last().answer.complete(listOf(PearseSuggestion))
        assertEquals(SuggestionsUiState.Results(listOf(PearseSuggestion)), viewModel.suggestions())
    }

    @Test
    fun searchFailuresAreToldApart() {
        val failures = mapOf(
            PlaceSearchException.Network(IOException()) to SearchFailure.NETWORK,
            PlaceSearchException.BadKey() to SearchFailure.BAD_KEY,
            PlaceSearchException.Failed(500) to SearchFailure.OTHER
        )
        for ((exception, failure) in failures) {
            val places = FakePlaceSearch()
            val viewModel = newViewModel(places = places)
            viewModel.searchPlaces(SearchTarget.DESTINATION, "Pearse")
            settle()
            places.suggests.single().answer.completeExceptionally(exception)
            assertEquals(SuggestionsUiState.Error(failure), viewModel.suggestions())
        }
    }

    @Test
    fun clearingTheSearchDropsTheSuggestionsAndStopsTheRequest() {
        val places = FakePlaceSearch()
        val viewModel = newViewModel(places = places)
        viewModel.searchPlaces(SearchTarget.DESTINATION, "Pearse")
        settle()

        viewModel.clearSearch()
        places.suggests.single().answer.complete(listOf(PearseSuggestion))

        assertEquals(PlaceSearchUiState(), viewModel.search.value)
    }

    @Test
    fun pickingASuggestionMakesItTheDestination() {
        val places = FakePlaceSearch()
        val viewModel = newViewModel(places = places)

        viewModel.pickSuggestion(SearchTarget.DESTINATION, PearseSuggestion)
        assertEquals(SuggestionsUiState.Loading, viewModel.suggestions())
        assertNull(viewModel.choices.value.destination)

        places.resolves.single().second.complete(Station)

        assertEquals(PearseSuggestion, places.resolves.single().first)
        assertEquals(Station, viewModel.choices.value.destination)
        assertNull(viewModel.choices.value.start)
        assertEquals(PlaceSearchUiState(), viewModel.search.value)
    }

    @Test
    fun pickingASuggestionForTheStartMakesItTheStart() {
        val places = FakePlaceSearch()
        val viewModel = newViewModel(places = places)

        viewModel.pickSuggestion(SearchTarget.START, PearseSuggestion)
        places.resolves.single().second.complete(Station)

        assertEquals(Station, viewModel.choices.value.start)
        assertNull(viewModel.choices.value.destination)
    }

    @Test
    fun aSuggestionThatCannotBeResolvedChangesNothingAndSaysSo() {
        val places = FakePlaceSearch()
        val viewModel = newViewModel(places = places)

        viewModel.pickSuggestion(SearchTarget.DESTINATION, PearseSuggestion)
        places.resolves.single().second.completeExceptionally(PlaceSearchException.NotFound())

        assertNull(viewModel.choices.value.destination)
        assertEquals(SearchTarget.DESTINATION, viewModel.search.value.target)
        assertEquals(SuggestionsUiState.Error(SearchFailure.OTHER), viewModel.suggestions())
    }

    @Test
    fun aMapTapIsNamedByItsAddress() {
        val names = FakeReverseGeocoder()
        val viewModel = newViewModel(names = names)

        viewModel.chooseDestinationAt(Station.point!!, "Selected location")
        assertNull(viewModel.choices.value.destination)
        assertEquals(Station.point, names.lookups.single().first)
        names.lookups.single().second.complete("12 Pearse Street")

        assertEquals(Place("12 Pearse Street", Station.point), viewModel.choices.value.destination)
    }

    @Test
    fun aMapTapWithNoAddressKeepsTheFallbackName() {
        val names = FakeReverseGeocoder()
        val viewModel = newViewModel(names = names)

        viewModel.chooseStartAt(Station.point!!, "Selected location")
        names.lookups.single().second.complete(null)

        assertEquals(Place("Selected location", Station.point), viewModel.choices.value.start)
    }

    @Test
    fun aSlowLookupFallsBackAfterTheTimeout() {
        val names = FakeReverseGeocoder()
        val viewModel = newViewModel(names = names)

        viewModel.chooseDestinationAt(Station.point!!, "Selected location")
        dispatcher.scheduler.advanceTimeBy(2_000)
        dispatcher.scheduler.runCurrent()

        assertEquals(Place("Selected location", Station.point), viewModel.choices.value.destination)
    }

    @Test
    fun aMapTapIsOneRouteRequestNotOnePerName() {
        val routes = FakeRouteRepository()
        val names = FakeReverseGeocoder()
        val location = FakeLocationProvider()
        val viewModel = newViewModel(location = location, routes = routes, names = names)
        viewModel.refreshOrigin()
        location.lookups.single().complete(AtHome)

        viewModel.chooseDestinationAt(Station.point!!, "Selected location")
        settle()
        assertTrue(routes.calls.isEmpty())
        names.lookups.single().second.complete("12 Pearse Street")
        settle()

        assertEquals(Station.point, routes.calls.single().destination)
    }

    @Test
    fun choosingAnotherDestinationDropsAMapTapStillBeingNamed() {
        val names = FakeReverseGeocoder()
        val viewModel = newViewModel(names = names)

        viewModel.chooseDestinationAt(Station.point!!, "Selected location")
        viewModel.chooseDestination(Work)
        names.lookups.single().second.complete("12 Pearse Street")

        assertEquals(Work, viewModel.choices.value.destination)
    }

    @Test
    fun aMapTapForTheStartDoesNotDropADestinationPick() {
        val names = FakeReverseGeocoder()
        val viewModel = newViewModel(names = names)

        viewModel.chooseStartAt(Station.point!!, "Selected location")
        viewModel.chooseDestination(Work)
        names.lookups.single().second.complete("12 Pearse Street")

        assertEquals(Work, viewModel.choices.value.destination)
        assertEquals("12 Pearse Street", viewModel.choices.value.start?.name)
    }

    @Test
    fun aMapTapForTheStartDoesNotDropADestinationTapStillBeingNamed() {
        val names = FakeReverseGeocoder()
        val viewModel = newViewModel(names = names)

        viewModel.chooseDestinationAt(Station.point!!, "Selected location")
        viewModel.chooseStartAt(Work.point!!, "Selected location")
        names.lookups[0].second.complete("12 Pearse Street")
        names.lookups[1].second.complete("Grafton Street")

        assertEquals(Place("12 Pearse Street", Station.point), viewModel.choices.value.destination)
        assertEquals(Place("Grafton Street", Work.point), viewModel.choices.value.start)
    }

    @Test
    fun aPickAfterAMapTapWinsEvenIfTheTapIsNamedFirst() {
        val names = FakeReverseGeocoder()
        val places = FakePlaceSearch()
        val viewModel = newViewModel(places = places, names = names)

        viewModel.chooseDestinationAt(Station.point!!, "Selected location")
        viewModel.pickSuggestion(SearchTarget.DESTINATION, PearseSuggestion)
        names.lookups.single().second.complete("12 Pearse Street")
        places.resolves.single().second.complete(Trinity)

        assertEquals(Trinity, viewModel.choices.value.destination)
    }

    @Test
    fun typingAgainWhileAPickResolvesDropsThePick() {
        val places = FakePlaceSearch()
        val viewModel = newViewModel(places = places)
        viewModel.pickSuggestion(SearchTarget.DESTINATION, PearseSuggestion)

        viewModel.searchPlaces(SearchTarget.DESTINATION, "Trinity")
        places.resolves.single().second.complete(Station)

        assertNull(viewModel.choices.value.destination)
    }

    @Test
    fun aSpaceAfterAWordIsTheSameSearch() {
        val places = FakePlaceSearch()
        val viewModel = newViewModel(places = places)

        viewModel.searchPlaces(SearchTarget.DESTINATION, "Pearse")
        settle()
        viewModel.searchPlaces(SearchTarget.DESTINATION, "Pearse ")
        settle()

        assertEquals("Pearse", places.suggests.single().query)
    }

    @Test
    fun aPickThatFailedCanBeRetried() {
        val places = FakePlaceSearch()
        val viewModel = newViewModel(places = places)
        viewModel.pickSuggestion(SearchTarget.DESTINATION, PearseSuggestion)
        places.resolves.single().second.completeExceptionally(PlaceSearchException.Network(IOException()))
        assertEquals(SuggestionsUiState.Error(SearchFailure.NETWORK), viewModel.suggestions())

        viewModel.retrySearch()
        assertEquals(SuggestionsUiState.Loading, viewModel.suggestions())
        places.resolves.last().second.complete(Station)

        assertEquals(PearseSuggestion, places.resolves.last().first)
        assertEquals(Station, viewModel.choices.value.destination)
        assertEquals(PlaceSearchUiState(), viewModel.search.value)
    }

    @Test
    fun choosingAPlaceWhileAPickResolvesKeepsTheChoice() {
        val places = FakePlaceSearch()
        val viewModel = newViewModel(places = places)
        viewModel.pickSuggestion(SearchTarget.DESTINATION, PearseSuggestion)

        viewModel.chooseDestination(Trinity)
        assertEquals(PlaceSearchUiState(), viewModel.search.value)
        places.resolves.single().second.complete(Station)

        assertEquals(Trinity, viewModel.choices.value.destination)
    }

    @Test
    fun choosingTheStartLetsADestinationPickFinish() {
        val places = FakePlaceSearch()
        val viewModel = newViewModel(places = places)
        viewModel.pickSuggestion(SearchTarget.DESTINATION, PearseSuggestion)

        viewModel.chooseStart(Work)
        places.resolves.single().second.complete(Station)

        assertEquals(Work, viewModel.choices.value.start)
        assertEquals(Station, viewModel.choices.value.destination)
    }

    @Test
    fun clearingTheSearchDropsAPick() {
        val places = FakePlaceSearch()
        val viewModel = newViewModel(places = places)
        viewModel.pickSuggestion(SearchTarget.DESTINATION, PearseSuggestion)

        viewModel.clearSearch()
        places.resolves.single().second.complete(Station)

        assertNull(viewModel.choices.value.destination)
        assertEquals(PlaceSearchUiState(), viewModel.search.value)
    }
}
