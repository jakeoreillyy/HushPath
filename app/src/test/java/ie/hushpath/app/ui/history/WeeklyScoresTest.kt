package ie.hushpath.app.ui.history

import ie.hushpath.app.data.db.WalkHistoryEntity
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class WeeklyScoresTest {

    // A fixed Wednesday, so the week runs Mon 10 Nov to Sun 16 Nov 2025.
    private fun at(day: Int, hour: Int = 12): Long = Calendar.getInstance().apply {
        clear()
        set(2025, Calendar.NOVEMBER, day, hour, 0, 0)
    }.timeInMillis

    private fun walk(timestamp: Long, score: Int?) = WalkHistoryEntity(
        userId = "u", startLocation = "a", destination = "b", distanceKm = 1f,
        durationMinutes = 10, sensoryTags = "", timestamp = timestamp, score = score
    )

    private fun scores(walks: List<WalkHistoryEntity>) = weeklyScores(walks, at(12)).map { it.second }

    @Test
    fun noWalksGivesAllZeros() {
        assertEquals(List(7) { 0 }, scores(emptyList()))
    }

    @Test
    fun walksLandOnTheirWeekdayStartingMonday() {
        val result = scores(listOf(walk(at(10), 80), walk(at(12), 60), walk(at(16), 90)))

        assertEquals(listOf(80, 0, 60, 0, 0, 0, 90), result)
    }

    @Test
    fun sameDayWalksAreAveraged() {
        val result = scores(listOf(walk(at(11, hour = 8), 70), walk(at(11, hour = 18), 90)))

        assertEquals(80, result[1])
    }

    @Test
    fun averagesAreRoundedToTheNearestWholeScore() {
        val result = scores(listOf(walk(at(11), 70), walk(at(11), 91)))

        assertEquals(81, result[1])
    }

    @Test
    fun walksWithNoScoreAreLeftOutOfTheAverage() {
        val result = scores(listOf(walk(at(11), null), walk(at(11), 90), walk(at(13), null)))

        assertEquals(listOf(0, 90, 0, 0, 0, 0, 0), result)
    }

    @Test
    fun walksOutsideTheCurrentWeekAreIgnored() {
        val result = scores(listOf(walk(at(9), 50), walk(at(17), 50)))

        assertEquals(List(7) { 0 }, result)
    }

    @Test
    fun onSundayTheWeekStillStartsOnTheMondayBefore() {
        val result = weeklyScores(listOf(walk(at(10), 70), walk(at(16), 90)), at(16, hour = 20)).map { it.second }

        assertEquals(listOf(70, 0, 0, 0, 0, 0, 90), result)
    }

    @Test
    fun lateSundayWalkCountsInAWeekWhereTheClocksGoBack() {
        val original = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Dublin"))
        try {
            // Irish clocks go back on Sun 26 Oct 2025, so that week is 169 hours long.
            val lateSunday = Calendar.getInstance().apply { clear(); set(2025, Calendar.OCTOBER, 26, 23, 30, 0) }.timeInMillis
            val wednesday = Calendar.getInstance().apply { clear(); set(2025, Calendar.OCTOBER, 22, 12, 0, 0) }.timeInMillis

            assertEquals(60, weeklyScores(listOf(walk(lateSunday, 60)), wednesday)[6].second)
        } finally {
            TimeZone.setDefault(original)
        }
    }
}
