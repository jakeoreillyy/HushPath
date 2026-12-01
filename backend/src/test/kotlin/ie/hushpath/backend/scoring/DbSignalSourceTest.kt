package ie.hushpath.backend.scoring

import ie.hushpath.backend.db.DatabaseFactory
import ie.hushpath.backend.db.DatabaseFactory.dbQuery
import ie.hushpath.backend.db.ConditionsTable
import ie.hushpath.backend.db.FeedStatusTable
import ie.hushpath.backend.db.FootfallSitesTable
import ie.hushpath.backend.db.StreetCellsTable
import ie.hushpath.backend.db.VenuesTable
import ie.hushpath.backend.geo.Grid
import ie.hushpath.backend.geo.metersBetween
import ie.hushpath.backend.ingest.FeedNames
import ie.hushpath.backend.ingest.FeedStatusStore
import ie.hushpath.backend.ingest.Profiles
import ie.hushpath.backend.ingest.replaceRows
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.sql.deleteAll
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DbSignalSourceTest {

    private val now = System.currentTimeMillis()
    private val ttls = mapOf(FeedNames.STREETS to 14.days, FeedNames.FOOTFALL to 14.days, FeedNames.CONDITIONS to 3.hours)
    // Tuesday 1 December 2026, 21:00.
    private val evening = ZonedDateTime.of(2026, 12, 1, 21, 0, 0, 0, ZoneId.of("Europe/Dublin"))

    // A made-up street for the tests: a lit footpath cell, with a primary road two cells (50 m) east of it.
    private val pathCell = Grid.cellOf(53.3300, -6.2600)
    private val path = PointDto(Grid.centreLat(pathCell), Grid.centreLng(pathCell))
    private val roadCell = Grid.key(Grid.rowOf(pathCell), Grid.colOf(pathCell) + 2)

    @Before
    fun clean() = runBlocking {
        DatabaseFactory.init()
        dbQuery {
            FeedStatusTable.deleteAll()
            ConditionsTable.deleteAll()
            StreetCellsTable.deleteAll()
            VenuesTable.deleteAll()
            FootfallSitesTable.deleteAll()
        }
        Unit
    }

    private suspend fun storeStreets() {
        val cells = listOf(
            pathCell to StreetCell(null, null, null, walkable = true, lit = true, steps = false, greenShare = 0.6, construction = false),
            roadCell to StreetCell("primary", 50, 4, walkable = true, lit = true, steps = false, greenShare = 0.0, construction = true)
        )
        replaceRows(StreetCellsTable, cells) { (key, cell) ->
            this[StreetCellsTable.cellRow] = Grid.rowOf(key)
            this[StreetCellsTable.cellCol] = Grid.colOf(key)
            this[StreetCellsTable.roadClass] = cell.roadClass
            this[StreetCellsTable.maxSpeedKmh] = cell.maxSpeedKmh
            this[StreetCellsTable.lanes] = cell.lanes
            this[StreetCellsTable.walkable] = cell.walkable
            this[StreetCellsTable.lit] = cell.lit
            this[StreetCellsTable.steps] = cell.steps
            this[StreetCellsTable.greenShare] = cell.greenShare?.toFloat()
            this[StreetCellsTable.construction] = cell.construction
        }
        val venues = listOf("n1" to "Mo-Su 12:00-23:30", "n2" to "Mo-Su 09:00-17:00", "n3" to null)
        replaceRows(VenuesTable, venues) { (id, hours) ->
            this[VenuesTable.osmId] = id
            this[VenuesTable.kind] = "pub"
            this[VenuesTable.lat] = path.lat + 0.0003
            this[VenuesTable.lng] = path.lng
            this[VenuesTable.openingHours] = hours
        }
    }

    private suspend fun storeFootfall(peopleAt21: Int) {
        val profile = IntArray(Profiles.HOURS_IN_WEEK) { 100 }.also { it[Profiles.hourOfWeek(evening)] = peopleAt21 }
        replaceRows(FootfallSitesTable, listOf(profile)) {
            this[FootfallSitesTable.siteId] = "Counter"
            this[FootfallSitesTable.lat] = path.lat + 0.0005
            this[FootfallSitesTable.lng] = path.lng
            this[FootfallSitesTable.peopleByHour] = Profiles.encode(it)
        }
    }

    @Test
    fun `before any feed has run there is no data`() = runBlocking {
        val source = DbSignalSource(Snapshot.load(ttls))

        assertFalse(source.hasData)
        assertEquals(PointInputs(), source.at(path, evening))
    }

    @Test
    fun `the street details, nearby roads, works and footfall come from the stored data`() = runBlocking {
        storeStreets()
        storeFootfall(peopleAt21 = 1_234)
        FeedStatusStore.recordSuccess(FeedNames.STREETS, 2, now)
        FeedStatusStore.recordSuccess(FeedNames.FOOTFALL, 1, now)
        val inputs = DbSignalSource(Snapshot.load(ttls)).at(path, evening)

        assertEquals(true, inputs.lit)
        assertEquals(false, inputs.steps)
        assertEquals(0.6, inputs.greenShare!!, 1e-6)
        val road = inputs.roads!!.single()
        assertEquals("primary", road.roadClass)
        assertEquals(50.0, road.distanceM, 3.0)
        assertEquals(4, road.lanes)
        assertEquals(road.distanceM, inputs.worksDistanceM!!, 1e-9)
        val people = inputs.peoplePerHour!!
        assertEquals(1_234.0, people.value, 0.0)
        assertTrue(people.typical)
        assertEquals(metersBetween(path.lat, path.lng, path.lat + 0.0005, path.lng), people.distanceM, 0.5)
        // Traffic has no feed yet, so it is unknown rather than zero.
        assertNull(inputs.vehiclesPerHour)
        assertNull(inputs.transitTripsPerHour)
    }

    @Test
    fun `a pub open now counts, a closed one doesn't, and too many unknown hours make it unknown`() = runBlocking {
        storeStreets()
        FeedStatusStore.recordSuccess(FeedNames.STREETS, 2, now)
        val inputs = DbSignalSource(Snapshot.load(ttls)).at(path, evening)

        // One open (until 23:30), one closed (shut at 17:00), one unknown: the known ones outweigh it.
        assertEquals(1, inputs.openVenueDistancesM!!.size)

        dbQuery { VenuesTable.deleteAll() }
        replaceRows(VenuesTable, listOf("n9")) {
            this[VenuesTable.osmId] = it
            this[VenuesTable.kind] = "bar"
            this[VenuesTable.lat] = path.lat
            this[VenuesTable.lng] = path.lng
            this[VenuesTable.openingHours] = null
        }
        assertNull(DbSignalSource(Snapshot.load(ttls)).at(path, evening).openVenueDistancesM)
    }

    @Test
    fun `stale data stops counting`() = runBlocking {
        storeStreets()
        FeedStatusStore.recordSuccess(FeedNames.STREETS, 2, now - 15.days.inWholeMilliseconds)
        val source = DbSignalSource(Snapshot.load(ttls))

        assertFalse(source.hasData)
        assertNull(source.at(path, evening).roads)
        assertNull(source.at(path, evening).greenShare)
    }

    @Test
    fun `data loaded fresh goes stale in memory when its time runs out`() = runBlocking {
        storeStreets()
        FeedStatusStore.recordSuccess(FeedNames.STREETS, 2, now)
        var clock = now
        val source = DbSignalSource(Snapshot.load(ttls, now)) { clock }

        assertTrue(source.hasData)
        assertNotNull(source.at(path, evening).roads)
        clock += 14.days.inWholeMilliseconds + 1.hours.inWholeMilliseconds
        assertFalse(source.hasData)
        assertNull(source.at(path, evening).roads)
    }

    @Test
    fun `a spot away from every street has no street details, but roads in earshot still count`() = runBlocking {
        storeStreets()
        FeedStatusStore.recordSuccess(FeedNames.STREETS, 2, now)
        // 40 m north of the path: further than a route point snaps to a street.
        val offStreet = PointDto(path.lat + 40.0 / 111_195, path.lng)
        val inputs = DbSignalSource(Snapshot.load(ttls)).at(offStreet, evening)

        assertNull(inputs.lit)
        assertNull(inputs.greenShare)
        assertEquals(1, inputs.roads!!.size)
    }

    private suspend fun storeConditions() {
        replaceRows(ConditionsTable, listOf(1)) {
            this[ConditionsTable.id] = it
            this[ConditionsTable.rainMmPerHour] = 1.5
            this[ConditionsTable.windKmh] = 30.0
            this[ConditionsTable.pm25] = 8.0
            this[ConditionsTable.no2] = null
        }
    }

    @Test
    fun `current rain, wind and air quality count wherever the spot is`() = runBlocking {
        storeStreets()
        storeConditions()
        FeedStatusStore.recordSuccess(FeedNames.STREETS, 2, now)
        FeedStatusStore.recordSuccess(FeedNames.CONDITIONS, 1, now)
        val inputs = DbSignalSource(Snapshot.load(ttls)).at(path, evening)

        assertEquals(1.5, inputs.rainMmPerHour!!, 1e-9)
        assertEquals(30.0, inputs.windKmh!!, 1e-9)
        assertEquals(8.0, inputs.pm25!!.value, 1e-9)
        assertFalse(inputs.pm25.typical)
        assertNull(inputs.no2)
    }

    @Test
    fun `conditions alone are not data about any route`() = runBlocking {
        storeConditions()
        FeedStatusStore.recordSuccess(FeedNames.CONDITIONS, 1, now)

        assertFalse(DbSignalSource(Snapshot.load(ttls)).hasData)
    }

    @Test
    fun `stale conditions are dropped`() = runBlocking {
        storeStreets()
        storeConditions()
        FeedStatusStore.recordSuccess(FeedNames.STREETS, 2, now)
        FeedStatusStore.recordSuccess(FeedNames.CONDITIONS, 1, now - 4.hours.inWholeMilliseconds)
        val inputs = DbSignalSource(Snapshot.load(ttls)).at(path, evening)

        assertNull(inputs.rainMmPerHour)
        assertNull(inputs.pm25)
    }
}
