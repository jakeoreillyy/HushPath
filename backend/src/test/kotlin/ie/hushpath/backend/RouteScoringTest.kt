package ie.hushpath.backend

import ie.hushpath.backend.models.ApiResponse
import ie.hushpath.backend.scoring.CandidateRouteInput
import ie.hushpath.backend.scoring.PointDto
import ie.hushpath.backend.scoring.RouteComparisonResult
import ie.hushpath.backend.scoring.RouteScoringEngine
import ie.hushpath.backend.scoring.SegmentNoiseModel
import ie.hushpath.backend.scoring.StreetSegment
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.testApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteScoringTest {

    @Test
    fun segmentPenaltyCalculationsCorrect() {
        val quietFootway = StreetSegment(id = "1", roadClass = "footway", isLit = true, isNearGreenSpace = true)
        val quietPenalty = SegmentNoiseModel.calculatePenalty(quietFootway, point = PointDto(53.30, -6.30))
        assertEquals(0, quietPenalty.roadAttributePenalty)
        assertEquals(15, quietPenalty.greenBonus)
        assertTrue(quietPenalty.score >= 90)

        val noisyMotorway = StreetSegment(id = "2", roadClass = "motorway", ldenDb = 80.0, isNearGreenSpace = false)
        val noisyPenalty = SegmentNoiseModel.calculatePenalty(noisyMotorway, point = PointDto(53.30, -6.30))
        assertEquals(20, noisyPenalty.roadAttributePenalty)
        assertEquals(20, noisyPenalty.ldenPenalty)
        assertTrue(noisyPenalty.score <= 50)
    }

    @Test
    fun detourCapEnforcementRejectsOverCapCandidates() {
        // Baseline 10 min shortest route (1.0 km)
        val shortest = CandidateRouteInput(
            id = "shortest",
            path = listOf(PointDto(53.34, -6.26), PointDto(53.35, -6.26)),
            distanceKm = 1.0f,
            durationMinutes = 10
        )

        // 19 min candidate (within 2.0x cap of 20 min) passing through green space
        val validQuiet = CandidateRouteInput(
            id = "valid_quiet",
            path = listOf(PointDto(53.34, -6.26), PointDto(53.348, -6.258), PointDto(53.35, -6.26)),
            distanceKm = 1.8f,
            durationMinutes = 19
        )

        // 30 min candidate (exceeds 2.0x cap of 20 min)
        val overCapCandidate = CandidateRouteInput(
            id = "over_cap",
            path = listOf(PointDto(53.34, -6.26), PointDto(53.36, -6.28), PointDto(53.35, -6.26)),
            distanceKm = 3.0f,
            durationMinutes = 30
        )

        val result = RouteScoringEngine.compareAndScore(
            candidates = listOf(shortest, validQuiet, overCapCandidate),
            detourCap = 2.0f,
            segmentLookup = { point ->
                if (point.lat in 53.345..53.349) {
                    StreetSegment(id = "quiet", roadClass = "footway", isLit = true, isNearGreenSpace = true)
                } else {
                    StreetSegment(id = "busy", roadClass = "primary", isLit = true, ldenDb = 70.0)
                }
            }
        )

        assertNotNull(result.quiet)
        assertEquals("valid_quiet", result.quiet?.id)
        assertEquals(19, result.quiet?.durationMinutes)
        assertEquals(10, result.shortest.durationMinutes)
        assertNull(result.constraintFailure)
    }

    @Test
    fun onlyLitFilterDiscardsUnlitRoutes() {
        val shortest = CandidateRouteInput(
            id = "shortest",
            path = listOf(PointDto(53.34, -6.26), PointDto(53.35, -6.26)),
            distanceKm = 1.0f,
            durationMinutes = 10
        )

        val unlitCandidate = CandidateRouteInput(
            id = "unlit",
            path = listOf(PointDto(53.34, -6.26), PointDto(53.345, -6.265), PointDto(53.35, -6.26)),
            distanceKm = 1.2f,
            durationMinutes = 12
        )

        // Custom segment lookup where unlit candidate contains unlit segments
        val result = RouteScoringEngine.compareAndScore(
            candidates = listOf(shortest, unlitCandidate),
            detourCap = 2.0f,
            onlyLit = true,
            segmentLookup = { point ->
                StreetSegment(
                    id = "seg_${point.lat}_${point.lng}",
                    isLit = point.lat < 53.342 // false for unlit candidate midpoint
                )
            }
        )

        assertEquals("NO_LIT_ROUTE_WITHIN_CAP", result.constraintFailure)
        assertNull(result.quiet)
    }

    @Test
    fun routeCompareEndpointIntegration() = testApplication {
        application {
            module()
        }
        val client = createClient {
            install(ContentNegotiation) { json() }
        }

        val response = client.post("/routes/compare") {
            contentType(ContentType.Application.Json)
            setBody(
                ie.hushpath.backend.routes.RouteScoreRequest(
                    origin = PointDto(53.34, -6.26),
                    destination = PointDto(53.35, -6.26),
                    detourCap = 1.5f,
                    onlyLit = false
                )
            )
        }

        assertEquals(HttpStatusCode.OK, response.status)
        val apiResponse = response.body<ApiResponse<RouteComparisonResult>>()
        assertTrue(apiResponse.success)
        assertNotNull(apiResponse.data)
        assertNotNull(apiResponse.data?.shortest)
    }
}
