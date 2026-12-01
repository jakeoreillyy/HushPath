package ie.hushpath.backend.routing

import com.graphhopper.GHRequest
import com.graphhopper.GraphHopper
import com.graphhopper.config.Profile
import com.graphhopper.util.CustomModel
import com.graphhopper.json.Statement
import com.graphhopper.util.GHUtility
import com.graphhopper.util.Parameters
import ie.hushpath.backend.Settings
import ie.hushpath.backend.geo.metersBetween
import ie.hushpath.backend.scoring.PointDto
import java.io.File
import org.slf4j.LoggerFactory

/**
 * A walking route we worked out ourselves, to be scored alongside the ones Google gave the app. It has no duration:
 * the caller times it at the pace of the routes it is compared with, so they are all timed by the same walker.
 */
data class GeneratedRoute(val path: List<PointDto>, val distanceMeters: Double)

/** Where the server gets walking routes of its own. */
fun interface RouteGenerator {
    /** Several different ways to walk from [from] to [to], or none when it can't. [avoidSteps] rules steps out. */
    fun routes(from: PointDto, to: PointDto, avoidSteps: Boolean): List<GeneratedRoute>
}

/** The generator before the map has loaded, or when there is no map data: the app falls back to Google's routes. */
object NoRoutes : RouteGenerator {
    override fun routes(from: PointDto, to: PointDto, avoidSteps: Boolean) = emptyList<GeneratedRoute>()
}

/** The generator the server uses. It is filled in once the street map has loaded, which takes a minute or two. */
object WalkingRoutes {
    @Volatile
    var current: RouteGenerator = NoRoutes
        private set

    private val log = LoggerFactory.getLogger(WalkingRoutes::class.java)

    const val OSM_FILE_SETTING = "OSM_FILE"
    const val GRAPH_DIR_SETTING = "GRAPH_DIR"
    private const val DEFAULT_GRAPH_DIR = "gh-cache"

    /** Loads the street map named by [OSM_FILE_SETTING], if there is one. Meant to run in the background. */
    fun load() {
        val file = Settings.get(OSM_FILE_SETTING)?.let(::File)
        if (file == null || !file.isFile) {
            log.info("No street map to route over ($OSM_FILE_SETTING is not set or the file is missing): using Google's routes only")
            return
        }
        try {
            current = GraphHopperRoutes.load(file, File(Settings.get(GRAPH_DIR_SETTING) ?: DEFAULT_GRAPH_DIR))
            log.info("Walking routes ready from ${file.name}")
        } catch (e: Exception) {
            log.error("Could not load the street map from ${file.path}: using Google's routes only", e)
        }
    }
}

/**
 * Walking routes over OpenStreetMap, found with GraphHopper. Nothing here knows about lighting or noise: it only
 * proposes different ways to walk (the direct one, away from main roads, along paths and footways), and the scorer
 * decides which is quietest.
 */
class GraphHopperRoutes private constructor(private val hopper: GraphHopper) : RouteGenerator {

    private val log = LoggerFactory.getLogger(GraphHopperRoutes::class.java)

    override fun routes(from: PointDto, to: PointDto, avoidSteps: Boolean): List<GeneratedRoute> {
        val found = Style.entries.flatMap { style ->
            try {
                route(from, to, style.model(avoidSteps), alternatives = style == Style.DIRECT)
            } catch (e: Exception) {
                log.warn("No ${style.name.lowercase()} route found: ${e.message}")
                emptyList()
            }
        }
        return withoutRepeats(found).take(MAX_ROUTES)
    }

    private fun route(from: PointDto, to: PointDto, model: CustomModel, alternatives: Boolean): List<GeneratedRoute> {
        val request = GHRequest(from.lat, from.lng, to.lat, to.lng)
            .setProfile(PROFILE)
            .setCustomModel(model)
            .putHint(Parameters.CH.DISABLE, true)
        if (alternatives) {
            request.setAlgorithm(Parameters.Algorithms.ALT_ROUTE)
            request.hints.putObject(Parameters.Algorithms.AltRoute.MAX_PATHS, MAX_ALTERNATIVES)
        }
        val response = hopper.route(request)
        if (response.hasErrors()) throw response.errors.first()
        return response.all.map { path ->
            GeneratedRoute(
                path = (0 until path.points.size()).map { PointDto(path.points.getLat(it), path.points.getLon(it)) },
                distanceMeters = path.distance
            )
        }
    }

    // The same street found by two styles is one route, not two. A route is a repeat when nearly all of it lies within
    // 30 m of one already kept.
    internal fun withoutRepeats(routes: List<GeneratedRoute>): List<GeneratedRoute> {
        val kept = mutableListOf<GeneratedRoute>()
        for (route in routes.sortedBy { it.distanceMeters }) {
            if (kept.none { overlap(route, it) >= REPEAT_SHARE }) kept += route
        }
        return kept
    }

    private fun overlap(a: GeneratedRoute, b: GeneratedRoute): Double {
        val spots = a.path.filterIndexed { index, _ -> index % 3 == 0 }
        if (spots.isEmpty()) return 0.0
        return spots.count { spot -> b.path.any { metersBetween(spot, it) <= REPEAT_DISTANCE_M } }.toDouble() / spots.size
    }

    /** The ways of walking it proposes. Each is a change to GraphHopper's own walking profile, not a new profile. */
    private enum class Style {
        /** The usual walking route, and the next best ones that differ from it. */
        DIRECT,
        /** Keeps off roads built for traffic. */
        OFF_MAIN_ROADS,
        /** Prefers footways, pedestrian streets and paths. */
        ON_PATHS;

        fun model(avoidSteps: Boolean) = CustomModel().apply {
            if (avoidSteps) addToPriority(Statement.If("road_class == STEPS", Statement.Op.MULTIPLY, "0"))
            when (this@Style) {
                DIRECT -> Unit
                OFF_MAIN_ROADS -> addToPriority(Statement.If(MAIN_ROADS, Statement.Op.MULTIPLY, "0.2"))
                ON_PATHS -> addToPriority(Statement.If(NOT_PATHS, Statement.Op.MULTIPLY, "0.5"))
            }
        }
    }

    companion object {
        private const val PROFILE = "foot"
        private const val MAX_ROUTES = 6
        private const val MAX_ALTERNATIVES = 3
        private const val REPEAT_SHARE = 0.9
        private const val REPEAT_DISTANCE_M = 30.0
        private const val MAIN_ROADS = "road_class == MOTORWAY || road_class == TRUNK || road_class == PRIMARY || road_class == SECONDARY || road_class == TERTIARY"
        private const val NOT_PATHS = "road_class != FOOTWAY && road_class != PEDESTRIAN && road_class != PATH && road_class != LIVING_STREET && road_class != CYCLEWAY"

        // What GraphHopper's walking model (foot.json) reads from each street.
        private const val ENCODED_VALUES = "foot_access, foot_priority, foot_average_speed, foot_road_access, hike_rating, mtb_rating, country, road_class"

        /** Reads [osmFile] into a street graph kept in [graphDir], or reuses the one already built there. */
        fun load(osmFile: File, graphDir: File): GraphHopperRoutes {
            val hopper = GraphHopper().apply {
                setOSMFile(osmFile.path)
                setGraphHopperLocation(graphDir.path)
                setEncodedValuesString(ENCODED_VALUES)
                setProfiles(Profile(PROFILE).setCustomModel(GHUtility.loadCustomModelFromJar("foot.json")))
                importOrLoad()
            }
            return GraphHopperRoutes(hopper)
        }
    }
}
