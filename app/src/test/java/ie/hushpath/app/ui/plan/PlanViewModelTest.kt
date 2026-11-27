package ie.hushpath.app.ui.plan

import androidx.lifecycle.SavedStateHandle
import ie.hushpath.app.data.location.FallbackReason
import ie.hushpath.app.data.location.LocationProvider
import ie.hushpath.app.data.location.Origin
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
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
private val AtHome = Origin(SavedPlace.HOME.point)
private val NoPermission = Origin(DublinCityCentre, FallbackReason.PERMISSION_DENIED)

/** Each lookup waits until the test answers it, so a test controls when, and in which order, they finish. */
private class FakeLocationProvider : LocationProvider {
    val lookups = mutableListOf<CompletableDeferred<Origin>>()

    override suspend fun currentOrigin(): Origin = CompletableDeferred<Origin>().also { lookups += it }.await()
}

@OptIn(ExperimentalCoroutinesApi::class)
class PlanViewModelTest {

    @Before
    fun runCoroutinesAtOnce() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun restoreMainDispatcher() = Dispatchers.resetMain()

    @Test
    fun originIsPublishedOnceTheLookupFinishes() {
        val location = FakeLocationProvider()
        val viewModel = PlanViewModel(SavedStateHandle(), location)
        assertNull(viewModel.origin.value)

        viewModel.refreshOrigin()
        location.lookups.single().complete(AtHome)

        assertEquals(AtHome, viewModel.origin.value)
    }

    @Test
    fun aSlowEarlierLookupCannotOverwriteANewerOne() {
        val location = FakeLocationProvider()
        val viewModel = PlanViewModel(SavedStateHandle(), location)

        viewModel.refreshOrigin()
        viewModel.refreshOrigin()
        location.lookups[1].complete(NoPermission)
        location.lookups[0].complete(AtHome)

        assertEquals(NoPermission, viewModel.origin.value)
    }

    @Test
    fun startsWithSampleDataAndNoChoices() {
        val viewModel = PlanViewModel(SavedStateHandle(), FakeLocationProvider())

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
        val viewModel = PlanViewModel(SavedStateHandle(), FakeLocationProvider())
        assertEquals(RouteType.QUIET, viewModel.choices.value.route)

        viewModel.selectRoute(RouteType.SHORTEST)

        assertEquals(RouteType.SHORTEST, viewModel.choices.value.route)
    }

    @Test
    fun chooseDestinationResetsRouteToDefault() {
        val viewModel = PlanViewModel(SavedStateHandle(), FakeLocationProvider())
        viewModel.chooseDestination(Trinity)
        viewModel.selectRoute(RouteType.SHORTEST)

        viewModel.chooseDestination(Work)

        assertEquals(Work, viewModel.choices.value.destination)
        assertEquals(RouteType.QUIET, viewModel.choices.value.route)
    }

    @Test
    fun chooseAndClearDestination() {
        val viewModel = PlanViewModel(SavedStateHandle(), FakeLocationProvider())

        viewModel.chooseDestination(Trinity)
        assertEquals(Trinity, viewModel.choices.value.destination)

        viewModel.clearDestination()
        assertNull(viewModel.choices.value.destination)
    }

    @Test
    fun setDetour() {
        val viewModel = PlanViewModel(SavedStateHandle(), FakeLocationProvider())

        viewModel.setDetour(1.8f)

        assertEquals(1.8f, viewModel.choices.value.detour)
    }

    @Test
    fun tickAndUntickSensoryOptions() {
        val viewModel = PlanViewModel(SavedStateHandle(), FakeLocationProvider())

        viewModel.setSensoryOption(SensoryOption.PREFER_PARKS, selected = true)
        viewModel.setSensoryOption(SensoryOption.AVOID_STEPS, selected = true)
        viewModel.setSensoryOption(SensoryOption.PREFER_PARKS, selected = false)

        assertEquals(setOf(SensoryOption.AVOID_STEPS), viewModel.choices.value.sensoryOptions)
    }

    @Test
    fun clearingDestinationKeepsOtherChoices() {
        val viewModel = PlanViewModel(SavedStateHandle(), FakeLocationProvider())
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
        PlanViewModel(savedState, FakeLocationProvider()).run {
            chooseDestination(Work)
            setSensoryOption(SensoryOption.LIT_STREETS, selected = true)
        }

        val restored = PlanViewModel(savedState, FakeLocationProvider())

        assertEquals(Work, restored.choices.value.destination)
        assertEquals(setOf(SensoryOption.LIT_STREETS), restored.choices.value.sensoryOptions)
    }

    @Test
    fun choicesSurviveSerialization() {
        val viewModel = PlanViewModel(SavedStateHandle(), FakeLocationProvider())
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
