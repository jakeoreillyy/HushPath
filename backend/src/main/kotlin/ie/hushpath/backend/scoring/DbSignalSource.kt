package ie.hushpath.backend.scoring

import ie.hushpath.backend.db.DatabaseFactory.dbQuery
import ie.hushpath.backend.db.ConditionsTable
import ie.hushpath.backend.db.FootfallSitesTable
import ie.hushpath.backend.db.IndustrialSitesTable
import ie.hushpath.backend.db.StreetCellsTable
import ie.hushpath.backend.db.TrafficSitesTable
import ie.hushpath.backend.db.TransitCellsTable
import ie.hushpath.backend.db.VenuesTable
import ie.hushpath.backend.geo.Grid
import ie.hushpath.backend.geo.metersBetween
import ie.hushpath.backend.ingest.ConditionsFeed.Conditions
import ie.hushpath.backend.ingest.FeedNames
import ie.hushpath.backend.ingest.FeedStatusStore
import ie.hushpath.backend.ingest.Profiles
import ie.hushpath.backend.scoring.ScoringSettings.NIGHTLIFE_FALLOFF_M
import ie.hushpath.backend.scoring.ScoringSettings.NIGHTLIFE_REACH_M
import ie.hushpath.backend.scoring.ScoringSettings.ROAD_NOISE_REACH_M
import ie.hushpath.backend.scoring.ScoringSettings.SITE_REACH_M
import ie.hushpath.backend.scoring.ScoringSettings.STREET_SNAP_M
import ie.hushpath.backend.scoring.ScoringSettings.WORKS_REACH_M
import java.time.ZonedDateTime
import kotlin.math.exp
import kotlin.time.Duration
import org.jetbrains.exposed.sql.selectAll

data class StreetCell(
    val roadClass: String?,
    val maxSpeedKmh: Int?,
    val lanes: Int?,
    val walkable: Boolean,
    val lit: Boolean?,
    val steps: Boolean,
    val greenShare: Double?,
    val construction: Boolean
)

data class Venue(val lat: Double, val lng: Double, val openingHours: String?)

/** A measuring site (a counter or a junction's detectors) and its typical value for each hour of the week. */
data class ProfileSite(val lat: Double, val lng: Double, val byHour: IntArray)

