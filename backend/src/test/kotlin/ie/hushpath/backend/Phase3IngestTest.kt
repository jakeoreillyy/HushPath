package ie.hushpath.backend

import ie.hushpath.backend.ingest.AirQualityIngest
import ie.hushpath.backend.ingest.IndustrialSitesIngest
import ie.hushpath.backend.ingest.MetEireannWarning
import ie.hushpath.backend.ingest.RoadworksIngest
import ie.hushpath.backend.ingest.TransitCorridorIngest
import ie.hushpath.backend.ingest.WeatherIngest
import ie.hushpath.backend.ingest.irishGridToWgs84
import ie.hushpath.backend.scoring.CandidateRouteInput
import ie.hushpath.backend.scoring.PointDto
import ie.hushpath.backend.scoring.RouteScoringEngine
import ie.hushpath.backend.scoring.SegmentNoiseModel
import ie.hushpath.backend.scoring.StreetSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase3IngestTest {

    @Test
    fun irishGridToWgs84ConvertsCorrectly() {
        // True Origin of Irish Grid (200000 E, 250000 N) -> (53.5 N, -8.0 W)
        val convertedOrigin = irishGridToWgs84(200000.0, 250000.0)
        assertEquals(53.5, convertedOrigin.lat, 0.01)
        assertEquals(-8.0, convertedOrigin.lng, 0.01)

        // Dublin Port area grid
        val portPoint = irishGridToWgs84(318500.0, 234500.0)
        assertTrue(portPoint.lat in 53.3..53.4)
        assertTrue(portPoint.lng in -6.3..-6.1)
    }

    @Test
    fun industrialSiteBufferPenaltyApplied() {
        val dublinPortWgs = irishGridToWgs84(318500.0, 234500.0)
        val penaltyNearby = IndustrialSitesIngest.checkIndustrialBufferPenalty(dublinPortWgs)
        assertEquals(10, penaltyNearby)

        val farAwayPoint = PointDto(53.30, -6.30)
        val penaltyFar = IndustrialSitesIngest.checkIndustrialBufferPenalty(farAwayPoint)
        assertEquals(0, penaltyFar)
    }

    @Test
    fun airQualitySubScoreCalculatedCorrectly() {
        val cityCentre = PointDto(53.345, -6.260)
        val airData = AirQualityIngest.calculateAirQuality(cityCentre, roadClass = "primary")

        assertTrue(airData.airQualityScore in 0..100)
        assertEquals("Winetavern St EPA Station", airData.stationName)
        assertTrue(airData.penalty >= 0)
    }

    @Test
    fun weatherComfortPenaltyAndWarningBanner() {
        val warning = MetEireannWarning("YELLOW", "Wind Warning", "Strong gales expected")
        val weatherData = WeatherIngest.getWeatherComfort(rainMmPerHour = 6.0, windKmh = 55, mockWarning = warning)

        assertEquals(5, weatherData.comfortPenalty)
        assertNotNull(weatherData.warningBanner)
        assertEquals("YELLOW", weatherData.warningBanner?.level)
    }

    @Test
    fun roadworksAndTransitPenaltiesApplied() {
        val oConnellSt = PointDto(53.3480, -6.2580)
        val rwResult = RoadworksIngest.checkRoadworksPenalty(oConnellSt)
        assertTrue(rwResult.hasActiveRoadworks)
        assertEquals(20, rwResult.penalty)

        val luasCorridor = PointDto(53.342, -6.258)
        val transitData = TransitCorridorIngest.getTransitNoisePenalty(luasCorridor)
        assertTrue(transitData.isLuasOrBusCorridor)
        assertEquals(12, transitData.noisePenalty)
    }

    @Test
    fun fullPhase3ScoringMatrixCalculatesAirSubScoreAndWarning() {
        val shortest = CandidateRouteInput(
            id = "shortest",
            path = listOf(PointDto(53.34, -6.26), PointDto(53.35, -6.26)),
            distanceKm = 1.0f,
            durationMinutes = 10
        )

        val warning = MetEireannWarning("YELLOW", "Wind Warning", "Strong gusts")
        val result = RouteScoringEngine.compareAndScore(
            candidates = listOf(shortest),
            detourCap = 1.5f,
            rainMmPerHour = 2.0,
            windKmh = 40,
            weatherWarning = warning
        )

        assertNotNull(result.shortest)
        assertTrue(result.shortest.airQualityScore in 0..100)
        assertNotNull(result.weatherWarning)
        assertEquals("YELLOW", result.weatherWarning?.level)
    }
}
