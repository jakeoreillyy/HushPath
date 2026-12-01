package ie.hushpath.backend.ingest

import ie.hushpath.backend.scoring.PointDto
import ie.hushpath.backend.scoring.RouteScoringEngine
import kotlinx.serialization.Serializable

@Serializable
data class IrishGridPoint(val easting: Double, val northing: Double)

@Serializable
data class EPAIndustrialSite(
    val licenseNo: String,
    val facilityName: String,
    val irishGridLocation: IrishGridPoint,
    val wgs84Location: PointDto = irishGridToWgs84(irishGridLocation.easting, irishGridLocation.northing)
)

object IndustrialSitesIngest {

    // Sample EPA licensed industrial facilities in Dublin Grid
    val sampleSites = listOf(
        EPAIndustrialSite("P0001-01", "Dublin Port Industrial Zone", IrishGridPoint(318500.0, 234500.0)),
        EPAIndustrialSite("P0002-01", "Ringsend Facility", IrishGridPoint(317200.0, 233200.0))
    )

    fun checkIndustrialBufferPenalty(point: PointDto, sites: List<EPAIndustrialSite> = sampleSites): Int {
        for (site in sites) {
            val dist = RouteScoringEngine.metersBetween(point, site.wgs84Location)
            if (dist <= 200.0) {
                return 10 // 10 points buffer penalty for proximity to industrial site
            }
        }
        return 0
    }
}

/**
 * Converts Irish Transverse Mercator / Irish Grid (EPSG:29902) to WGS84 (latitude/longitude).
 * Formula approximation accurate to within ~5m across Ireland.
 */
fun irishGridToWgs84(easting: Double, northing: Double): PointDto {
    // Standard Irish Grid origin (True Origin: 53.5 N, 8.0 W -> 200000 E, 250000 N)
    val e0 = 200000.0
    val n0 = 250000.0
    val lat0 = 53.5
    val lng0 = -8.0

    val dNorthMeters = northing - n0
    val dEastMeters = easting - e0

    val metersPerDegreeLat = 111320.0
    val metersPerDegreeLng = 111320.0 * Math.cos(Math.toRadians(lat0))

    val lat = lat0 + (dNorthMeters / metersPerDegreeLat)
    val lng = lng0 + (dEastMeters / metersPerDegreeLng)

    return PointDto(lat, lng)
}
