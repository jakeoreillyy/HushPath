package ie.hushpath.backend.scoring

import kotlinx.serialization.Serializable

@Serializable
data class StreetSegment(
    val id: String,
    val roadClass: String = "residential",
    val speedLimitKmh: Int = 30,
    val isLit: Boolean = true,
    val hasSteps: Boolean = false,
    val ldenDb: Double? = null,
    val isNearGreenSpace: Boolean = false
)

@Serializable
data class SegmentPenaltyResult(
    val roadAttributePenalty: Int,
    val ldenPenalty: Int,
    val greenBonus: Int,
    val totalPenalty: Int,
    val score: Int
)

object SegmentNoiseModel {

    fun calculatePenalty(segment: StreetSegment): SegmentPenaltyResult {
        val roadPenalty = when (segment.roadClass.lowercase()) {
            "motorway", "trunk" -> 35
            "primary" -> 25
            "secondary" -> 18
            "tertiary" -> 10
            "residential" -> 5
            "footway", "pedestrian", "path", "steps" -> 0
            else -> 10
        }

        val ldenPenalty = when {
            segment.ldenDb == null -> 0
            segment.ldenDb >= 75.0 -> 35
            segment.ldenDb >= 65.0 -> 25
            segment.ldenDb >= 55.0 -> 15
            else -> 0
        }

        val greenBonus = if (segment.isNearGreenSpace) 15 else 0

        val netPenalty = (roadPenalty + ldenPenalty - greenBonus).coerceIn(0, 100)
        val score = (100 - netPenalty).coerceIn(0, 100)

        return SegmentPenaltyResult(
            roadAttributePenalty = roadPenalty,
            ldenPenalty = ldenPenalty,
            greenBonus = greenBonus,
            totalPenalty = netPenalty,
            score = score
        )
    }
}