/** Everything the feeds have stored, held in memory, with the time each feed's data stops counting. */
class Snapshot(
    val streets: Map<Long, StreetCell> = emptyMap(),
    val venuesByCell: Map<Long, List<Venue>> = emptyMap(),
    val transit: Map<Long, IntArray> = emptyMap(),
    /** Traffic junctions and footfall counters, by the cell they are in. */
    val traffic: Map<Long, List<ProfileSite>> = emptyMap(),
    val footfall: Map<Long, List<ProfileSite>> = emptyMap(),
    val industry: List<PointDto> = emptyList(),
    /** Rain, wind and air quality for the whole area, or null when none is current. */
    val conditions: Conditions? = null,
    val expiresAt: Map<String, Long> = emptyMap()
) {
    companion object {
        /** Loads the stored data of every feed whose last success is within its TTL ([ttls], by feed name). */
        suspend fun load(ttls: Map<String, Duration>, now: Long = System.currentTimeMillis()): Snapshot {
            val expiresAt = FeedStatusStore.all().mapNotNull { (feed, status) ->
                val success = status.lastSuccessAt ?: return@mapNotNull null
                val ttl = ttls[feed] ?: return@mapNotNull null
                feed to success + ttl.inWholeMilliseconds
            }.toMap().filterValues { it > now }

            fun loaded(feed: String) = feed in expiresAt
            return dbQuery {
                Snapshot(
                    streets = if (loaded(FeedNames.STREETS)) loadStreets() else emptyMap(),
                    venuesByCell = if (loaded(FeedNames.STREETS)) loadVenues() else emptyMap(),
                    transit = if (loaded(FeedNames.TRANSIT)) loadTransit() else emptyMap(),
                    traffic = if (loaded(FeedNames.TRAFFIC)) loadSites(TrafficSitesTable.lat, TrafficSitesTable.lng, TrafficSitesTable.vehiclesByHour) else emptyMap(),
                    footfall = if (loaded(FeedNames.FOOTFALL)) loadSites(FootfallSitesTable.lat, FootfallSitesTable.lng, FootfallSitesTable.peopleByHour) else emptyMap(),
                    industry = if (loaded(FeedNames.INDUSTRY)) IndustrialSitesTable.selectAll().map { PointDto(it[IndustrialSitesTable.lat], it[IndustrialSitesTable.lng]) } else emptyList(),
                    conditions = if (loaded(FeedNames.CONDITIONS)) loadConditions() else null,
                    expiresAt = expiresAt
                )
            }
        }

        private fun loadConditions(): Conditions? = ConditionsTable.selectAll().singleOrNull()?.let {
            Conditions(it[ConditionsTable.rainMmPerHour], it[ConditionsTable.windKmh], it[ConditionsTable.pm25], it[ConditionsTable.no2])
        }

        private fun loadStreets(): Map<Long, StreetCell> = StreetCellsTable.selectAll().associate { row ->
            Grid.key(row[StreetCellsTable.cellRow], row[StreetCellsTable.cellCol]) to StreetCell(
                roadClass = row[StreetCellsTable.roadClass]?.intern(),
                maxSpeedKmh = row[StreetCellsTable.maxSpeedKmh],
                lanes = row[StreetCellsTable.lanes],
                walkable = row[StreetCellsTable.walkable],
                lit = row[StreetCellsTable.lit],
                steps = row[StreetCellsTable.steps],
                greenShare = row[StreetCellsTable.greenShare]?.toDouble(),
                construction = row[StreetCellsTable.construction]
            )
        }

        private fun loadVenues(): Map<Long, List<Venue>> = VenuesTable.selectAll()
            .map { Venue(it[VenuesTable.lat], it[VenuesTable.lng], it[VenuesTable.openingHours]) }
            .groupBy { Grid.cellOf(it.lat, it.lng) }

        private fun loadTransit(): Map<Long, IntArray> = TransitCellsTable.selectAll().associate { row ->
            Grid.key(row[TransitCellsTable.cellRow], row[TransitCellsTable.cellCol]) to Profiles.decode(row[TransitCellsTable.tripsByHour])
        }

        private fun loadSites(
            lat: org.jetbrains.exposed.sql.Column<Double>,
            lng: org.jetbrains.exposed.sql.Column<Double>,
            profile: org.jetbrains.exposed.sql.Column<String>
        ): Map<Long, List<ProfileSite>> = lat.table.selectAll()
            .map { ProfileSite(it[lat], it[lng], Profiles.decode(it[profile])) }
            .groupBy { Grid.cellOf(it.lat, it.lng) }
    }
}

/** The scorer's view of the stored data. A feed whose data has gone stale counts as missing. */
class DbSignalSource(private val data: Snapshot, private val now: () -> Long = System::currentTimeMillis) : SignalSource {

    // Conditions cover the whole city, so alone they say nothing about a route. Scoring needs data about places.
    override val hasData: Boolean get() = data.expiresAt.any { (feed, expires) -> feed != FeedNames.CONDITIONS && expires > now() }

    private fun fresh(feed: String) = (data.expiresAt[feed] ?: 0) > now()

