package ie.hushpath.app.ui.history

import ie.hushpath.app.data.db.WalkHistoryEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class WalkStatsTest {

    private fun walk(km: Float, minutes: Int, steps: Int?) = WalkHistoryEntity(
        userId = "u", startLocation = "a", destination = "b", distanceKm = km,
        durationMinutes = minutes, sensoryTags = "", timestamp = 0L, steps = steps
    )

    @Test
    fun noWalksIsAllZeros() {
        assertEquals(WalkStats(0, 0f, 0, 0L), walkStats(emptyList()))
    }

    @Test
    fun totalsAddUpEveryWalk() {
        val stats = walkStats(listOf(walk(1.5f, 20, 2000), walk(2.0f, 25, 2700)))

        assertEquals(2, stats.walks)
        assertEquals(3.5f, stats.distanceKm, 0.001f)
        assertEquals(45, stats.minutes)
        assertEquals(4700L, stats.steps)
    }

    @Test
    fun walksSavedBeforeStepsWereRecordedStillCountButAddNoSteps() {
        val stats = walkStats(listOf(walk(1.0f, 10, null), walk(1.0f, 10, 1300)))

        assertEquals(2, stats.walks)
        assertEquals(1300L, stats.steps)
    }
}
