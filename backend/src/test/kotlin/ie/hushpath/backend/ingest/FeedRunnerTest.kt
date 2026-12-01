package ie.hushpath.backend.ingest

import ie.hushpath.backend.db.DatabaseFactory
import ie.hushpath.backend.db.DatabaseFactory.dbQuery
import ie.hushpath.backend.db.FeedStatusTable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.sql.deleteAll
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FeedRunnerTest {

    private var clock = 1_000_000_000L

    private class TestFeed(override val name: String, private val result: () -> Int) : Feed {
        var calls = 0
        override val every = 6.hours
        override val ttl = 1.hours
        override suspend fun refresh(http: Http): Int {
            calls++
            return result()
        }
    }

    private val runner = FeedRunner(Http(), now = { clock }, attemptWaits = listOf(Duration.ZERO, Duration.ZERO, Duration.ZERO))

    @Before
    fun clean() {
        DatabaseFactory.init()
        runBlocking { dbQuery { FeedStatusTable.deleteAll() } }
    }

    @Test
    fun `a success records when and how many rows`() = runBlocking {
        assertTrue(runner.runOnce(TestFeed("ok") { 42 }))

        val status = FeedStatusStore.all().getValue("ok")
        assertEquals(clock, status.lastSuccessAt)
        assertEquals(42, status.rowCount)
        assertNull(status.lastError)
    }

    @Test
    fun `a failing feed is retried, then its error is kept alongside its last success`() = runBlocking {
        runner.runOnce(TestFeed("flaky") { 7 })
        val firstSuccess = clock
        clock += 60_000
        val failing = TestFeed("flaky") { error("site is down") }

        assertFalse(runner.runOnce(failing))
        assertEquals(3, failing.calls)
        val status = FeedStatusStore.all().getValue("flaky")
        assertEquals("site is down", status.lastError)
        assertEquals(firstSuccess, status.lastSuccessAt)
        assertEquals(7, status.rowCount)
    }

    @Test
    fun `a feed is due straight away the first time, then on its schedule, and sooner after a failure`() {
        val feed = TestFeed("timing") { 1 }

        assertEquals(Duration.ZERO, runner.dueIn(feed, null))
        assertEquals(5.hours, runner.dueIn(feed, FeedStatus(clock - 1.hours.inWholeMilliseconds, clock - 1.hours.inWholeMilliseconds, null, 1)))
        assertEquals(50.minutes, runner.dueIn(feed, FeedStatus(null, clock - 10.minutes.inWholeMilliseconds, "down", 0)))
    }
}
