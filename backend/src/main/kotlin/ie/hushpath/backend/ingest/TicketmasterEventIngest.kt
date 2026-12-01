package ie.hushpath.backend.ingest

import ie.hushpath.backend.scoring.PointDto
import ie.hushpath.backend.scoring.RouteScoringEngine
import io.ktor.client.call.body
import io.ktor.client.request.get
import kotlinx.serialization.Serializable

@Serializable
data class DublinVenueEvent(
    val venueName: String,
    val eventName: String,
    val venueLocation: PointDto,
    val startTimeEpochMs: Long,
    val endTimeEpochMs: Long,
    val radiusMeters: Double = 500.0
)

@Serializable
data class VenuePenaltyResult(
    val hasActiveEvent: Boolean,
    val venueName: String? = null,
    val eventName: String? = null,
    val crowdPenalty: Int = 0
)

object TicketmasterEventIngest {

    private const val BEFORE_START_WINDOW_MS = 90 * 60_000L // 90 min before start
    private const val AFTER_END_WINDOW_MS = 60 * 60_000L // 60 min after end

    // Known Dublin event venues
    val knownVenues = listOf(
        PointDto(53.3466, -6.2286) to "3Arena",
        PointDto(53.3607, -6.2517) to "Croke Park",
        PointDto(53.3442, -6.2393) to "Bord Gáis Energy Theatre",
        PointDto(53.3352, -6.2284) to "Aviva Stadium"
    )

    suspend fun fetchActiveEventsLive(apiUrl: String? = System.getenv("EVENTS_API_URL"), now: Long): List<DublinVenueEvent> {
        val liveEvents = runCatching {
            if (apiUrl.isNullOrBlank()) null
            else {
                HttpClientProvider.client.get(apiUrl).body<List<DublinVenueEvent>>()
            }
        }.getOrNull()

        return liveEvents ?: mockSampleEvents(now)
    }

    fun checkVenueProximityPenalty(
        point: PointDto,
        currentTimeEpochMs: Long,
        activeEvents: List<DublinVenueEvent> = mockSampleEvents(currentTimeEpochMs)
    ): VenuePenaltyResult {
        for (event in activeEvents) {
            val activeStart = event.startTimeEpochMs - BEFORE_START_WINDOW_MS
            val activeEnd = event.endTimeEpochMs + AFTER_END_WINDOW_MS

            if (currentTimeEpochMs in activeStart..activeEnd) {
                val distanceMeters = RouteScoringEngine.metersBetween(point, event.venueLocation)
                if (distanceMeters <= event.radiusMeters) {
                    val penalty = if (distanceMeters <= 200.0) 25 else 15
                    return VenuePenaltyResult(
                        hasActiveEvent = true,
                        venueName = event.venueName,
                        eventName = event.eventName,
                        crowdPenalty = penalty
                    )
                }
            }
        }

        return VenuePenaltyResult(hasActiveEvent = false)
    }

    private fun mockSampleEvents(now: Long): List<DublinVenueEvent> {
        // Active concert at 3Arena around now
        return listOf(
            DublinVenueEvent(
                venueName = "3Arena",
                eventName = "Live Concert",
                venueLocation = PointDto(53.3466, -6.2286),
                startTimeEpochMs = now - 30 * 60_000L,
                endTimeEpochMs = now + 90 * 60_000L
            )
        )
    }
}
