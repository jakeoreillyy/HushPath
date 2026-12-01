package ie.hushpath.app.data.routing

import android.content.Context
import ie.hushpath.app.BuildConfig
import ie.hushpath.app.core.RouteComparison
import ie.hushpath.app.core.RoutePoint
import ie.hushpath.app.core.SensoryOption
import ie.hushpath.app.data.api.HushPathApiClient
import ie.hushpath.app.data.appCertSha1
import ie.hushpath.app.data.hasMapsKey

/** Where a walking route comes from, so the app can use scored Google routes. */
interface RouteRepository {
    /** The quiet route may be up to [detour] (1.0 to 2.0) times as long as the shortest. Throws if there is no route. */
    suspend fun compare(
        origin: RoutePoint,
        destination: RoutePoint,
        detour: Float,
        sensoryOptions: Set<SensoryOption>
    ): RouteComparison
}

/** Used when the build has no Maps key: there is no route service to ask, and nothing to make up in its place. */
private object NoRouteService : RouteRepository {
    override suspend fun compare(
        origin: RoutePoint,
        destination: RoutePoint,
        detour: Float,
        sensoryOptions: Set<SensoryOption>
    ): RouteComparison = throw RouteException.NoKey()
}

@Volatile
private var sharedRepository: RouteRepository? = null
private val sharedRepositoryLock = Any()

/**
 * Google routes scored by our server when the app has a Maps key, otherwise a repository that says there is no service. One for the whole
 * app, so its HTTP client (never closed) is made once rather than per activity, and its cache outlives the activity.
 */
fun sharedRouteRepository(context: Context): RouteRepository =
    sharedRepository ?: synchronized(sharedRepositoryLock) {
        sharedRepository ?: run {
            val app = context.applicationContext
            if (hasMapsKey) {
                val google = GoogleRoutesClient(BuildConfig.MAPS_API_KEY, app.packageName, appCertSha1(app))
                BackendRouteRepository(google::walkingRoutes, HushPathApiClient.instance::compareRoutes)
            } else {
                NoRouteService
            }
        }.also { sharedRepository = it }
    }
