package ie.hushpath.app.ui.walk

import ie.hushpath.app.core.RouteType
import ie.hushpath.app.core.SampleRouteComparison
import ie.hushpath.app.core.SensoryOption
import ie.hushpath.app.data.location.WalkResult
import ie.hushpath.app.ui.plan.TripChoices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WalkSummaryTest {

    @Test
    fun usesTheChosenQuietRoute() {
        val choices = TripChoices(route = RouteType.QUIET)

        val summary = buildWalkSummary(choices, SampleRouteComparison)

        assertEquals(SampleRouteComparison.quiet.distanceKm, summary.distanceKm)
        assertEquals(SampleRouteComparison.quiet.minutes, summary.durationMinutes)
        assertEquals(SampleRouteComparison.quiet.score, summary.score)
    }

    @Test
    fun usesTheShortestRouteWhenThatWasChosen() {
        val choices = TripChoices(route = RouteType.SHORTEST)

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

    private val planned = WalkSummary(distanceKm = 1.1f, durationMinutes = 14, score = 82, sensoryTags = "", steps = 1467)

    @Test
    fun plannedStepsAreEstimatedFromTheRouteDistance() {
        val summary = buildWalkSummary(TripChoices(route = RouteType.QUIET), SampleRouteComparison)

        assertEquals(1467, summary.steps)
    }

    @Test
    fun aWalkWithFixesRecordsWhatWasMeasured() {
        val walked = WalkResult(hadFix = true, distanceMeters = 1500.0, durationMillis = 20 * 60_000L, steps = 2100)

        val summary = planned.withWalked(walked)

        assertEquals(1.5f, summary.distanceKm)
        assertEquals(20, summary.durationMinutes)
        assertEquals(2100, summary.steps)
        // The score belongs to the route, so it is not replaced.
        assertEquals(82, summary.score)
    }

    @Test
    fun aWalkUnderHalfAMinuteStillTakesAMinute() {
        val walked = WalkResult(hadFix = true, distanceMeters = 60.0, durationMillis = 25_000L, steps = null)

        assertEquals(1, planned.withWalked(walked).durationMinutes)
    }

    @Test
    fun stepsAreEstimatedFromTheWalkedDistanceWhenThePhoneDidNotCountThem() {
        val walked = WalkResult(hadFix = true, distanceMeters = 750.0, durationMillis = 600_000L, steps = null)

        assertEquals(1000, planned.withWalked(walked).steps)
    }

    @Test
    fun aWalkWithoutFixesKeepsThePlannedDistanceAndTime() {
        val walked = WalkResult(hadFix = false, distanceMeters = 0.0, durationMillis = 900_000L, steps = null)

        assertEquals(planned, planned.withWalked(walked))
    }

    @Test
    fun countedStepsAreKeptEvenWithoutFixes() {
        val walked = WalkResult(hadFix = false, distanceMeters = 0.0, durationMillis = 900_000L, steps = 900)

        val summary = planned.withWalked(walked)

        assertEquals(900, summary.steps)
        assertEquals(1.1f, summary.distanceKm)
    }
}
