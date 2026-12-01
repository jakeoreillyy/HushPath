package ie.hushpath.backend.ingest

import ie.hushpath.backend.geo.Area
import ie.hushpath.backend.geo.Grid
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Small made-up examples in each source's real format.
class FeedParsingTest {

    private val area = Area(53.30, -6.30, 53.36, -6.20)

    private fun line(vararg points: Pair<Double, Double>) = points.joinToString(",", "[", "]") { """{"lat":${it.first},"lon":${it.second}}""" }

    @Test
    fun `OpenStreetMap ways become street cells with their class, lighting, steps, green space and works`() {
        val primary = line(53.3300 to -6.2700, 53.3300 to -6.2600)
        val elements = Json.parseToJsonElement(
            """[
              {"type":"way","id":1,"tags":{"highway":"primary","maxspeed":"60","lanes":"4","lit":"yes"},"geometry":$primary},
              {"type":"way","id":2,"tags":{"highway":"footway","lit":"no"},"geometry":${line(53.3320 to -6.2500, 53.3330 to -6.2500)}},
              {"type":"way","id":3,"tags":{"highway":"steps"},"geometry":${line(53.3400 to -6.2400, 53.3402 to -6.2400)}},
              {"type":"way","id":4,"tags":{"leisure":"park"},"geometry":${line(53.3315 to -6.2510, 53.3335 to -6.2510, 53.3335 to -6.2490, 53.3315 to -6.2490, 53.3315 to -6.2510)}},
              {"type":"way","id":5,"tags":{"landuse":"construction"},"geometry":${line(53.3500 to -6.2300, 53.3505 to -6.2300, 53.3505 to -6.2290, 53.3500 to -6.2290, 53.3500 to -6.2300)}},
              {"type":"way","id":6,"tags":{"highway":"motorway"},"geometry":${line(53.3450 to -6.2900, 53.3450 to -6.2800)}},
              {"type":"node","id":7,"lat":53.3301,"lon":-6.2650,"tags":{"amenity":"pub","opening_hours":"Mo-Su 12:00-23:30"}}
            ]"""
        ).jsonArray
        val builder = StreetsBuilder(area)
        builder.add(elements)
        builder.add(elements) // the same ways again from a neighbouring tile
        val streets = builder.build()

        val road = streets.cells.getValue(Grid.cellOf(53.3300, -6.2650))
        assertEquals("primary", road.roadClass)
        assertEquals(60, road.maxSpeedKmh)
        assertEquals(4, road.lanes)
        assertEquals(true, road.lit)
        assertEquals(0.0, road.greenShare!!, 1e-9)

        val footway = streets.cells.getValue(Grid.cellOf(53.3325, -6.2500))
        assertNull(footway.roadClass)
        assertEquals(false, footway.lit)
        assertTrue("footway green share ${footway.greenShare}", footway.greenShare!! > 0.8)

        assertTrue(streets.cells.getValue(Grid.cellOf(53.3401, -6.2400)).steps)
        assertTrue(streets.cells.getValue(Grid.cellOf(53.35025, -6.2295)).construction)
        val motorway = streets.cells.getValue(Grid.cellOf(53.3450, -6.2850))
        assertFalse(motorway.walkable)
        assertNull(motorway.lit)

        assertEquals(1, streets.venues.size)
        assertEquals("n7", streets.venues.single().osmId)
    }

    @Test
    fun `a park mapped as a multipolygon relation counts as green`() {
        val north = line(53.3315 to -6.2510, 53.3335 to -6.2510, 53.3335 to -6.2490)
        val south = line(53.3335 to -6.2490, 53.3315 to -6.2490, 53.3315 to -6.2510)
        val elements = Json.parseToJsonElement(
            """[
              {"type":"relation","id":9,"tags":{"leisure":"park","type":"multipolygon"},
               "members":[{"type":"way","ref":1,"role":"outer","geometry":$north},{"type":"way","ref":2,"role":"outer","geometry":$south}]},
              {"type":"way","id":3,"tags":{"highway":"footway"},"geometry":${line(53.3320 to -6.2500, 53.3330 to -6.2500)}}
            ]"""
        ).jsonArray
        val streets = StreetsBuilder(area).apply { add(elements) }.build()

        assertTrue(streets.cells.getValue(Grid.cellOf(53.3325, -6.2500)).greenShare!! > 0.8)
    }

    @Test
    fun `a relation's outer ways are joined into a ring, and speed limits are read in any unit`() {
        val rings = StreetsBuilder.joinRings(listOf(listOf(0.0 to 0.0, 0.0 to 1.0, 1.0 to 1.0), listOf(0.0 to 0.0, 1.0 to 0.0, 1.0 to 1.0)))

        assertEquals(1, rings.size)
        assertEquals(rings.single().first(), rings.single().last())
        assertEquals(50, StreetsBuilder.maxSpeedKmh("50"))
        assertEquals(48, StreetsBuilder.maxSpeedKmh("30 mph"))
        assertNull(StreetsBuilder.maxSpeedKmh("IE:urban"))
    }

