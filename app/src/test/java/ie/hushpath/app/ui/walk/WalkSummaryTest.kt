package ie.hushpath.app.ui.walk

import ie.hushpath.app.ui.plan.SampleRouteComparison
import ie.hushpath.app.ui.plan.RouteType
import ie.hushpath.app.ui.plan.SensoryOption
import ie.hushpath.app.ui.plan.TripChoices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WalkSummaryTest {

    @Test
    fun usesTheChosenQuietRoute() {
        val choices = TripChoices(destination = "Grand Canal Dock", route = RouteType.QUIET)

        val summary = buildWalkSummary(choices, SampleRouteComparison)

        assertEquals(SampleRouteComparison.quiet.distanceKm, summary.distanceKm)
        assertEquals(SampleRouteComparison.quiet.minutes, summary.durationMinutes)
        assertEquals(SampleRouteComparison.quiet.score, summary.score)
    }

    @Test
    fun usesTheShortestRouteWhenThatWasChosen() {
        val choices = TripChoices(destination = "Library", route = RouteType.SHORTEST)

        val summary = buildWalkSummary(choices, SampleRouteComparison)

        assertEquals(SampleRouteComparison.shortest.distanceKm, summary.distanceKm)
        assertEquals(SampleRouteComparison.shortest.minutes, summary.durationMinutes)
        assertEquals(SampleRouteComparison.shortest.score, summary.score)
    }

    @Test
    fun sensoryTagsAreOptionNamesInAStableOrder() {
        val choices = TripChoices(sensoryOptions = setOf(SensoryOption.AVOID_BUSY, SensoryOption.AVOID_STEPS))

        val summary = buildWalkSummary(choices, SampleRouteComparison)

        assertEquals("AVOID_STEPS,AVOID_BUSY", summary.sensoryTags)
    }

    @Test
    fun sensoryTagsDecodeBackToTheirOptions() {
        val options = setOf(SensoryOption.LIT_STREETS, SensoryOption.PREFER_PARKS)

        assertEquals(options.sorted(), decodeSensoryTags(encodeSensoryTags(options)))
    }

    @Test
    fun plainTextTagsFromOlderVersionsDoNotDecode() {
        assertNull(decodeSensoryTags("Avoid Steps, Lit Streets"))
    }
}
