package ie.hushpath.backend.ingest

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConditionsFeedTest {
    private fun json(text: String) = Json.parseToJsonElement(text)

    private val weather = json("""{"current":{"time":"2026-12-01T19:15","precipitation":0.05,"wind_speed_10m":11.9}}""")
    private val air = json("""{"current":{"time":"2026-12-01T19:00","pm2_5":2.6,"nitrogen_dioxide":13.7}}""")

    @Test
    fun `weather and air quality are read from Open-Meteo's answers`() {
        val c = ConditionsFeed.parseConditions(weather, air)!!

        assertEquals(0.05, c.rainMmPerHour!!, 1e-9)
        assertEquals(11.9, c.windKmh!!, 1e-9)
        assertEquals(2.6, c.pm25!!, 1e-9)
        assertEquals(13.7, c.no2!!, 1e-9)
    }

    @Test
    fun `one answer missing leaves the other's values`() {
        val c = ConditionsFeed.parseConditions(weather, null)!!

        assertEquals(11.9, c.windKmh!!, 1e-9)
        assertNull(c.pm25)
        assertNull(c.no2)
    }

    @Test
    fun `nulls, negatives and answers of the wrong shape give no values`() {
        val bad = json("""{"current":{"precipitation":null,"wind_speed_10m":-3,"pm2_5":"x"}}""")

        assertNull(ConditionsFeed.parseConditions(bad, json("""{"error":true,"reason":"nope"}""")))
        assertNull(ConditionsFeed.parseConditions(null, null))
    }
}
