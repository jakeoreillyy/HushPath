package ie.hushpath.backend.ingest

import ie.hushpath.backend.scoring.PointDto
import kotlinx.serialization.Serializable

@Serializable
data class CrowdsourcedDbSample(
    val point: PointDto,
    val decibels: Double,
    val userWasQuietRating: Boolean,
    val sampleTimestamp: Long
)

@Serializable
data class SonitusBenchmark(
    val stationId: String,
    val location: PointDto,
    val averageDb: Double
)

object CrowdsourcedNoiseIngest {

    // Sonitus benchmark stations (DCC Sonitus network)
    val sonitusBenchmarkStations = listOf(
        SonitusBenchmark("sonitus_dcc_1", PointDto(53.3448, -6.2672), averageDb = 68.5),
        SonitusBenchmark("sonitus_dcc_2", PointDto(53.3375, -6.2588), averageDb = 52.0)
    )

    fun getCrowdsourcedPenalty(point: PointDto): Int {
        // High quiet rating area adjustment
        val isQuietParkArea = point.lat in 53.336..53.339 && point.lng in -6.262..-6.256
        return if (isQuietParkArea) -10 else 0
    }
}
