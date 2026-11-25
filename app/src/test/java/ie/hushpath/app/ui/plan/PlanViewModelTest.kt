package ie.hushpath.app.ui.plan

import androidx.lifecycle.SavedStateHandle
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val Trinity = Place("Trinity College", RoutePoint(53.3438, -6.2546))
private val Work = Place("Work", SavedPlace.WORK.point)

class PlanViewModelTest {

    @Test
    fun startsWithSampleDataAndNoChoices() {
        val viewModel = PlanViewModel(SavedStateHandle())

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
        val viewModel = PlanViewModel(SavedStateHandle())
        assertEquals(RouteType.QUIET, viewModel.choices.value.route)

        viewModel.selectRoute(RouteType.SHORTEST)

        assertEquals(RouteType.SHORTEST, viewModel.choices.value.route)
    }

    @Test
    fun chooseDestinationResetsRouteToDefault() {
        val viewModel = PlanViewModel(SavedStateHandle())
        viewModel.chooseDestination(Trinity)
        viewModel.selectRoute(RouteType.SHORTEST)

        viewModel.chooseDestination(Work)

        assertEquals(Work, viewModel.choices.value.destination)
        assertEquals(RouteType.QUIET, viewModel.choices.value.route)
    }

    @Test
    fun chooseAndClearDestination() {
        val viewModel = PlanViewModel(SavedStateHandle())

        viewModel.chooseDestination(Trinity)
        assertEquals(Trinity, viewModel.choices.value.destination)

        viewModel.clearDestination()
        assertNull(viewModel.choices.value.destination)
    }

    @Test
    fun setDetour() {
        val viewModel = PlanViewModel(SavedStateHandle())

        viewModel.setDetour(1.8f)

        assertEquals(1.8f, viewModel.choices.value.detour)
    }

    @Test
    fun tickAndUntickSensoryOptions() {
        val viewModel = PlanViewModel(SavedStateHandle())

        viewModel.setSensoryOption(SensoryOption.PREFER_PARKS, selected = true)
        viewModel.setSensoryOption(SensoryOption.AVOID_STEPS, selected = true)
        viewModel.setSensoryOption(SensoryOption.PREFER_PARKS, selected = false)

        assertEquals(setOf(SensoryOption.AVOID_STEPS), viewModel.choices.value.sensoryOptions)
    }

    @Test
    fun clearingDestinationKeepsOtherChoices() {
        val viewModel = PlanViewModel(SavedStateHandle())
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
        PlanViewModel(savedState).run {
            chooseDestination(Work)
            setSensoryOption(SensoryOption.LIT_STREETS, selected = true)
        }

        val restored = PlanViewModel(savedState)

        assertEquals(Work, restored.choices.value.destination)
        assertEquals(setOf(SensoryOption.LIT_STREETS), restored.choices.value.sensoryOptions)
    }

    @Test
    fun choicesSurviveSerialization() {
        val viewModel = PlanViewModel(SavedStateHandle())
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
