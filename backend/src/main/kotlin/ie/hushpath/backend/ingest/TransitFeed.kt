package ie.hushpath.backend.ingest

import ie.hushpath.backend.Settings
import ie.hushpath.backend.db.TransitCellsTable
import ie.hushpath.backend.geo.Area
import ie.hushpath.backend.geo.Grid
import java.io.BufferedReader
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.zip.ZipFile
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The National Transport Authority's GTFS timetables for every operator: how many buses, trams and trains pass each
 * cell in each hour of the coming week. A trip is counted in the hour it leaves its first stop.
 */
class TransitFeed(
    private val area: Area,
    private val gtfsUrl: String = Settings.get(GTFS_URL_SETTING) ?: DEFAULT_GTFS_URL
) : Feed {
    override val name = FeedNames.TRANSIT
    override val every = 7.days
    override val ttl = 30.days

    override suspend fun refresh(http: Http): Int {
        val zip = File.createTempFile("hushpath-gtfs", ".zip")
        try {
            http.download(gtfsUrl, zip)
            val profiles = withContext(Dispatchers.IO) {
                ZipFile(zip).use { gtfs -> TransitBuilder(area, weekStarting(nextMonday())).build { name -> gtfs.reader(name) } }
            }
            check(profiles.isNotEmpty()) { "The timetables have no trips in the area" }
            return replaceRows(TransitCellsTable, profiles.entries) { (key, trips) ->
                this[TransitCellsTable.cellRow] = Grid.rowOf(key)
                this[TransitCellsTable.cellCol] = Grid.colOf(key)
                this[TransitCellsTable.tripsByHour] = Profiles.encode(trips)
            }
        } finally {
            zip.delete()
        }
    }

    private fun ZipFile.reader(name: String): BufferedReader? = getEntry(name)?.let { getInputStream(it).bufferedReader() }

    private fun nextMonday(): LocalDate = LocalDate.now(DUBLIN).with(TemporalAdjusters.next(DayOfWeek.MONDAY))

    companion object {
        const val GTFS_URL_SETTING = "GTFS_URL"
        const val DEFAULT_GTFS_URL = "https://www.transportforireland.ie/transitData/Data/GTFS_All.zip"
        private val DUBLIN = ZoneId.of("Europe/Dublin")

        fun weekStarting(monday: LocalDate): List<LocalDate> = (0L..6L).map { monday.plusDays(it) }
    }
}

/** Builds hour-of-week trip counts per cell from GTFS files, which [open] reads by name. */
internal class TransitBuilder(private val area: Area, private val week: List<LocalDate>) {

    private class Trip(val service: String, val shape: String)

    fun build(open: (String) -> BufferedReader?): Map<Long, IntArray> {
        val runsOn = serviceDays(open)
        val trips = HashMap<String, Trip>()
        read(open, "trips.txt") { row ->
            val shape = row["shape_id"].orEmpty()
            val service = row.getValue("service_id")
            if (shape.isNotEmpty() && runsOn[service]?.isNotEmpty() == true) trips[row.getValue("trip_id")] = Trip(service, shape)
        }

        val shapes = shapesInArea(open, trips.values.mapTo(HashSet()) { it.shape })
        val departures = firstDepartures(open, trips.filterValues { it.shape in shapes }.keys)

        val byShape = HashMap<String, IntArray>()
        for ((tripId, minutes) in departures) {
            val trip = trips.getValue(tripId)
            for (day in runsOn.getValue(trip.service)) {
                val hourOfWeek = (day * 24 + minutes / 60) % Profiles.HOURS_IN_WEEK
                byShape.getOrPut(trip.shape) { IntArray(Profiles.HOURS_IN_WEEK) }[hourOfWeek]++
            }
        }

        val byCell = HashMap<Long, IntArray>()
        for ((shape, counts) in byShape) {
            for (key in Grid.cellsAlong(shapes.getValue(shape))) {
                if (!area.contains(Grid.centreLat(key), Grid.centreLng(key))) continue
                val total = byCell.getOrPut(key) { IntArray(Profiles.HOURS_IN_WEEK) }
                for (hour in counts.indices) total[hour] += counts[hour]
            }
        }
        return byCell
    }

    // The days of [week] (0 = Monday) each service runs on, from calendar.txt and its exceptions in calendar_dates.txt.
    private fun serviceDays(open: (String) -> BufferedReader?): Map<String, List<Int>> {
        val dates = HashMap<String, MutableSet<LocalDate>>()
        read(open, "calendar.txt") { row ->
            val start = LocalDate.parse(row.getValue("start_date"), DATE)
            val end = LocalDate.parse(row.getValue("end_date"), DATE)
            val days = dates.getOrPut(row.getValue("service_id")) { HashSet() }
            week.filter { it in start..end && row[WEEKDAYS[it.dayOfWeek.value - 1]] == "1" }.forEach { days += it }
        }
        read(open, "calendar_dates.txt") { row ->
            val date = LocalDate.parse(row.getValue("date"), DATE)
            if (date in week) {
                val days = dates.getOrPut(row.getValue("service_id")) { HashSet() }
                if (row["exception_type"] == "1") days += date else days -= date
            }
        }
        return dates.mapValues { (_, days) -> days.map { week.indexOf(it) } }
    }

    private fun shapesInArea(open: (String) -> BufferedReader?, wanted: Set<String>): Map<String, List<Pair<Double, Double>>> {
        val points = HashMap<String, MutableList<Triple<Int, Double, Double>>>()
        read(open, "shapes.txt") { row ->
            val shape = row.getValue("shape_id")
            if (shape in wanted) {
                points.getOrPut(shape) { mutableListOf() } +=
                    Triple(row.getValue("shape_pt_sequence").toInt(), row.getValue("shape_pt_lat").toDouble(), row.getValue("shape_pt_lon").toDouble())
            }
        }
        return points.filterValues { shape -> shape.any { area.contains(it.second, it.third) } }
            .mapValues { (_, shape) -> shape.sortedBy { it.first }.map { it.second to it.third } }
    }

    // Minutes after midnight that each trip leaves its first stop. GTFS times can pass 24:00 for trips after midnight.
    private fun firstDepartures(open: (String) -> BufferedReader?, wanted: Set<String>): Map<String, Int> {
        val first = HashMap<String, Pair<Int, Int>>()
        read(open, "stop_times.txt") { row ->
            val trip = row.getValue("trip_id")
            if (trip in wanted) {
                val sequence = row.getValue("stop_sequence").toInt()
                val time = row["departure_time"]?.takeIf { it.isNotEmpty() } ?: row["arrival_time"].orEmpty()
                if (time.isNotEmpty() && (first[trip]?.first ?: Int.MAX_VALUE) > sequence) first[trip] = sequence to minutes(time)
            }
        }
        return first.mapValues { it.value.second }
    }

    private fun minutes(time: String): Int = time.split(':').let { it[0].trim().toInt() * 60 + it[1].toInt() }

    private fun read(open: (String) -> BufferedReader?, name: String, action: (CsvRow) -> Unit) {
        open(name)?.use { Csv.forEachRow(it, action) }
    }

    private companion object {
        val DATE: DateTimeFormatter = DateTimeFormatter.BASIC_ISO_DATE
        val WEEKDAYS = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
    }
}
