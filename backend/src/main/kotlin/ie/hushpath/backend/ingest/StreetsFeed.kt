package ie.hushpath.backend.ingest

import ie.hushpath.backend.Settings
import ie.hushpath.backend.db.StreetCellsTable
import ie.hushpath.backend.db.VenuesTable
import ie.hushpath.backend.geo.Area
import ie.hushpath.backend.geo.Grid
import ie.hushpath.backend.scoring.NearbyRoad
import ie.hushpath.backend.scoring.SampleScoring
import ie.hushpath.backend.scoring.ScoringSettings.GREEN_RADIUS_M
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * OpenStreetMap, through the Overpass API: streets with their class, speed limit, lanes, lighting and steps; parks,
 * water and trees; building sites; and pubs, bars and nightclubs with their opening hours. Fetched in tiles.
 */
class StreetsFeed(
    private val area: Area,
    private val overpassUrl: String = Settings.get(OVERPASS_URL_SETTING) ?: DEFAULT_OVERPASS_URL
) : Feed {
    override val name = FeedNames.STREETS
    override val every = 7.days
    override val ttl = 30.days

    // Tiles already fetched, kept while a failed refresh is retried so a retry only redoes the tiles that failed.
    // Dropped after a while, so a much later retry doesn't mix old tiles with new ones.
    private var progress = Progress(StreetsBuilder(area), System.currentTimeMillis())
    private class Progress(val builder: StreetsBuilder, val startedAt: Long, val doneTiles: MutableSet<Area> = mutableSetOf())

    override suspend fun refresh(http: Http): Int {
        if (System.currentTimeMillis() - progress.startedAt > KEEP_TILES_MS) progress = Progress(StreetsBuilder(area), System.currentTimeMillis())
        val tiles = progress
        for (tile in area.tiles(TILE_M)) {
            if (tile in tiles.doneTiles) continue
            tiles.builder.add(fetchTile(http, tile))
            tiles.doneTiles += tile
        }
        val streets = tiles.builder.build()
        progress = Progress(StreetsBuilder(area), System.currentTimeMillis())
        check(streets.cells.isNotEmpty()) { "OpenStreetMap returned no streets for the area" }

        replaceRows(StreetCellsTable, streets.cells.entries) { (key, cell) ->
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
        replaceRows(VenuesTable, streets.venues) { venue ->
            this[VenuesTable.osmId] = venue.osmId
            this[VenuesTable.kind] = venue.kind
            this[VenuesTable.lat] = venue.lat
            this[VenuesTable.lng] = venue.lng
            this[VenuesTable.openingHours] = venue.openingHours?.take(255)
        }
        return streets.cells.size + streets.venues.size
    }

    // Overpass is shared and busy: a tile that fails is tried again before the whole feed is given up.
    private suspend fun fetchTile(http: Http, tile: Area): JsonArray {
        var failure: Exception? = null
        repeat(TILE_ATTEMPTS) { attempt ->
            if (attempt > 0) delay(TILE_RETRY_WAIT)
            try {
                val answer = Json.parseToJsonElement(http.postForm(overpassUrl, mapOf("data" to query(tile)))).jsonObject
                answer["remark"]?.jsonPrimitive?.contentOrNull?.takeIf { "error" in it.lowercase() }?.let { error("Overpass: $it") }
                return answer.getValue("elements").jsonArray
            } catch (e: Exception) {
                failure = e
            }
        }
        throw IllegalStateException("Overpass failed for tile $tile: ${failure?.message}", failure)
    }

    // "out geom" (not "out tags geom", which leaves out relation members) so multipolygon parks come with their outlines.
    private fun query(tile: Area): String {
        val box = "${tile.south},${tile.west},${tile.north},${tile.east}"
        return """
            [out:json][timeout:300];
            (
              way["highway"]($box);
              way["landuse"~"^(construction|$GREEN_LANDUSE)$"]($box);
              relation["landuse"~"^(construction|$GREEN_LANDUSE)$"]($box);
              way["leisure"~"^($GREEN_LEISURE)$"]($box);
              relation["leisure"~"^($GREEN_LEISURE)$"]($box);
              way["natural"~"^($GREEN_NATURAL|tree_row)$"]($box);
              relation["natural"~"^($GREEN_NATURAL)$"]($box);
              way["waterway"~"^(canal|river)$"]($box);
              nwr["amenity"~"^($VENUE_AMENITIES)$"]($box);
            );
            out geom;
        """.trimIndent()
    }

    companion object {
        const val OVERPASS_URL_SETTING = "OVERPASS_URL"
        const val DEFAULT_OVERPASS_URL = "https://overpass-api.de/api/interpreter"
        private const val TILE_M = 4_000.0
        private const val TILE_ATTEMPTS = 3
        private const val KEEP_TILES_MS = 30 * 60_000L
        private val TILE_RETRY_WAIT = 60.seconds

        internal const val GREEN_LANDUSE = "grass|forest|meadow|recreation_ground|cemetery|village_green|allotments"
        internal const val GREEN_LEISURE = "park|garden|nature_reserve|common|recreation_ground"
        internal const val GREEN_NATURAL = "wood|scrub|heath|grassland|water|wetland|beach"
        internal const val VENUE_AMENITIES = "pub|bar|nightclub|biergarten"
    }
}

data class StreetCellRow(
    val roadClass: String?,
    val maxSpeedKmh: Int?,
    val lanes: Int?,
    val walkable: Boolean,
    val lit: Boolean?,
    val steps: Boolean,
    val greenShare: Double?,
    val construction: Boolean
)

data class VenueRow(val osmId: String, val kind: String, val lat: Double, val lng: Double, val openingHours: String?)

data class Streets(val cells: Map<Long, StreetCellRow>, val venues: List<VenueRow>)

/** Turns Overpass elements into street cells and venues. Elements repeated in several tiles count once. */
internal class StreetsBuilder(private val area: Area) {

    private class CellTotals {
        var loudest: NearbyRoad? = null
        var loudestDb = Double.NEGATIVE_INFINITY
        var walkableWays = 0
        var stepWays = 0
        var litYes = false
        var litNo = false
        var construction = false
    }

    private val seen = HashSet<String>()
    private val cells = HashMap<Long, CellTotals>()
    private val green = HashSet<Long>()
    private val venues = mutableListOf<VenueRow>()

    fun add(elements: JsonArray) {
        for (element in elements.map { it.jsonObject }) {
            val type = element.getValue("type").jsonPrimitive.content
            val id = "${type.first()}${element.getValue("id").jsonPrimitive.long}"
            if (!seen.add(id)) continue
            val tags = element["tags"]?.jsonObject?.mapValues { it.value.jsonPrimitive.content }.orEmpty()

            tags["amenity"]?.takeIf { it in VENUE_KINDS }?.let { kind -> centre(element)?.let { (lat, lng) ->
                if (area.contains(lat, lng)) venues += VenueRow(id, kind, lat, lng, tags["opening_hours"])
            } }
            when {
                type == "way" && "highway" in tags -> addWay(tags, line(element))
                tags["landuse"] == "construction" -> polygons(element).forEach { ring -> Grid.cellsInside(ring, area).forEach { totals(it).construction = true } }
                isGreenArea(tags) -> polygons(element).forEach { ring -> green += Grid.cellsInside(ring, area) }
                tags["waterway"] in setOf("canal", "river") || tags["natural"] == "tree_row" -> {
                    // A canal or river is wider than its centre line, so its neighbouring cells count as green too.
                    Grid.cellsAlong(line(element)).forEach { key ->
                        green += Grid.cellsWithin(Grid.centreLat(key), Grid.centreLng(key), Grid.CELL_M)
                    }
                }
            }
        }
    }

    private fun addWay(tags: Map<String, String>, line: List<Pair<Double, Double>>) {
        val highway = tags.getValue("highway")
        val along = Grid.cellsAlong(line).filter { Grid.centreLat(it).let { lat -> area.contains(lat, Grid.centreLng(it)) } }
        if (highway == "construction") {
            along.forEach { totals(it).construction = true }
            return
        }
        if (highway in NOT_A_WAY) return

        val road = NearbyRoad(highway, 0.0, maxSpeedKmh(tags["maxspeed"]), tags["lanes"]?.toIntOrNull())
        val roadDb = SampleScoring.roadLevelDb(road)
        val walkable = isWalkable(highway, tags)
        val lit = when (tags["lit"]) {
            in LIT_YES -> true
            "no", "disused" -> false
            else -> null
        }
        for (key in along) {
            val cell = totals(key)
            if (roadDb != null && roadDb > cell.loudestDb) {
                cell.loudest = road
                cell.loudestDb = roadDb
            }
            if (walkable) {
                cell.walkableWays++
                if (highway == "steps") cell.stepWays++
                if (lit == true) cell.litYes = true
                if (lit == false) cell.litNo = true
            }
        }
    }

    fun build(): Streets = Streets(
        cells = cells.mapValues { (key, cell) ->
            val walkable = cell.walkableWays > 0
            StreetCellRow(
                roadClass = cell.loudest?.roadClass,
                maxSpeedKmh = cell.loudest?.maxSpeedKmh,
                lanes = cell.loudest?.lanes,
                walkable = walkable,
                lit = if (!walkable) null else if (cell.litYes) true else if (cell.litNo) false else null,
                steps = walkable && cell.stepWays == cell.walkableWays,
                greenShare = if (walkable) greenShare(key) else null,
                construction = cell.construction
            )
        },
        venues = venues.toList()
    )

    private fun greenShare(key: Long): Double {
        val around = Grid.cellsWithin(Grid.centreLat(key), Grid.centreLng(key), GREEN_RADIUS_M)
        return around.count { it in green }.toDouble() / around.size
    }

    private fun totals(key: Long) = cells.getOrPut(key) { CellTotals() }

    private fun isGreenArea(tags: Map<String, String>) =
        tags["leisure"] in GREEN_LEISURE || tags["landuse"] in GREEN_LANDUSE || tags["natural"] in GREEN_NATURAL

    private fun isWalkable(highway: String, tags: Map<String, String>): Boolean {
        if (highway in NO_WALKING) return false
        val foot = tags["foot"]
        if (foot in setOf("yes", "designated", "permissive")) return true
        return foot != "no" && tags["access"] !in setOf("no", "private")
    }

    private fun line(element: JsonObject): List<Pair<Double, Double>> =
        element["geometry"]?.jsonArray?.mapNotNull { point ->
            (point as? JsonObject)?.let { it.getValue("lat").jsonPrimitive.double to it.getValue("lon").jsonPrimitive.double }
        }.orEmpty()

    // A closed way is one ring; a relation's outer ways are joined end to end into rings. Holes are ignored.
    private fun polygons(element: JsonObject): List<List<Pair<Double, Double>>> = when (element.getValue("type").jsonPrimitive.content) {
        "way" -> listOf(line(element)).filter { it.size >= 4 && it.first() == it.last() }
        "relation" -> joinRings(
            element["members"]?.jsonArray.orEmpty().map { it.jsonObject }
                .filter { it["type"]?.jsonPrimitive?.content == "way" && it["role"]?.jsonPrimitive?.content in setOf("outer", "") }
                .map(::line).filter { it.size >= 2 }
        )
        else -> emptyList()
    }

    private fun centre(element: JsonObject): Pair<Double, Double>? {
        element["lat"]?.let { return it.jsonPrimitive.double to element.getValue("lon").jsonPrimitive.double }
        val bounds = element["bounds"]?.jsonObject ?: return null
        val value = { name: String -> bounds.getValue(name).jsonPrimitive.double }
        return (value("minlat") + value("maxlat")) / 2 to (value("minlon") + value("maxlon")) / 2
    }

    companion object {
        private val VENUE_KINDS = StreetsFeed.VENUE_AMENITIES.split('|').toSet()
        private val GREEN_LANDUSE = StreetsFeed.GREEN_LANDUSE.split('|').toSet()
        private val GREEN_LEISURE = StreetsFeed.GREEN_LEISURE.split('|').toSet()
        private val GREEN_NATURAL = StreetsFeed.GREEN_NATURAL.split('|').toSet()
        private val LIT_YES = setOf("yes", "24/7", "automatic", "limited", "interval", "sunset-sunrise", "dusk-dawn")
        private val NO_WALKING = setOf("motorway", "motorway_link", "raceway", "bus_guideway")
        private val NOT_A_WAY = setOf("proposed", "abandoned", "razed", "disused", "platform", "elevator", "services", "rest_area")

        internal fun maxSpeedKmh(tag: String?): Int? {
            val number = tag?.let { Regex("""^\s*(\d+)""").find(it)?.groupValues?.get(1)?.toIntOrNull() } ?: return null
            return if ("mph" in tag) (number * 1.609).toInt() else number
        }

        internal fun joinRings(parts: List<List<Pair<Double, Double>>>): List<List<Pair<Double, Double>>> {
            val open = parts.toMutableList()
            val rings = mutableListOf<List<Pair<Double, Double>>>()
            while (open.isNotEmpty()) {
                val ring = open.removeAt(0).toMutableList()
                while (ring.first() != ring.last()) {
                    val next = open.indexOfFirst { it.first() == ring.last() || it.last() == ring.last() }
                    if (next < 0) break
                    val part = open.removeAt(next)
                    ring += if (part.first() == ring.last()) part.drop(1) else part.reversed().drop(1)
                }
                if (ring.size >= 4 && ring.first() == ring.last()) rings += ring
            }
            return rings
        }
    }
}