    @Test
    fun `timetables become trips per hour of the week on the cells a route passes`() {
        val files = mapOf(
            "calendar.txt" to "service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date\nwk,1,1,1,1,1,0,0,20260101,20271231",
            "calendar_dates.txt" to "service_id,date,exception_type\nwk,20261208,2",
            "trips.txt" to "route_id,service_id,trip_id,shape_id\nr,wk,early,s\nr,wk,late,s",
            "shapes.txt" to "shape_id,shape_pt_lat,shape_pt_lon,shape_pt_sequence\ns,53.3300,-6.2600,1\ns,53.3310,-6.2600,2",
            "stop_times.txt" to "trip_id,arrival_time,departure_time,stop_id,stop_sequence\nearly,08:15:00,08:15:00,a,1\nearly,08:20:00,08:20:00,b,2\nlate,25:10:00,25:10:00,a,1"
        )
        // Monday 7 December 2026, with Tuesday 8th taken out by calendar_dates.
        val week = TransitFeed.weekStarting(LocalDate.of(2026, 12, 7))
        val cells = TransitBuilder(area, week).build { name -> files[name]?.reader()?.buffered() }

        val trips = cells.getValue(Grid.cellOf(53.3305, -6.2600))
        assertEquals(1, trips[0 * 24 + 8])   // Monday 08:00
        assertEquals(0, trips[1 * 24 + 8])   // Tuesday: no service that day
        assertEquals(1, trips[2 * 24 + 8])   // Wednesday
        assertEquals(1, trips[1 * 24 + 1])   // Monday's 25:10 trip runs at 01:10 on Tuesday
        assertEquals(8, trips.sum())         // 4 days × 2 trips
    }

    @Test
    fun `SCATS detector volumes add up per junction and average by hour of the week`() {
        val csv = """
            End_Time,Region,Site,Detector,Sum_Volume,Avg_Volume,Weighted_Avg,Weighted_Var,Weighted_Std_Dev
            2025-12-01 09:00:00,CCITY,1,1,300,25,NULL,NULL,NULL
            2025-12-01 09:00:00,CCITY,1,2,200,16,NULL,NULL,NULL
            2025-12-08 09:00:00,CCITY,1,1,700,58,NULL,NULL,NULL
            2025-12-01 09:00:00,CCITY,2,1,0,0,NULL,NULL,NULL
            2025-12-08 09:00:00,CCITY,2,1,0,0,NULL,NULL,NULL
        """.trimIndent()
        val profiles = TrafficProfiles.fromVolumes(csv.reader().buffered())

        // Both are Mondays; the hour ending 09:00 is 08:00-09:00. Site 2 never counted a vehicle.
        assertEquals(setOf("1"), profiles.keys)
        assertEquals((500 + 700) / 2, profiles.getValue("1")[8])
    }

    @Test
    fun `the newest SCATS month is chosen by the month in its name`() {
        fun file(name: String) = CkanResource(name, "zip", "https://example.org/$name", "")
        val newest = TrafficFeed.newestMonth(listOf(file("SCATS Volumes Nov 2025"), file("SCATS Volumes Dec 2025"), file("SCATS Volumes Jan 2025")))

        assertEquals("SCATS Volumes Dec 2025", newest!!.name)
    }

    @Test
    fun `footfall counts use the totals, and counters that aren't quiet before dawn are dropped`() {
        val header = "Time,Henry st,Henry st IN,Henry st OUT,Broken st,Broken st Pedestrians IN,Broken st Pedestrians OUT,Dead st,Dead st IN,Dead st OUT"
        val rows = (0 until 48).map { i ->
            val hour = i % 24
            val day = 1 + i / 24
            val henry = if (hour in 10..18) 900 else 50
            val broken = if (hour in 2..6) 5000 else 10
            val dead = if (hour == 3) 2 else 0
            "0$day/12/2026 ${"%02d".format(hour)}:00,$henry,${henry / 2},${henry / 2},$broken,0,0,$dead,0,0"
        }
        val profiles = FootfallProfiles.fromCounts((listOf(header) + rows).joinToString("\n").reader().buffered())

        assertEquals(setOf("Henry st"), profiles.keys)
        // 1 December 2026 is a Tuesday.
        assertEquals(900, profiles.getValue("Henry st")[1 * 24 + 14])

        val places = mapOf("Henry st" to (53.349 to -6.261), "Capel st" to (53.348 to -6.269))
        assertEquals("Henry st", FootfallProfiles.locate("Henry st", places)!!.first)
        assertEquals("Capel st", FootfallProfiles.locate("Capel st (counter moved)", places)!!.first)
        assertNull(FootfallProfiles.locate("Elsewhere", places))
    }

    @Test
    fun `Sonitus monitors in service are kept and spares, former sites and replaced originals are not`() {
        val list = Json.parseToJsonElement(
            """[
              {"serial_number":"01509","label":"Noise 17","location":"Strand Road","latitude":"53.33","longitude":"-6.21","last_calibrated":"2025-01-01"},
              {"serial_number":"10.1.1.7","label":"Noise 7","location":"Woodstock Gardens","latitude":"53.32","longitude":"-6.25","last_calibrated":"2021-01-01"},
              {"serial_number":"01534","label":"Noise 14","location":"Woodstock Gardens Temp replacement","latitude":"53.32","longitude":"-6.25","last_calibrated":"2025-01-01"},
              {"serial_number":"01530","label":"Noise 19 Spare","location":"In Office","latitude":"53.34","longitude":"-6.26","last_calibrated":"2022-01-01"},
              {"serial_number":"TNT1088","label":"Former Local Air 6","location":"Formerly Walkinstown Library","latitude":"53.31","longitude":"-6.32"},
              {"serial_number":"DCC-AQ69","label":"National Air 69","location":"Pearse Street","latitude":"53.344","longitude":"-6.247"}
            ]"""
        ).jsonArray
        val monitors = MonitorsFeed.usableMonitors(list)

        assertEquals(listOf("01509", "01534", "DCC-AQ69"), monitors.map { it.serial })
        assertEquals(listOf("noise", "noise", "air"), monitors.map { it.kind })
        assertArrayEquals(doubleArrayOf(53.344, -6.247), doubleArrayOf(monitors.last().lat, monitors.last().lng), 1e-9)
    }
}