    override fun at(point: PointDto, time: ZonedDateTime): PointInputs {
        val hour = Profiles.hourOfWeek(time)
        val streets = fresh(FeedNames.STREETS)
        val near = if (streets) nearbyStreets(point) else emptyList()
        val here = near.filter { it.second.walkable && it.first <= STREET_SNAP_M }.minByOrNull { it.first }?.second

        return PointInputs(
            roads = if (streets) near.mapNotNull { (distance, cell) ->
                cell.roadClass?.let { NearbyRoad(it, distance, cell.maxSpeedKmh, cell.lanes) }
            } else null,
            lit = here?.lit,
            steps = here?.steps,
            greenShare = here?.greenShare,
            worksDistanceM = if (streets) near.filter { it.second.construction }.minOfOrNull { it.first } ?: Double.POSITIVE_INFINITY else null,
            transitTripsPerHour = if (fresh(FeedNames.TRANSIT)) {
                Grid.cellsWithin(point.lat, point.lng, STREET_SNAP_M).mapNotNull { data.transit[it]?.get(hour) }.maxOrNull()?.toDouble() ?: 0.0
            } else null,
            vehiclesPerHour = if (fresh(FeedNames.TRAFFIC)) nearestSite(data.traffic, point)?.let { (site, distance) -> Reading(site.byHour[hour].toDouble(), typical = true, distanceM = distance) } else null,
            peoplePerHour = if (fresh(FeedNames.FOOTFALL)) nearestSite(data.footfall, point)?.let { (site, distance) -> Reading(site.byHour[hour].toDouble(), typical = true, distanceM = distance) } else null,
            openVenueDistancesM = if (streets) openVenues(point, time) else null,
            industrialDistanceM = if (fresh(FeedNames.INDUSTRY)) data.industry.minOfOrNull { metersBetween(point, it) } ?: Double.POSITIVE_INFINITY else null,
            // Modelled for the whole area, so the reading is current and counts wherever the spot is.
            pm25 = if (fresh(FeedNames.CONDITIONS)) data.conditions?.pm25?.let { Reading(it) } else null,
            no2 = if (fresh(FeedNames.CONDITIONS)) data.conditions?.no2?.let { Reading(it) } else null,
            rainMmPerHour = if (fresh(FeedNames.CONDITIONS)) data.conditions?.rainMmPerHour else null,
            windKmh = if (fresh(FeedNames.CONDITIONS)) data.conditions?.windKmh else null
        )
    }

    private fun nearbyStreets(point: PointDto): List<Pair<Double, StreetCell>> =
        Grid.cellsWithin(point.lat, point.lng, maxOf(ROAD_NOISE_REACH_M, WORKS_REACH_M)).mapNotNull { key ->
            data.streets[key]?.let { metersBetween(point.lat, point.lng, Grid.centreLat(key), Grid.centreLng(key)) to it }
        }

    private fun nearestSite(sites: Map<Long, List<ProfileSite>>, point: PointDto): Pair<ProfileSite, Double>? =
        Grid.cellsWithin(point.lat, point.lng, SITE_REACH_M + Grid.CELL_M).flatMap { sites[it].orEmpty() }
            .map { it to metersBetween(point.lat, point.lng, it.lat, it.lng) }
            .filter { it.second <= SITE_REACH_M }
            .minByOrNull { it.second }

    // Venues whose hours can't be read make the answer unknown when they outweigh the ones whose hours can.
    private fun openVenues(point: PointDto, time: ZonedDateTime): List<Double>? {
        val venues = Grid.cellsWithin(point.lat, point.lng, NIGHTLIFE_REACH_M + Grid.CELL_M)
            .flatMap { data.venuesByCell[it].orEmpty() }
            .map { metersBetween(point.lat, point.lng, it.lat, it.lng) to it.openingHours?.let { hours -> OpeningHours.isOpen(hours, time) } }
            .filter { it.first <= NIGHTLIFE_REACH_M }
        val weight = { distance: Double -> exp(-distance / NIGHTLIFE_FALLOFF_M) }
        val unknown = venues.filter { it.second == null }.sumOf { weight(it.first) }
        val known = venues.filter { it.second != null }.sumOf { weight(it.first) }
        if (unknown > known) return null
        return venues.filter { it.second == true }.map { it.first }
    }
}

/** The data route scoring uses right now. Reloaded whenever a feed stores new data, and on a timer to drop stale data. */
object ScoringData {
    @Volatile
    var current: SignalSource = NoSignals
        private set

    suspend fun reload(ttls: Map<String, Duration>) {
        current = DbSignalSource(Snapshot.load(ttls))
    }
}
