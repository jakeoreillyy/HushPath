package ie.hushpath.backend.ingest

import ie.hushpath.backend.scoring.PointDto
import kotlinx.serialization.Serializable

@Serializable
data class NightlifeNoiseData(
    val pubDensityScore: Int,
    val isNightlifeActive: Boolean,
    val penalty: Int
)

object NightlifeNoiseIngest {

    fun calculateNightlifePenalty(point: PointDto, currentHour: Int): NightlifeNoiseData {
        // High density pub/bar zones in Dublin (Temple Bar, Camden Street, Dame Street)
        val isTempleBar = point.lat in 53.344..53.347 && point.lng in -6.267..-6.261
        val isCamdenSt = point.lat in 53.334..53.338 && point.lng in -6.267..-6.264
        val isDameSt = point.lat in 53.343..53.345 && point.lng in -6.264..-6.260

        val densityScore = when {
            isTempleBar -> 30
            isCamdenSt || isDameSt -> 20
            else -> 0
        }

        // Nightlife opening hours factor (peak 21:00 to 03:00)
        val timeMultiplier = when (currentHour) {
            in 21..23, in 0..3 -> 1.0 // Peak nightlife hours
            in 18..20 -> 0.6
            in 4..5 -> 0.3
            else -> 0.0 // Closed / daytime
        }

        val isNightlifeActive = timeMultiplier > 0.0 && densityScore > 0
        val penalty = (densityScore * timeMultiplier).toInt()

        return NightlifeNoiseData(
            pubDensityScore = densityScore,
            isNightlifeActive = isNightlifeActive,
            penalty = penalty
        )
    }
}
