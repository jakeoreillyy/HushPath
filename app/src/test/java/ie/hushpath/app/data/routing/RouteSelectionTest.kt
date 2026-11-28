package ie.hushpath.app.data.routing

import ie.hushpath.app.ui.plan.RoutePoint
import ie.hushpath.app.ui.plan.RouteReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// About 111 m per step north, and about 67 m per step east at Dublin's latitude.
private const val NORTH = 0.001
private const val EAST = 0.001

private fun point(north: Int, east: Int) = RoutePoint(53.0 + north * NORTH, -6.0 + east * EAST)

private val Straight = listOf(point(0, 0), point(1, 0), point(2, 0), point(3, 0))

// North, then a right angle east, then a right angle back north: two turns.
private val Zigzag = listOf(point(0, 0), point(1, 0), point(1, 1), point(2, 1))

// The zigzag with one more right angle: three turns.
private val Staircase = Zigzag + point(2, 2)

private fun route(path: List<RoutePoint>, meters: Int, seconds: Int = meters / 2) =
    WalkingRoute(path, meters, seconds)

class RouteSelectionTest {

    @Test
    fun aStraightPathHasNoTurns() {
        assertEquals(0, countTurns(Straight))
    }

    @Test
    fun eachRightAngleIsATurn() {
        assertEquals(2, countTurns(Zigzag))
    }

    @Test
    fun aGentleCurveIsNotATurn() {
        // Bends of about 17, 14, 11 and 8 degrees: about 50 in all, but none reaches the 45 degree limit.
        val curve = listOf(
            RoutePoint(53.000, -6.000), RoutePoint(53.001, -6.000), RoutePoint(53.002, -5.9995),
            RoutePoint(53.003, -5.9985), RoutePoint(53.004, -5.997), RoutePoint(53.005, -5.995)
        )

        assertEquals(0, countTurns(curve))
    }

    @Test
    fun pointsCloserThanTenMetresAreIgnored() {
        // A point about 4 m to the side would otherwise be two right angles.
        val jittery = listOf(point(0, 0), point(1, 0), RoutePoint(53.001, -6.0 + 0.00006), point(2, 0))

        assertEquals(0, countTurns(jittery))
    }

    @Test
    fun aWobbleAcrossDueSouthIsNotATurn() {
        // Headings jump from +180 to -180 at due south: just east of it, then just west, is a small angle.
        val wobble = listOf(point(0, 0), RoutePoint(52.999, -5.9999), RoutePoint(52.998, -6.0))

        assertEquals(0, countTurns(wobble))
    }

    @Test
    fun scoreIs100WithNoTurnsAndLosesPointsPerTurn() {
        assertEquals(100, calmnessScore(0.0))
        assertEquals(80, calmnessScore(4.0))
        assertEquals(0, calmnessScore(100.0))
    }

    @Test
    fun theShortestRouteIsTheOneWithLeastDistance() {
        val comparison = compareRoutes(listOf(route(Zigzag, 1200), route(Straight, 900)), detour = 1.0f)

        assertEquals(0.9f, comparison.shortest.distanceKm)
    }

    @Test
    fun theQuietRouteIsTheCalmerOneWithinTheDetour() {
        val comparison = compareRoutes(listOf(route(Zigzag, 900), route(Straight, 1200)), detour = 1.5f)

        assertEquals(1.2f, comparison.quiet.distanceKm)
        assertEquals(0.9f, comparison.shortest.distanceKm)
        assertEquals(Straight, comparison.quiet.path)
        assertTrue(comparison.quiet.score > comparison.shortest.score)
    }

    @Test
    fun aLongerRouteWithMoreTurnsIsNotQuieter() {
        // Fewer turns per km (1.5 against 2), but more turns in all, on twice the walk.
        val comparison = compareRoutes(listOf(route(Zigzag, 1000), route(Staircase, 2000)), detour = 2.0f)

        assertEquals(comparison.shortest, comparison.quiet)
    }

    @Test
    fun aLongerRouteWithAsManyTurnsIsNotQuieter() {
        // Listed first, so only the tie-break on distance stops it being picked.
        val comparison = compareRoutes(listOf(route(Zigzag, 1100), route(Zigzag, 900)), detour = 1.5f)

        assertEquals(comparison.shortest, comparison.quiet)
    }

    @Test
    fun aCalmerRouteBeyondTheDetourIsNotChosen() {
        val comparison = compareRoutes(listOf(route(Zigzag, 900), route(Straight, 1200)), detour = 1.2f)

        assertEquals(Zigzag, comparison.quiet.path)
    }

    @Test
    fun noDetourMeansTheQuietRouteIsTheShortest() {
        val comparison = compareRoutes(listOf(route(Zigzag, 900), route(Straight, 1200)), detour = 1.0f)

        assertEquals(comparison.shortest, comparison.quiet)
    }

    @Test
    fun aDetourBelowOneIsTreatedAsOne() {
        val comparison = compareRoutes(listOf(route(Zigzag, 900), route(Straight, 1200)), detour = 0.5f)

        assertEquals(comparison.shortest, comparison.quiet)
    }

    @Test
    fun aSingleRouteIsBothQuietAndShortestWithNoReasons() {
        val comparison = compareRoutes(listOf(route(Zigzag, 900)), detour = 2.0f)

        assertEquals(comparison.shortest, comparison.quiet)
        assertTrue(comparison.quiet.reasons.isEmpty())
        assertEquals(0, comparison.extraMinutes)
    }

    @Test
    fun theQuietRouteSaysHowMuchQuieterItIs() {
        val comparison = compareRoutes(listOf(route(Zigzag, 900), route(Straight, 1000)), detour = 1.5f)

        // Zigzag has 2 turns and Straight has none, so all of the shortest route's turns are gone.
        assertEquals(listOf<RouteReason>(RouteReason.QuieterThanShortest(100)), comparison.quiet.reasons)
    }

    @Test
    fun noReasonsAreMadeUpForDataThatDoesNotExist() {
        val comparison = compareRoutes(listOf(route(Zigzag, 900), route(Straight, 1000)), detour = 2.0f)

        assertTrue(comparison.quiet.reasons.none { it is RouteReason.AvoidsWorksZones })
        assertTrue(comparison.quiet.reasons.none { it is RouteReason.AwayFromMainRoads })
        assertNull(comparison.freshness)
    }

    @Test
    fun minutesAreRoundedAndNeverBelowOne() {
        val comparison = compareRoutes(
            listOf(route(Straight, 900, seconds = 871), route(Zigzag, 950, seconds = 10)),
            detour = 1.0f
        )

        assertEquals(15, comparison.shortest.minutes) // 14.5 minutes rounds up

        val tiny = compareRoutes(listOf(route(Straight, 20, seconds = 10)), detour = 1.0f)
        assertEquals(1, tiny.shortest.minutes)
    }

    @Test(expected = IllegalArgumentException::class)
    fun noRoutesIsRejected() {
        compareRoutes(emptyList(), detour = 1.5f)
    }

    @Test
    fun metersBetweenMeasuresStraightLines() {
        assertEquals(111.3, metersBetween(point(0, 0), point(1, 0)), 0.1)
        assertEquals(67.0, metersBetween(point(0, 0), point(0, 1)), 0.1)
        assertEquals(0.0, metersBetween(point(2, 3), point(2, 3)), 0.0)
    }
}
