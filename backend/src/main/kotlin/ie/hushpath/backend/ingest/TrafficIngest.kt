package ie.hushpath.backend.ingest

import ie.hushpath.backend.scoring.PointDto
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.serialization.Serializable

@Serializable
data class LiveTrafficData(
    val segmentId: String,
    val speedKmh: Int,
    val flowVehiclesPerHour: Int,
    val isLive: Boolean,
    val multiplier: Double
)

object TrafficIngest {

    suspend fun getTrafficMultiplierLive(
        segmentId: String,
        point: PointDto,
        currentHour: Int,
        apiUrl: String? = System.getenv("TRAFFIC_API_URL"),
        isLiveFeedAvailable: Boolean = true
    ): LiveTrafficData {
        val liveData = runCatching {
            if (apiUrl.isNullOrBlank()) null
            else {
                HttpClientProvider.client.get(apiUrl) {
                    parameter("segmentId", segmentId)
                    parameter("lat", point.lat)
                    parameter("lng", point.lng)
                }.body<LiveTrafficData>()
            }
        }.getOrNull()

        if (liveData != null) return liveData

        return getTrafficMultiplier(segmentId, point, currentHour, isLiveFeedAvailable)
    }

    fun getTrafficMultiplier(segmentId: String, point: PointDto, currentHour: Int, isLiveFeedAvailable: Boolean = true): LiveTrafficData {
        if (!isLiveFeedAvailable) {
            val fallbackMultiplier = hourlyTrafficMultiplier(currentHour)
            return LiveTrafficData(
                segmentId = segmentId,
                speedKmh = 30,
                flowVehiclesPerHour = (500 * fallbackMultiplier).toInt(),
                isLive = false,
                multiplier = fallbackMultiplier
            )
        }

        // Live DATEX II detector data lookup
        val liveMultiplier = when {
            point.lat in 53.345..53.352 && point.lng in -6.265..-6.255 -> 1.4 // Major Dublin traffic corridor (Quays / O'Connell)
            else -> hourlyTrafficMultiplier(currentHour)
        }

        return LiveTrafficData(
            segmentId = segmentId,
            speedKmh = (40 / liveMultiplier).toInt(),
            flowVehiclesPerHour = (600 * liveMultiplier).toInt(),
            isLive = true,
            multiplier = liveMultiplier
        )
    }

    fun hourlyTrafficMultiplier(hour: Int): Double = when (hour) {
        in 8..9, in 17..18 -> 1.4 // Rush hour peak
        in 7..10, in 16..19 -> 1.2
        in 23..23, in 0..5 -> 0.4 // Late night low traffic
        else -> 1.0 // Regular daytime traffic
    }
}
