package ie.hushpath.backend.scoring

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpeningHoursTest {

    // 1 December 2026 is a Tuesday.
    private fun tuesday(hour: Int, minute: Int = 0) = ZonedDateTime.of(2026, 12, 1, hour, minute, 0, 0, ZoneId.of("Europe/Dublin"))
    private fun saturday(hour: Int, minute: Int = 0) = tuesday(hour, minute).plusDays(4)
    private fun sunday(hour: Int, minute: Int = 0) = tuesday(hour, minute).plusDays(5)

    @Test
    fun `a typical pub's hours, with a late weekend that runs past midnight`() {
        val pub = "Mo-Th 10:30-23:30; Fr-Sa 10:30-00:30; Su 12:30-23:00"

        assertEquals(true, OpeningHours.isOpen(pub, tuesday(22, 0)))
        assertEquals(false, OpeningHours.isOpen(pub, tuesday(23, 45)))
        assertEquals(true, OpeningHours.isOpen(pub, saturday(23, 59)))
        // Saturday's hours run into the small hours of Sunday.
        assertEquals(true, OpeningHours.isOpen(pub, sunday(0, 15)))
        assertEquals(false, OpeningHours.isOpen(pub, sunday(1, 0)))
        assertEquals(false, OpeningHours.isOpen(pub, sunday(12, 0)))
    }

    @Test
    fun `days off, later rules and round the clock`() {
        assertEquals(false, OpeningHours.isOpen("Mo-Sa 18:00-02:00; Tu off", tuesday(20)))
        assertEquals(true, OpeningHours.isOpen("Mo-Su 12:00-23:00; Tu 18:00-23:00", tuesday(19)))
        assertEquals(false, OpeningHours.isOpen("Mo-Su 12:00-23:00; Tu 18:00-23:00", tuesday(13)))
        assertEquals(true, OpeningHours.isOpen("24/7", tuesday(4)))
        assertEquals(true, OpeningHours.isOpen("12:00-23:00", tuesday(15)))
        assertEquals(true, OpeningHours.isOpen("Mo-Su 12:00-23:00; PH off", tuesday(15)))
    }

    @Test
    fun `tags it can't read are unknown, not closed`() {
        assertNull(OpeningHours.isOpen("Mo-Fr 12:00-23:00, Sa 10:00-23:00", tuesday(15)))
        assertNull(OpeningHours.isOpen("sunset-sunrise", tuesday(15)))
        assertNull(OpeningHours.isOpen("Jan-Mar Mo-Fr 09:00-17:00", tuesday(15)))
        assertNull(OpeningHours.isOpen("open late", tuesday(15)))
    }
}
