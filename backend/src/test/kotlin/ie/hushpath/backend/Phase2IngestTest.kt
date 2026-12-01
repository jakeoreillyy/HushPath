package ie.hushpath.backend

import ie.hushpath.backend.ingest.DublinVenueEvent
import ie.hushpath.backend.ingest.NightlifeNoiseIngest
import ie.hushpath.backend.ingest.PedestrianCountIngest
import ie.hushpath.backend.ingest.TicketmasterEventIngest
import ie.hushpath.backend.ingest.TrafficIngest
import ie.hushpath.backend.scoring.CandidateRouteInput
import ie.hushpath.backend.scoring.PointDto
import ie.hushpath.backend.scoring.RouteScoringEngine
import ie.hushpath.backend.scoring.StreetSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase2IngestTest {

    @Test
    fun trafficIngestCalculatesHourlyProfileFallback() {
        val rushHourMultiplier = TrafficIngest.hourlyTrafficMultiplier(8)
        val nightMultiplier = TrafficIngest.hourlyTrafficMultiplier(2)

        assertTrue(rushHourMultiplier > nightMultiplier)
        assertEquals(1.4, rushHourMultiplier, 0.01)
        assertEquals(0.4, nightMultiplier, 0.01)

        val fallbackData = TrafficIngest.getTrafficMultiplier(
            segmentId = "seg_1",
            point = PointDto(53.34, -6.26),
            currentHour = 8,
            isLiveFeedAvailable = false
        )
        assertFalse(fallbackData.isLive)
        assertEquals(1.4, fallbackData.multiplier, 0.01)
    }

    @Test
    fun pedestrianCounterDataScalesByZoneAndHour() {
        val templeBarDay = PedestrianCountIngest.getCrowdData(PointDto(53.345, -6.264), currentHour = 14)
        val templeBarNight = PedestrianCountIngest.getCrowdData(PointDto(53.345, -6.264), currentHour = 1)

        assertEquals("Temple Bar", templeBarDay.zoneName)
        assertEquals(4, templeBarDay.measuredMinutesAgo)
        assertTrue(templeBarNight.footfall15Min > templeBarDay.footfall15Min)
    }

    @Test
    fun ticketmasterEventProximityActiveOnlyInWindow() {
        val venuePos = PointDto(53.3466, -6.2286) // 3Arena
        val now = System.currentTimeMillis()

        val activeEvent = DublinVenueEvent(
            venueName = "3Arena",
            eventName = "Concert",
            venueLocation = venuePos,
            startTimeEpochMs = now + 30 * 60_000L, // starts in 30m (within 90m window)
            endTimeEpochMs = now + 150 * 60_000L
        )

        val nearbyPoint = PointDto(53.3468, -6.2288) // within 500m
        val resultActive = TicketmasterEventIngest.checkVenueProximityPenalty(
            point = nearbyPoint,
            currentTimeEpochMs = now,
            activeEvents = listOf(activeEvent)
        )
        assertTrue(resultActive.hasActiveEvent)
        assertEquals("3Arena", resultActive.venueName)
        assertTrue(resultActive.crowdPenalty > 0)

        // Test time 3 hours before start (outside 90m window)
        val resultFuture = TicketmasterEventIngest.checkVenueProximityPenalty(
            point = nearbyPoint,
            currentTimeEpochMs = now - 180 * 60_000L,
            activeEvents = listOf(activeEvent)
        )
        assertFalse(resultFuture.hasActiveEvent)
        assertEquals(0, resultFuture.crowdPenalty)
    }

    @Test
    fun nightlifeNoiseCalculatesTimeOfDayPenalty() {
        val templeBarPoint = PointDto(53.345, -6.264)

        val dayNoise = NightlifeNoiseIngest.calculateNightlifePenalty(templeBarPoint, currentHour = 14)
        val nightNoise = NightlifeNoiseIngest.calculateNightlifePenalty(templeBarPoint, currentHour = 23)

        assertFalse(dayNoise.isNightlifeActive)
        assertEquals(0, dayNoise.penalty)

        assertTrue(nightNoise.isNightlifeActive)
        assertTrue(nightNoise.penalty > 0)
    }

    @Test
    fun routeScoringEngineHandlesLiveFeedsDownGracefully() {
        val shortest = CandidateRouteInput(
            id = "shortest",
            path = listOf(PointDto(53.34, -6.26), PointDto(53.35, -6.26)),
            distanceKm = 1.0f,
            durationMinutes = 10
        )

        // Run scoring with feeds DOWN
        val resultFeedsDown = RouteScoringEngine.compareAndScore(
            candidates = listOf(shortest),
            detourCap = 1.5f,
            isTrafficFeedLive = false,
            isCrowdFeedLive = false
        )

        assertNotNull(resultFeedsDown.shortest)
        assertEquals(60, resultFeedsDown.shortest.confidenceScore) // Lower confidence when feeds down

        // Run scoring with feeds UP
        val resultFeedsUp = RouteScoringEngine.compareAndScore(
            candidates = listOf(shortest),
            detourCap = 1.5f,
            isTrafficFeedLive = true,
            isCrowdFeedLive = true
        )

        assertNotNull(resultFeedsUp.shortest)
        assertEquals(90, resultFeedsUp.shortest.confidenceScore)
    }
}
