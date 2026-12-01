package ie.hushpath.backend.ingest

import ie.hushpath.backend.db.FootfallSitesTable
import ie.hushpath.backend.geo.Area
import java.io.BufferedReader
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.time.Duration.Companion.days

/**
 * Dublin City Council's pedestrian counters: the people passing each one in a typical hour of the week, from the
 * newest file of hourly counts, placed using the council's list of counter locations.
 */
class FootfallFeed(private val area: Area) : Feed {
    override val name = FeedNames.FOOTFALL
    override val every = 7.days
    override val ttl = 120.days

    override suspend fun refresh(http: Http): Int {
        val files = Ckan(http).resources(DATASET).filter { it.format == "csv" }
        val (locationFiles, countFiles) = files.partition { "location" in it.name.lowercase() }
        val counts = countFiles.maxByOrNull { it.created } ?: error("No pedestrian count CSV found")
        val locations = locationFiles.firstNotNullOfOrNull { file ->
            FootfallProfiles.locations(http.text(file.url).reader().buffered()).takeIf { it.isNotEmpty() }
        } ?: error("No counter location list found")

        val profiles = FootfallProfiles.fromCounts(http.text(counts.url).reader().buffered())
        val rows = profiles.mapNotNull { (column, profile) ->
            FootfallProfiles.locate(column, locations)?.takeIf { area.contains(it.second.first, it.second.second) }
                ?.let { (name, point) -> Triple(name, point, profile) }
        }.distinctBy { it.first }
        check(rows.isNotEmpty()) { "No counter in ${counts.name} could be placed in the area" }
        return replaceRows(FootfallSitesTable, rows) { (name, point, profile) ->
            this[FootfallSitesTable.siteId] = name.take(128)
            this[FootfallSitesTable.lat] = point.first
            this[FootfallSitesTable.lng] = point.second
            this[FootfallSitesTable.peopleByHour] = Profiles.encode(profile)
        }
    }

    private companion object {
        const val DATASET = "dublin-city-centre-footfall-counters"
    }
}

/** Typical people per hour of the week at each pedestrian counter. */
internal object FootfallProfiles {

    private val TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
    private const val MIN_COVERAGE = 0.5
    private val inOrOut = Regex("""\s(IN|OUT)$""", RegexOption.IGNORE_CASE)

    /** Counter name (as the count files label it) to its position. */
    fun locations(reader: BufferedReader): Map<String, Pair<Double, Double>> {
        val places = HashMap<String, Pair<Double, Double>>()
        Csv.forEachRow(reader) { row ->
            val name = row["Eco-Visio Oupput"] ?: row["Eco-Visio Output"]
            val lat = row["Latitude"]?.toDoubleOrNull()
            val lng = row["Longitude"]?.toDoubleOrNull()
            if (!name.isNullOrBlank() && lat != null && lng != null) places[name] = lat to lng
        }
        return places
    }

    /** The location for a count column: an exact name match, or a location name the column starts with. */
    fun locate(column: String, locations: Map<String, Pair<Double, Double>>): Pair<String, Pair<Double, Double>>? =
        locations[column]?.let { column to it }
            ?: locations.entries.filter { column.startsWith(it.key) }.maxByOrNull { it.key.length }?.let { it.key to it.value }

    /**
     * Each counter has a total column and IN and OUT columns; only the totals are used. A counter is left out when it
     * reported in under half the hours, or when its early afternoons aren't clearly busier than its small hours
     * (4-6 am) — true of every city street — as its counts then can't be trusted.
     */
    fun fromCounts(reader: BufferedReader): Map<String, IntArray> {
        val header = Csv.header(reader)
        val timeColumn = header.indexOfFirst { it.equals("Time", ignoreCase = true) }
        check(timeColumn >= 0) { "The count file has no Time column" }
        val totals = header.withIndex().filter { (i, name) -> i != timeColumn && name.isNotBlank() && !inOrOut.containsMatchIn(name) }

        val counts = totals.associate { it.value to HashMap<Long, Int>() }
        var rows = 0
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isBlank()) continue
            val values = Csv.split(line)
            val time = runCatching { LocalDateTime.parse(values[timeColumn], TIME) }.getOrNull() ?: continue
            val hourKey = time.toEpochSecond(ZoneOffset.UTC) / 3600
            rows++
            for ((i, name) in totals) values.getOrNull(i)?.toDoubleOrNull()?.let { counts.getValue(name)[hourKey] = it.toInt() }
        }
        return counts.filterValues { hours -> hours.size >= rows * MIN_COVERAGE && quietBeforeDawn(hours) }
            .mapValues { (_, hours) -> TrafficProfiles.averageByHourOfWeek(hours) }
    }

    /** The small hours may have at most this share of the early afternoon's people. */
    private const val MAX_NIGHT_SHARE = 0.3

    private fun quietBeforeDawn(byEpochHour: Map<Long, Int>): Boolean {
        val byHourOfDay: Map<Int, List<Int>> = byEpochHour.entries.groupBy({ (((it.key % 24) + 24) % 24).toInt() }, { it.value })
        fun median(hours: IntRange) = hours.flatMap { byHourOfDay[it].orEmpty() }.sorted().let { if (it.isEmpty()) 0 else it[it.size / 2] }
        val afternoon = median(13..15)
        return afternoon > 0 && median(4..5) <= afternoon * MAX_NIGHT_SHARE
    }
}
