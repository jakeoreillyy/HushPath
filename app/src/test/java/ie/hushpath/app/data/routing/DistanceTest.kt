package ie.hushpath.app.data.routing

import ie.hushpath.app.core.RoutePoint
import org.junit.Assert.assertEquals
import org.junit.Test

class DistanceTest {
    // About 111 m per step north, and about 67 m per step east at Dublin's latitude.
    private fun point(north: Int, east: Int) = RoutePoint(53.0 + north * 0.001, -6.0 + east * 0.001)

    @Test
    fun metersBetweenMeasuresStraightLines() {
        assertEquals(111.3, metersBetween(point(0, 0), point(1, 0)), 0.1)
        assertEquals(67.0, metersBetween(point(0, 0), point(0, 1)), 0.1)
        assertEquals(0.0, metersBetween(point(2, 3), point(2, 3)), 0.0)
    }
}
