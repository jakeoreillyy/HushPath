package ie.hushpath.backend.ingest

import ie.hushpath.backend.scoring.PointDto
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
data class AirQualityData(
    val airQualityScore: Int, // 0-100 (100 = best air)
    val pm25UgM3: Double,
    val no2UgM3: Double,
    val stationName: String,
    val penalty: Int
)

object AirQualityIngest {

    fun calculateAirQuality(point: PointDto, roadClass: String = "residential"): AirQualityData {
        // Base EPA station measurements in Dublin (Winetavern St / Custom House Quay)
        val isCityCentre = point.lat in 53.342..53.352 && point.lng in -6.265..-6.250

        val (pm25, no2, station) = if (isCityCentre) {
            Triple(12.5, 28.0, "Winetavern St EPA Station")
        } else {
            Triple(6.0, 14.0, "Rathfarnham EPA Station")
        }

        val roadClassAirPenalty = when (roadClass.lowercase()) {
            "motorway", "trunk" -> 20
            "primary" -> 15
            "secondary" -> 10
            "tertiary" -> 5
            else -> 0
        }

        val rawScore = (100 - (pm25 * 2.0 + no2 * 1.2 + roadClassAirPenalty)).roundToInt().coerceIn(0, 100)
        val airPenalty = (100 - rawScore) / 10 // 0..10 penalty for overall quiet model

        return AirQualityData(
            airQualityScore = rawScore,
            pm25UgM3 = pm25,
            no2UgM3 = no2,
            stationName = station,
            penalty = airPenalty
        )
    }
}
