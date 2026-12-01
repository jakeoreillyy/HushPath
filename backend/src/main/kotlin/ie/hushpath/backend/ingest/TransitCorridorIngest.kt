package ie.hushpath.backend.ingest

import ie.hushpath.backend.scoring.PointDto
import kotlinx.serialization.Serializable

@Serializable
data class TransitCorridorData(
    val lineName: String,
    val isLuasOrBusCorridor: Boolean,
    val noisePenalty: Int
)

object TransitCorridorIngest {

    fun getTransitNoisePenalty(point: PointDto): TransitCorridorData {
        // Luas Green Line corridor (St Stephen's Green -> Dawson St -> College Green)
        val isLuasGreen = point.lat in 53.338..53.346 && point.lng in -6.259..-6.257
        // Luas Red Line corridor (Abbey St -> Jervis -> Smithfield)
        val isLuasRed = point.lat in 53.348..53.350 && point.lng in -6.275..-6.258

        val (lineName, penalty) = when {
            isLuasGreen -> "Luas Green Line Corridor" to 12
            isLuasRed -> "Luas Red Line Corridor" to 12
            else -> "Standard Route" to 0
        }

        return TransitCorridorData(
            lineName = lineName,
            isLuasOrBusCorridor = penalty > 0,
            noisePenalty = penalty
        )
    }
}
