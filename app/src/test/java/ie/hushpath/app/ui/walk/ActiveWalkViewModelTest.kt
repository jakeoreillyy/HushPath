package ie.hushpath.app.ui.walk

import ie.hushpath.app.core.RoutePoint
import ie.hushpath.app.data.api.ClientUserDto
import ie.hushpath.app.data.api.HushPathApiClient
import ie.hushpath.app.data.db.WalkHistoryEntity
import ie.hushpath.app.data.location.WalkTracker
import ie.hushpath.app.data.repository.WalkHistoryWriter
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private val Summary = WalkSummary(distanceKm = 1.2f, durationMinutes = 15, score = 80, sensoryTags = "AVOID_STEPS", steps = 1600)

// The shared tracker reads the Android clock, which unit tests don't have.
private fun newVm(
    walks: WalkHistoryWriter,
    client: HushPathApiClient,
    clock: () -> Long = System::currentTimeMillis,
    tracker: WalkTracker = WalkTracker { 0L }
) = ActiveWalkViewModel(walks, client, clock, tracker)

/** Records walks, each save waiting until [gate] is completed (already done by default). */
private class FakeWalks(val gate: CompletableDeferred<Unit> = CompletableDeferred(Unit)) : WalkHistoryWriter {
    val saved = mutableListOf<WalkHistoryEntity>()

    override suspend fun insertWalk(walk: WalkHistoryEntity) {
        gate.await()
        saved += walk
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ActiveWalkViewModelTest {

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    // The mock engine answers on its own thread, so wait for the request to finish.
    private fun ActiveWalkViewModel.awaitShared() =
        runBlocking { withTimeout(5_000) { shareState.first { it != ShareState.SENDING } } }

    private fun api(status: HttpStatusCode, body: String) =
        HushPathApiClient("http://test", MockEngine { respond(body, status, jsonHeaders) }).apply { authToken = "t" }

    @Test
    fun shareSucceeds() {
        val vm = newVm(FakeWalks(), api(HttpStatusCode.OK, """{"success":true,"data":"ok"}"""))

        vm.shareWalk("Trinity", Summary)
        vm.awaitShared()

        assertEquals(ShareState.SHARED, vm.shareState.value)
    }

    @Test
    fun sharingMidWalkSendsThePlanNotThePartWalkedSoFar() {
        var sent = ""
        val client = HushPathApiClient("http://test", MockEngine { request ->
            sent = (request.body as TextContent).text
            respond("""{"success":true,"data":"ok"}""", HttpStatusCode.OK, jsonHeaders)
        }).apply { authToken = "t" }
        val tracker = WalkTracker { 0L }
        val vm = newVm(FakeWalks(), client, tracker = tracker)
        // About 200 m of the planned 1.2 km walked so far.
        tracker.onFix(RoutePoint(53.35, -6.26), 5f)
        tracker.onFix(RoutePoint(53.3518, -6.26), 5f)

        vm.shareWalk("Trinity", Summary)
        vm.awaitShared()

        assertTrue(sent, sent.contains("\"distanceKm\":1.2"))
        assertTrue(sent, sent.contains("\"durationMinutes\":15"))
    }

    @Test
    fun shareFailureIsReported() {
        val vm = newVm(
            FakeWalks(),
            api(HttpStatusCode.InternalServerError, """{"success":false,"error":"x"}""")
        )

        vm.shareWalk("Trinity", Summary)
        vm.awaitShared()

        assertEquals(ShareState.FAILED, vm.shareState.value)
    }

    @Test
    fun expiredSessionIsReported() {
        val vm = newVm(FakeWalks(), api(HttpStatusCode.Unauthorized, ""))

        vm.shareWalk("Trinity", Summary)
        vm.awaitShared()

        assertEquals(ShareState.SESSION_EXPIRED, vm.shareState.value)
        assertFalse(vm.canShare)
    }

    @Test
    fun guestsCannotShare() {
        val client = api(HttpStatusCode.OK, "").apply { continueAsGuest() }

        assertFalse(newVm(FakeWalks(), client).canShare)
    }

    @Test
    fun stoppingSavesTheWalkForTheLocalUserThenEnds() {
        val walks = FakeWalks()
        val client = api(HttpStatusCode.OK, "").apply { currentUser = ClientUserDto("u1", "Ann", "a@b.ie") }
        val vm = newVm(walks, client, clock = { 42L })

        vm.stopWalk(Summary, "Home", "Trinity")

        val walk = walks.saved.single()
        assertEquals("u1", walk.userId)
        assertEquals("Home", walk.startLocation)
        assertEquals("Trinity", walk.destination)
        assertEquals(42L, walk.timestamp)
        assertEquals(80, walk.score)
        assertEquals(1600, walk.steps)
        assertTrue(vm.walkEnded.value)
    }

    @Test
    fun walkEndsOnlyAfterTheSaveFinishes() {
        val walks = FakeWalks(CompletableDeferred())
        val vm = newVm(walks, api(HttpStatusCode.OK, ""))

        vm.stopWalk(Summary, "Home", "Trinity")
        assertFalse(vm.walkEnded.value)

        walks.gate.complete(Unit)
        assertTrue(vm.walkEnded.value)
    }

    @Test
    fun aSecondStopWhileSavingIsIgnored() {
        val walks = FakeWalks(CompletableDeferred())
        val vm = newVm(walks, api(HttpStatusCode.OK, ""))

        vm.stopWalk(Summary, "Home", "Trinity")
        vm.stopWalk(Summary, "Home", "Trinity")
        walks.gate.complete(Unit)

        assertEquals(1, walks.saved.size)
        assertTrue(vm.walkEnded.value)
    }

    @Test
    fun stoppingWithoutARouteSavesNothingButStillEnds() {
        val walks = FakeWalks()
        val vm = newVm(walks, api(HttpStatusCode.OK, ""))

        vm.stopWalk(null, "Home", "Trinity")

        assertTrue(walks.saved.isEmpty())
        assertTrue(vm.walkEnded.value)
    }

    @Test
    fun aMeasuredWalkIsSavedWithWhatWasMeasured() {
        val walks = FakeWalks()
        val tracker = WalkTracker { 0L }
        val vm = newVm(walks, api(HttpStatusCode.OK, ""), tracker = tracker)
        // About 200 m of the planned 1.2 km.
        tracker.onFix(RoutePoint(53.35, -6.26), 5f)
        tracker.onFix(RoutePoint(53.3518, -6.26), 5f)

        vm.stopWalk(Summary, "Home", "Trinity")

        assertEquals(0.2f, walks.saved.single().distanceKm, 0.01f)
    }

    @Test
    fun aMeasuredWalkThatWentNowhereIsNotSavedButStillEnds() {
        val walks = FakeWalks()
        val tracker = WalkTracker { 0L }
        val vm = newVm(walks, api(HttpStatusCode.OK, ""), tracker = tracker)
        // Started and stopped on the spot: about 20 m measured.
        tracker.onFix(RoutePoint(53.35, -6.26), 5f)
        tracker.onFix(RoutePoint(53.3502, -6.26), 5f)

        vm.stopWalk(Summary, "Home", "Trinity")

        assertTrue(walks.saved.isEmpty())
        assertTrue(vm.walkEnded.value)
    }
}
