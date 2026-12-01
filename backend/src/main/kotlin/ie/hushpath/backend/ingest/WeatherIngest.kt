package ie.hushpath.backend.ingest

import kotlinx.serialization.Serializable

@Serializable
data class MetEireannWarning(
    val level: String, // YELLOW, ORANGE, RED
    val headline: String,
    val description: String
)

@Serializable
data class WeatherComfortData(
    val warningBanner: MetEireannWarning?,
    val rainMmPerHour: Double,
    val windKmh: Int,
    val comfortPenalty: Int
)

object WeatherIngest {

    fun getWeatherComfort(rainMmPerHour: Double = 0.0, windKmh: Int = 15, mockWarning: MetEireannWarning? = null): WeatherComfortData {
        val penalty = when {
            rainMmPerHour > 5.0 || windKmh > 50 -> 5
            rainMmPerHour > 1.0 || windKmh > 30 -> 3
            else -> 0
        }

        return WeatherComfortData(
            warningBanner = mockWarning,
            rainMmPerHour = rainMmPerHour,
            windKmh = windKmh,
            comfortPenalty = penalty
        )
    }
}
