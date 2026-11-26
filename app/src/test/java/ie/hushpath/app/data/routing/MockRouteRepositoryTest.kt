package ie.hushpath.app.data.routing

import ie.hushpath.app.ui.plan.DEFAULT_DETOUR
import ie.hushpath.app.ui.plan.DublinCityCentre
import ie.hushpath.app.ui.plan.RoutePoint
import ie.hushpath.app.ui.plan.SampleRouteComparison
import ie.hushpath.app.ui.plan.SensoryOption
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class MockRouteRepositoryTest {

    @Test
    fun alwaysReturnsTheSampleComparison() = runBlocking {
        val comparison = MockRouteRepository().compare(
            origin = DublinCityCentre,
            destination = RoutePoint(53.3438, -6.2546),
            detour = DEFAULT_DETOUR,
            sensoryOptions = setOf(SensoryOption.AVOID_STEPS)
        )

        assertEquals(SampleRouteComparison, comparison)
    }
}
