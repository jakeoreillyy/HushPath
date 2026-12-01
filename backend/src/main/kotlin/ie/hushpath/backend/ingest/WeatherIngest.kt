package ie.hushpath.backend.ingest

import io.ktor.client.call.body
import io.ktor.client.request.get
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

@Serializable
private data class ExternalWeatherResponse(
    val rainMmPerHour: Double = 0.0,
    val windKmh: Int = 15
)

object WeatherIngest {

    suspend fun getWeatherComfortLive(
        apiUrl: String? = System.getenv("WEATHER_API_URL"),
        defaultRain: Double = 0.0,
        defaultWind: Int = 15,
        mockWarning: MetEireannWarning? = null
    ): WeatherComfortData {
        val liveData = runCatching {
            if (apiUrl.isNullOrBlank()) null
            else {
                HttpClientProvider.client.get(apiUrl).body<ExternalWeatherResponse>()
            }
        }.getOrNull()

        val rain = liveData?.rainMmPerHour ?: defaultRain
        val wind = liveData?.windKmh ?: defaultWind

        return getWeatherComfort(rain, wind, mockWarning)
    }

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
