package ie.hushpath.backend.ingest

import ie.hushpath.backend.scoring.PointDto
import ie.hushpath.backend.scoring.RouteScoringEngine
import kotlinx.serialization.Serializable

@Serializable
data class RoadworkSite(
    val id: String,
    val location: PointDto,
    val description: String,
    val isClosure: Boolean = false,
    val noisePenalty: Int = 20
)

@Serializable
data class RoadworksResult(
    val hasActiveRoadworks: Boolean,
    val isClosed: Boolean,
    val penalty: Int,
    val description: String? = null
)

object RoadworksIngest {

    // MapRoad / RMO sample active Dublin roadworks sites
    val sampleSites = listOf(
        RoadworkSite("rw_1", PointDto(53.3480, -6.2580), "O'Connell Street utility works", isClosure = false, noisePenalty = 20),
        RoadworkSite("rw_2", PointDto(53.3420, -6.2620), "Dame Street water main repair", isClosure = true, noisePenalty = 30)
    )

    fun checkRoadworksPenalty(point: PointDto, sites: List<RoadworkSite> = sampleSites): RoadworksResult {
        for (site in sites) {
            val dist = RouteScoringEngine.metersBetween(point, site.location)
            if (dist <= 150.0) {
                return RoadworksResult(
                    hasActiveRoadworks = true,
                    isClosed = site.isClosure,
                    penalty = site.noisePenalty,
                    description = site.description
                )
            }
        }
        return RoadworksResult(hasActiveRoadworks = false, isClosed = false, penalty = 0)
    }
}
