package ie.hushpath.app.data.routing

import ie.hushpath.app.ui.plan.RouteComparison
import ie.hushpath.app.ui.plan.RoutePoint
import ie.hushpath.app.ui.plan.SampleRouteComparison
import ie.hushpath.app.ui.plan.SensoryOption

/** Where a walking route comes from, so the app can use live Google routes or sample ones. */
interface RouteRepository {
    /** The quiet route may be up to [detour] (1.0 to 2.0) times as long as the shortest. Throws if there is no route. */
    suspend fun compare(
        origin: RoutePoint,
        destination: RoutePoint,
        detour: Float,
        sensoryOptions: Set<SensoryOption>
    ): RouteComparison
}

/** Returns the sample route whatever is asked, for builds without a Maps key and for tests. */
class MockRouteRepository : RouteRepository {
    override suspend fun compare(
        origin: RoutePoint,
        destination: RoutePoint,
        detour: Float,
        sensoryOptions: Set<SensoryOption>
    ): RouteComparison = SampleRouteComparison
}
