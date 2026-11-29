package ie.hushpath.app.data.location

import ie.hushpath.app.core.RoutePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WalkTrackerTest {

    private var now = 0L
    private val tracker = WalkTracker { now }

    // About 11 m further north each step of 0.0001 degrees.
    private fun north(steps: Int) = RoutePoint(53.35 + steps * 0.0001, -6.26)

    @Test
    fun theFirstFixIsWhereTheWalkIs() {
        tracker.onFix(north(0), 5f)

        assertEquals(north(0), tracker.state.value.lastFix)
        assertEquals(0.0, tracker.state.value.distanceMeters, 0.0)
        assertTrue(tracker.result().hadFix)
    }

    @Test
    fun distanceAddsUpTheMoves() {
        tracker.onFix(north(0), 5f)
        now += 10_000
        tracker.onFix(north(1), 5f)
        now += 10_000
        tracker.onFix(north(3), 5f)

        assertEquals(33.4, tracker.state.value.distanceMeters, 0.5)
    }

    @Test
    fun jitterWhileStandingStillAddsNothing() {
        tracker.onFix(north(0), 5f)
        now += 2_000
        tracker.onFix(RoutePoint(53.35 + 0.00001, -6.26), 5f)

        assertEquals(0.0, tracker.state.value.distanceMeters, 0.0)
        assertEquals(north(0), tracker.state.value.lastFix)
    }

    @Test
    fun aFixWanderingWithinItsAccuracyAddsNothingUntilTheWalkerIsClearlyFurther() {
        tracker.onFix(north(0), 15f)
        now += 2_000
        tracker.onFix(north(1), 15f)
        assertEquals(0.0, tracker.state.value.distanceMeters, 0.0)

        now += 10_000
        tracker.onFix(north(2), 15f)

        // The whole way from the first fix, so the move held back is not lost.
        assertEquals(22.2, tracker.state.value.distanceMeters, 0.5)
    }

    @Test
    fun aFixThatIsNotAccurateEnoughIsIgnored() {
        tracker.onFix(north(0), 80f)

        assertNull(tracker.state.value.lastFix)
        assertFalse(tracker.result().hadFix)
    }

    @Test
    fun aJumpFasterThanAnyoneWalksMovesThePositionButNotTheDistance() {
        tracker.onFix(north(0), 5f)
        now += 1_000
        tracker.onFix(north(100), 5f)

        assertEquals(north(100), tracker.state.value.lastFix)
        assertEquals(0.0, tracker.state.value.distanceMeters, 0.0)
    }

    @Test
    fun stepsCountFromTheFirstSensorReading() {
        tracker.onStepCounter(10_000)
        assertEquals(0, tracker.state.value.steps)

        tracker.onStepCounter(10_250)
        assertEquals(250, tracker.state.value.steps)
    }

    @Test
    fun aPhoneThatRestartedMidWalkStartsCountingAgain() {
        tracker.onStepCounter(10_000)
        tracker.onStepCounter(10_100)
        tracker.onStepCounter(30)
        tracker.onStepCounter(80)

        assertEquals(50, tracker.state.value.steps)
    }

    @Test
    fun stepsAreUnknownUntilTheSensorReports() {
        assertNull(tracker.result().steps)
    }

    @Test
    fun theDurationRunsFromTheStartOfTheWalk() {
        now = 5_000
        tracker.begin()
        now = 65_000

        assertEquals(60_000L, tracker.result().durationMillis)
    }

    @Test
    fun beginForgetsThePreviousWalk() {
        tracker.onFix(north(0), 5f)
        tracker.onStepCounter(500)

        tracker.begin()

        assertEquals(TrackedWalk(), tracker.state.value)
    }

    @Test
    fun stepsAreEstimatedFromAStrideOfThreeQuartersOfAMetre() {
        assertEquals(1000, estimateSteps(750.0))
        assertEquals(0, estimateSteps(0.0))
    }
}
