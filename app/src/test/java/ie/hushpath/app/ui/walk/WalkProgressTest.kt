package ie.hushpath.app.ui.walk

import ie.hushpath.app.core.Maneuver
import ie.hushpath.app.core.RoutePoint
import ie.hushpath.app.core.RouteResult
import ie.hushpath.app.core.RouteStep
import ie.hushpath.app.data.location.TrackedWalk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// A straight walk east of about 665 m with a left turn half way along it.
internal val Start = RoutePoint(53.35, -6.26)
internal val Middle = RoutePoint(53.35, -6.255)
internal val End = RoutePoint(53.35, -6.25)

internal val EastRoute = RouteResult(
    path = listOf(Start, Middle, End),
    distanceKm = 0.665f,
    minutes = 10,
    score = 80,
    shortScore = 100,
    confidenceScore = 90,
    steps = listOf(
        RouteStep(Maneuver.STRAIGHT, "Head east on Main St", Middle),
        RouteStep(Maneuver.LEFT, "Turn left onto Side St", End)
    )
)

class WalkProgressTest {

    @Test
    fun aPointOnTheRouteIsNotOffIt() {
        val position = locateOnRoute(EastRoute.path, Middle)!!

        assertEquals(0.0, position.offRouteMeters, 1.0)
        assertEquals(332.0, position.alongMeters, 3.0)
        assertEquals(665.0, position.totalMeters, 5.0)
        assertEquals(332.0, position.remainingMeters, 3.0)
    }

    @Test
    fun distanceOffTheRouteIsTheShortestWayBackToIt() {
        // 0.0009 degrees north is about 100 m.
        val position = locateOnRoute(EastRoute.path, RoutePoint(53.3509, -6.255))!!

        assertEquals(100.0, position.offRouteMeters, 2.0)
        assertEquals(332.0, position.alongMeters, 3.0)
    }

    @Test
    fun beyondTheEndSnapsToTheEnd() {
        val position = locateOnRoute(EastRoute.path, RoutePoint(53.35, -6.24))!!

        assertEquals(0.0, position.remainingMeters, 0.5)
    }

    @Test
    fun anEmptyPathHasNoPosition() {
        assertNull(locateOnRoute(emptyList(), Start))
    }

    @Test
    fun theTurnComingUpIsTheStartOfTheNextStep() {
        val turn = nextTurn(EastRoute, 0.0)

        assertNotNull(turn)
        assertEquals(Maneuver.LEFT, turn!!.step.maneuver)
        assertEquals(332.0, turn.distanceMeters.toDouble(), 3.0)
    }

    @Test
    fun theTurnGetsCloserAsTheWalkerAdvances() {
        val turn = nextTurn(EastRoute, 300.0)!!

        assertEquals(32.0, turn.distanceMeters.toDouble(), 3.0)
    }

    @Test
    fun afterTheLastTurnThereIsNoTurnLeft() {
        assertNull(nextTurn(EastRoute, 400.0))
    }

    @Test
    fun aRouteWithoutStepsHasNoTurns() {
        assertNull(nextTurn(EastRoute.copy(steps = emptyList()), 0.0))
    }

    @Test
    fun timeLeftFollowsTheDistanceLeftAtTheRoutesPace() {
        assertEquals(10, minutesLeft(EastRoute, 665.0))
        assertEquals(5, minutesLeft(EastRoute, 332.0))
        assertEquals(0, minutesLeft(EastRoute, 0.0))
    }

    @Test
    fun beforeAnyFixTheWalkerIsAtTheStart() {
        val state = buildActiveState(EastRoute, TrackedWalk(), rerouting = false)

        assertEquals(10, state.minutesLeft)
        val turn = state.instruction as WalkInstruction.Turn
        assertEquals(Maneuver.LEFT, turn.maneuver)
        assertEquals(332.0, turn.distanceMetres.toDouble(), 3.0)
        assertEquals("Turn left onto Side St", turn.detail)
        assertNull(state.stepCount)
    }

    @Test
    fun afterTheLastTurnTheWalkerIsToldToArrive() {
        val state = buildActiveState(EastRoute, TrackedWalk(lastFix = RoutePoint(53.35, -6.2525)), false)

        assertTrue(state.instruction is WalkInstruction.Arrive)
    }

    @Test
    fun reroutingBeatsTheTurn() {
        val state = buildActiveState(EastRoute, TrackedWalk(), rerouting = true)

        assertEquals(WalkInstruction.Rerouting, state.instruction)
    }

    @Test
    fun withoutARouteNothingIsMadeUp() {
        val state = buildActiveState(null, TrackedWalk(), rerouting = false)

        assertEquals(ActiveWalkUiState(), state)
    }

    @Test
    fun countedStepsAreShownAsTheyAre() {
        val state = buildActiveState(null, TrackedWalk(lastFix = End, distanceMeters = 300.0, steps = 380), false)

        assertEquals(380, state.stepCount)
        assertEquals(false, state.stepsEstimated)
    }

    @Test
    fun stepsAreEstimatedFromTheDistanceWhenThePhoneCountsNone() {
        val state = buildActiveState(null, TrackedWalk(lastFix = End, distanceMeters = 300.0), false)

        assertEquals(400, state.stepCount)
        assertEquals(true, state.stepsEstimated)
    }
}
