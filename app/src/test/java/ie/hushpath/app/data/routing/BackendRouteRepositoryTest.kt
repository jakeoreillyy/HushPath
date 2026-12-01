package ie.hushpath.app.data.routing

import ie.hushpath.app.core.DEFAULT_DETOUR
import ie.hushpath.app.core.RouteNotice
import ie.hushpath.app.core.RoutePoint
import ie.hushpath.app.core.SensoryOption
import ie.hushpath.app.data.api.ClientApiResponse
import ie.hushpath.app.data.api.ClientPoint
import ie.hushpath.app.data.api.ClientRouteCompareRequest
import ie.hushpath.app.data.api.ClientRouteComparison
import ie.hushpath.app.data.api.ClientScoredRoute
import ie.hushpath.app.ui.routecompare.message
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackendRouteRepositoryTest {
    private val from = RoutePoint(53.34, -6.26)
    private val to = RoutePoint(53.35, -6.25)

    private val short = WalkingRoute(listOf(from, to), distanceMeters = 1000, durationSeconds = 720)
    private val long = WalkingRoute(listOf(from, RoutePoint(53.345, -6.27), to), distanceMeters = 1300, durationSeconds = 960)

    private fun scored(id: String, quiet: Int?, shortest: Boolean, recommended: Boolean, meters: Double, seconds: Double) =
        ClientScoredRoute(id, meters, seconds, quiet, shortScore = if (shortest) 100 else 77, confidence = 64,
            extraMinutes = if (shortest) 0 else 4, isShortest = shortest, isRecommended = recommended)

    private class Recorder(var response: ClientApiResponse<ClientRouteComparison>) {
        var requests = mutableListOf<ClientRouteCompareRequest>()
        suspend fun score(request: ClientRouteCompareRequest): ClientApiResponse<ClientRouteComparison> {
            requests += request
            return response
        }
    }

    private fun repository(recorder: Recorder, fetches: MutableList<Int> = mutableListOf()) =
        BackendRouteRepository({ _, _ -> fetches += 1; listOf(short, long) }, recorder::score, now = { 0L })

    @Test
    fun usesTheServersScoresAndPicks() = runBlocking {
        val recorder = Recorder(ClientApiResponse(true, ClientRouteComparison(listOf(
            scored("1", 82, shortest = false, recommended = true, meters = 1300.0, seconds = 960.0),
            scored("0", 54, shortest = true, recommended = false, meters = 1000.0, seconds = 720.0)
        ))))

        val comparison = repository(recorder).compare(from, to, 1.5f, emptySet())

        assertEquals(82, comparison.quiet.score)
        assertEquals(64, comparison.quiet.confidenceScore)
        assertEquals(54, comparison.shortest.score)
        assertEquals(16, comparison.quiet.minutes)
        assertEquals(4, comparison.extraMinutes)
        assertEquals(long.path, comparison.quiet.path)
        assertNull(comparison.notice)
    }

    @Test
    fun sendsEveryCandidateWithTheSettings() = runBlocking {
        val recorder = Recorder(ClientApiResponse(false, code = "SCORING_DATA_UNAVAILABLE"))

        repository(recorder).compare(from, to, 1.8f, setOf(SensoryOption.LIT_STREETS, SensoryOption.AVOID_BUSY))

        val request = recorder.requests.single()
        assertEquals(listOf("0", "1"), request.candidates.map { it.id })
        assertEquals(1000.0, request.candidates[0].distanceMeters, 0.0)
        assertEquals(1.8f, request.detourCap)
        assertTrue(request.onlyLit && request.avoidBusy)
        assertTrue(!request.avoidSteps && !request.preferParks)
    }

    @Test
    fun withNoScoringDataShowsTheShortestRouteUnscored() = runBlocking {
        val recorder = Recorder(ClientApiResponse(false, code = "SCORING_DATA_UNAVAILABLE"))

        val comparison = repository(recorder).compare(from, to, DEFAULT_DETOUR, emptySet())

        assertNull(comparison.quiet.score)
        assertEquals(short.path, comparison.quiet.path)
        assertTrue(comparison.isSameRoute)
    }

    @Test
    fun anyOtherFailureIsAnError() {
        val recorder = Recorder(ClientApiResponse(false))
        try {
            runBlocking { repository(recorder).compare(from, to, DEFAULT_DETOUR, emptySet()) }
            fail("Expected Failed")
        } catch (_: RouteException.Failed) {
        }
    }

    @Test
    fun aNoticeComesThroughWhenAFilterLeavesNoRoute() = runBlocking {
        val recorder = Recorder(ClientApiResponse(true, ClientRouteComparison(emptyList(), notice = "NO_LIT_ROUTE_WITHIN_CAP")))

        val comparison = repository(recorder).compare(from, to, DEFAULT_DETOUR, setOf(SensoryOption.LIT_STREETS))

        assertEquals(RouteNotice.NO_LIT_ROUTE_WITHIN_CAP, comparison.notice)
        assertNull(comparison.quiet.score)
    }

    @Test
    fun whenAFilterBlocksEverythingTheShortestRouteIsShownWithItsScoresAndTheNotice() = runBlocking {
        val recorder = Recorder(ClientApiResponse(true, ClientRouteComparison(listOf(
            scored("0", 61, shortest = true, recommended = true, meters = 1000.0, seconds = 720.0)
        ), notice = "NO_LIT_ROUTE_WITHIN_CAP")))

        val comparison = repository(recorder).compare(from, to, DEFAULT_DETOUR, setOf(SensoryOption.LIT_STREETS))

        assertEquals(RouteNotice.NO_LIT_ROUTE_WITHIN_CAP, comparison.notice)
        assertEquals(61, comparison.quiet.score)
        assertEquals(64, comparison.quiet.confidenceScore)
        assertTrue(comparison.isSameRoute)
    }

    @Test
    fun anUnknownNoticeIsIgnoredNotFatal() = runBlocking {
        val recorder = Recorder(ClientApiResponse(true, ClientRouteComparison(listOf(
            scored("0", 70, shortest = true, recommended = true, meters = 1000.0, seconds = 720.0)
        ), notice = "SOMETHING_NEW")))

        assertNull(repository(recorder).compare(from, to, DEFAULT_DETOUR, emptySet()).notice)
    }

    @Test
    fun dragsOfTheSliderReuseGooglesRoutes() = runBlocking {
        val fetches = mutableListOf<Int>()
        val repo = repository(Recorder(ClientApiResponse(false, code = "SCORING_DATA_UNAVAILABLE")), fetches)

        repo.compare(from, to, 1.2f, emptySet())
        repo.compare(from, to, 1.9f, emptySet())

        assertEquals(1, fetches.size)
    }

    @Test
    fun routesTheServerMadeComeBackWithTheirOwnPaths() = runBlocking {
        val serverPath = listOf(ClientPoint(53.341, -6.255), ClientPoint(53.342, -6.258), ClientPoint(53.345, -6.259))
        val recorder = Recorder(ClientApiResponse(true, ClientRouteComparison(listOf(
            scored("own-0", 80, shortest = false, recommended = true, meters = 1100.0, seconds = 840.0).copy(path = serverPath),
            scored("0", 54, shortest = true, recommended = false, meters = 1000.0, seconds = 720.0)
        ))))

        val comparison = repository(recorder).compare(from, to, 1.5f, emptySet())

        assertEquals(serverPath.map { RoutePoint(it.lat, it.lng) }, comparison.quiet.path)
        assertTrue(comparison.quiet.steps.isEmpty())
        assertEquals(short.path, comparison.shortest.path)
        assertEquals(from.lat, recorder.requests.single().origin.lat, 0.0)
        assertEquals(to.lng, recorder.requests.single().destination.lng, 0.0)
    }

    @Test
    fun aServerRouteWithNoPathIsAnError() {
        val recorder = Recorder(ClientApiResponse(true, ClientRouteComparison(listOf(
            scored("own-0", 80, shortest = true, recommended = true, meters = 1000.0, seconds = 720.0)
        ))))
        try {
            runBlocking { repository(recorder).compare(from, to, DEFAULT_DETOUR, emptySet()) }
            fail("Expected Failed")
        } catch (_: RouteException.Failed) {
        }
    }

    @Test
    fun everyNoticeHasItsOwnMessage() {
        assertEquals(RouteNotice.entries.size, RouteNotice.entries.map { it.message() }.toSet().size)
    }
}
