package ie.hushpath.app.data.routing

import android.content.Context
import android.os.SystemClock
import ie.hushpath.app.BuildConfig
import ie.hushpath.app.data.appCertSha1
import ie.hushpath.app.data.hasMapsKey
import ie.hushpath.app.ui.plan.RouteComparison
import ie.hushpath.app.ui.plan.RoutePoint
import ie.hushpath.app.ui.plan.SensoryOption

// Walking routes between two places don't change in minutes, so the same pair is not fetched again.
private const val CACHE_MS = 5 * 60_000L

/** Live walking routes from Google, with the quiet one chosen by [compareRoutes]. */
class GoogleRouteRepository(
    private val client: GoogleRoutesClient,
    // Time since boot, which only moves forward: the wall clock can be set back, and the cache would never expire.
    private val now: () -> Long = SystemClock::elapsedRealtime
) : RouteRepository {

    private class Cached(val origin: RoutePoint, val destination: RoutePoint, val at: Long, val routes: List<WalkingRoute>)

    private var cached: Cached? = null

    // The detour changes which route is picked, not the routes Google offers, so dragging the slider
    // reuses the last answer instead of paying for another request. sensoryOptions is ignored:
    // Google has no data on steps, lighting, parks or crowds, so none of them can change the pick.
    override suspend fun compare(
        origin: RoutePoint,
        destination: RoutePoint,
        detour: Float,
        sensoryOptions: Set<SensoryOption>
    ): RouteComparison {
        val routes = cached
            ?.takeIf { it.origin == origin && it.destination == destination && now() - it.at < CACHE_MS }
            ?.routes
            ?: client.walkingRoutes(origin, destination).also { cached = Cached(origin, destination, now(), it) }
        return compareRoutes(routes, detour)
    }
}

@Volatile
private var sharedRepository: RouteRepository? = null
private val sharedRepositoryLock = Any()

/**
 * Live Google routes when the app has a Maps key, otherwise the sample route. One for the whole app, so its
 * HTTP client (never closed) is made once rather than per activity, and its cache outlives the activity.
 */
fun sharedRouteRepository(context: Context): RouteRepository =
    sharedRepository ?: synchronized(sharedRepositoryLock) {
        sharedRepository ?: run {
            val app = context.applicationContext
            if (hasMapsKey) {
                GoogleRouteRepository(GoogleRoutesClient(BuildConfig.MAPS_API_KEY, app.packageName, appCertSha1(app)))
            } else {
                MockRouteRepository()
            }
        }.also { sharedRepository = it }
    }
