package ie.hushpath.backend.ingest

import ie.hushpath.backend.db.TrafficSitesTable
import ie.hushpath.backend.geo.Area
import java.io.BufferedReader
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.zip.ZipFile
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Dublin City Council's SCATS traffic signal detectors: the vehicles through each junction in a typical hour of the
 * week, from the newest month published, placed using the council's list of SCATS sites.
 */
class TrafficFeed(private val area: Area) : Feed {
    override val name = FeedNames.TRAFFIC
    override val every = 7.days
    override val ttl = 120.days

    override suspend fun refresh(http: Http): Int {
        val ckan = Ckan(http)
        // The search is loose (it also finds the council's cycle counts), so the title must name the series.
        val month = newestMonth(ckan.search(SERIES_QUERY).filter { (title, _) -> SERIES_QUERY in title && SERIES_TITLE in title }.map { it.second })
            ?: error("No SCATS volume files found on data.gov.ie")
        val sites = siteLocations(http, ckan)

        val zip = File.createTempFile("hushpath-scats", ".zip")
        try {
            http.download(month.url, zip)
            val profiles = withContext(Dispatchers.IO) {
                ZipFile(zip).use { file ->
                    val csv = file.entries().asSequence().firstOrNull { it.name.endsWith(".csv", ignoreCase = true) } ?: error("${month.name} has no CSV")
                    file.getInputStream(csv).bufferedReader().use(TrafficProfiles::fromVolumes)
                }
            }
            val rows = profiles.mapNotNull { (site, profile) -> sites[site]?.takeIf { area.contains(it.first, it.second) }?.let { Triple(site, it, profile) } }
            check(rows.isNotEmpty()) { "No SCATS site in ${month.name} could be placed in the area" }
            return replaceRows(TrafficSitesTable, rows) { (site, location, profile) ->
                this[TrafficSitesTable.siteId] = site
                this[TrafficSitesTable.lat] = location.first
                this[TrafficSitesTable.lng] = location.second
                this[TrafficSitesTable.vehiclesByHour] = Profiles.encode(profile)
            }
        } finally {
            zip.delete()
        }
    }

    // The council's site list is one of the files in its traffic signals dataset: the CSV with site ids and coordinates.
    private suspend fun siteLocations(http: Http, ckan: Ckan): Map<String, Pair<Double, Double>> {
        for (file in ckan.resources(SITES_DATASET).filter { it.format == "csv" }) {
            val sites = HashMap<String, Pair<Double, Double>>()
            Csv.forEachRow(http.text(file.url).reader().buffered()) { row ->
                val id = row["Site_ID"]
                val lat = row["Lat"]?.toDoubleOrNull()
                val lng = row["Long"]?.toDoubleOrNull()
                if (id != null && lat != null && lng != null) sites[id] = lat to lng
            }
            if (sites.isNotEmpty()) return sites
        }
        error("No SCATS site list with Site_ID, Lat and Long found")
    }

    companion object {
        private const val SERIES_QUERY = "Traffic Volumes from SCATS"
        private const val SERIES_TITLE = "DCC"
        private const val SITES_DATASET = "traffic-signals-and-scats-sites-locations-dcc"
        private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

        /** The file for the latest month, read from names like "SCATS Volumes Dec 2025". */
        internal fun newestMonth(files: List<CkanResource>): CkanResource? = files
            .filter { it.format in setOf("zip", "csv") }
            .mapNotNull { file ->
                val match = Regex("""\b([A-Za-z]{3})[a-z]*\s+(\d{4})\b""").find(file.name) ?: return@mapNotNull null
                val month = MONTHS.indexOf(match.groupValues[1].lowercase()).takeIf { it >= 0 } ?: return@mapNotNull null
                (match.groupValues[2].toInt() * 12 + month) to file
            }
            .maxByOrNull { it.first }?.second
    }
}

/** Typical vehicles per hour of the week at each SCATS site, from one month of detector volumes. */
internal object TrafficProfiles {

    private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    /** Sites reporting in fewer than this share of the month's hours are left out. */
    private const val MIN_COVERAGE = 0.5

    // Each row is one detector's vehicles in the hour ending at End_Time; a junction's traffic is all its detectors.
    fun fromVolumes(reader: BufferedReader): Map<String, IntArray> {
        val bySiteHour = HashMap<String, HashMap<Long, Int>>()
        Csv.forEachRow(reader) { row ->
            val site = row["Site"] ?: return@forEachRow
            val volume = row["Sum_Volume"]?.toIntOrNull() ?: return@forEachRow
            val hourStart = LocalDateTime.parse(row.getValue("End_Time"), TIME).minusHours(1)
            val hourKey = hourStart.toEpochSecond(ZoneOffset.UTC) / 3600
            val hours = bySiteHour.getOrPut(site) { HashMap() }
            hours[hourKey] = (hours[hourKey] ?: 0) + volume
        }
        val monthHours = bySiteHour.values.flatMap { it.keys }.toSet().size
        return bySiteHour.filterValues { it.size >= monthHours * MIN_COVERAGE && it.values.any { volume -> volume > 0 } }
            .mapValues { (_, hours) -> averageByHourOfWeek(hours) }
    }

    fun averageByHourOfWeek(byEpochHour: Map<Long, Int>): IntArray {
        val total = LongArray(Profiles.HOURS_IN_WEEK)
        val count = IntArray(Profiles.HOURS_IN_WEEK)
        for ((epochHour, volume) in byEpochHour) {
            val time = LocalDateTime.ofEpochSecond(epochHour * 3600, 0, ZoneOffset.UTC)
            val hour = (time.dayOfWeek.value - 1) * 24 + time.hour
            total[hour] += volume.toLong()
            count[hour]++
        }
        return IntArray(Profiles.HOURS_IN_WEEK) { if (count[it] == 0) 0 else (total[it].toDouble() / count[it]).toInt() }
    }
}
