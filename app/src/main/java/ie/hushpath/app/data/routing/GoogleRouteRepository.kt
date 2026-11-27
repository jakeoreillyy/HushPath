package ie.hushpath.app.data.routing

import ie.hushpath.app.ui.plan.RouteComparison
import ie.hushpath.app.ui.plan.RoutePoint
import ie.hushpath.app.ui.plan.SensoryOption

/** Live walking routes from Google, with the quiet one chosen by [compareRoutes]. */
class GoogleRouteRepository(private val client: GoogleRoutesClient) : RouteRepository {

    // sensoryOptions is not used yet: Google has no data on steps, lighting, parks or crowds,
    // so none of those choices can change which route is picked.
    override suspend fun compare(
        origin: RoutePoint,
        destination: RoutePoint,
        detour: Float,
        sensoryOptions: Set<SensoryOption>
    ): RouteComparison = compareRoutes(client.walkingRoutes(origin, destination), detour)
}
