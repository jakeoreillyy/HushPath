package ie.hushpath.app.ui.plan

import androidx.lifecycle.SavedStateHandle
import ie.hushpath.app.data.location.FallbackReason
import ie.hushpath.app.data.location.LocationProvider
import ie.hushpath.app.data.location.Origin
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
private val Work = Place("Work", SavedPlace.WORK.point)
// Not at Trinity, which shares Work's point, so a start test can tell the origin from the destination.
private val Station = Place("Pearse Station", RoutePoint(53.3434, -6.2486))
private val AtHome = Origin(SavedPlace.HOME.point)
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
        routes: FakeRouteRepository = FakeRouteRepository()
    ) = PlanViewModel(savedState, location, routes)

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
    fun startsWithSavedPlacesAndNoChoices() {
        val viewModel = newViewModel()

        val state = viewModel.uiState.value
        assertTrue(state is PlanUiState.Success)
        assertEquals(SavedPlace.entries, (state as PlanUiState.Success).savedPlaces)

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
}
