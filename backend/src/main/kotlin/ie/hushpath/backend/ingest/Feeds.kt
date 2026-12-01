package ie.hushpath.backend.ingest

import ie.hushpath.backend.db.DatabaseFactory.dbQuery
import ie.hushpath.backend.db.FeedStatusTable
import ie.hushpath.backend.db.MAX_FEED_ERROR_LENGTH
import ie.hushpath.backend.geo.Area
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.batchInsert
import org.jetbrains.exposed.sql.deleteAll
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.statements.BatchInsertStatement
import org.jetbrains.exposed.sql.upsert
import org.slf4j.LoggerFactory

/** One source of scoring data, fetched on its own schedule into its own tables. */
interface Feed {
    val name: String

    /** How often to fetch it. */
    val every: Duration

    /** How long its data still counts after the last successful fetch. After that the scorer treats it as missing. */
    val ttl: Duration

    /** Fetches the data and replaces this feed's rows. Returns how many rows it stored. */
    suspend fun refresh(http: Http): Int
}

/** Every data feed, in the order a first run should fetch them. */
fun dataFeeds(area: Area): List<Feed> = listOf(
    StreetsFeed(area),
    FootfallFeed(area),
    TrafficFeed(area),
    TransitFeed(area),
    IndustryFeed(area),
    MonitorsFeed(area),
    ConditionsFeed(area)
)

/** The feeds' names, as stored in feed_status. */
object FeedNames {
    /** OpenStreetMap: streets, lighting, steps, green space, building sites, pubs and clubs. */
    const val STREETS = "streets"
    const val TRANSIT = "transit"
    const val TRAFFIC = "traffic"
    const val FOOTFALL = "footfall"
    const val INDUSTRY = "industry"
    /** Sonitus sound level and air quality monitors. */
    const val MONITORS = "monitors"
    /** Open-Meteo: rain, wind and air quality for the whole area, right now. */
    const val CONDITIONS = "conditions"
}

data class FeedStatus(val lastSuccessAt: Long?, val lastAttemptAt: Long, val lastError: String?, val rowCount: Int)

object FeedStatusStore {
    suspend fun all(): Map<String, FeedStatus> = dbQuery {
        FeedStatusTable.selectAll().associate { row ->
            row[FeedStatusTable.feed] to FeedStatus(
                row[FeedStatusTable.lastSuccessAt], row[FeedStatusTable.lastAttemptAt], row[FeedStatusTable.lastError], row[FeedStatusTable.rowCount]
            )
        }
    }

    suspend fun recordSuccess(feed: String, rows: Int, at: Long) = dbQuery {
        FeedStatusTable.upsert {
            it[FeedStatusTable.feed] = feed
            it[lastSuccessAt] = at
            it[lastAttemptAt] = at
            it[lastError] = null
            it[rowCount] = rows
        }
    }

    // A failure keeps the last success, so the data it fetched counts until its TTL runs out.
    suspend fun recordFailure(feed: String, error: String, at: Long) = dbQuery {
        val previous = FeedStatusTable.selectAll().where { FeedStatusTable.feed eq feed }.singleOrNull()
        FeedStatusTable.upsert {
            it[FeedStatusTable.feed] = feed
            it[lastSuccessAt] = previous?.get(FeedStatusTable.lastSuccessAt)
            it[lastAttemptAt] = at
            it[lastError] = error.take(MAX_FEED_ERROR_LENGTH)
            it[rowCount] = previous?.get(FeedStatusTable.rowCount) ?: 0
        }
    }
}

/** Replaces every row of [table] with [rows] in one transaction, so readers never see it half-written. */
suspend fun <T> replaceRows(table: Table, rows: Collection<T>, body: BatchInsertStatement.(T) -> Unit): Int = dbQuery {
    table.deleteAll()
    rows.chunked(INSERT_CHUNK).forEach { chunk -> table.batchInsert(chunk, shouldReturnGeneratedValues = false, body = body) }
    rows.size
}

private const val INSERT_CHUNK = 5_000

/** Runs feeds on their schedules, retrying failures, and records each outcome in feed_status. */
class FeedRunner(
    private val http: Http,
    private val onSuccess: suspend (Feed) -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
    /** How long to wait before each attempt: the first straight away, then two retries. */
    private val attemptWaits: List<Duration> = listOf(Duration.ZERO, 30.seconds, 2.minutes)
) {
    private val log = LoggerFactory.getLogger(FeedRunner::class.java)

    fun start(scope: CoroutineScope, feeds: List<Feed>) = feeds.forEach { feed ->
        scope.launch {
            while (isActive) {
                delay(dueIn(feed, FeedStatusStore.all()[feed.name]))
                runOnce(feed)
            }
        }
    }

    /** Tries the feed once for each of [attemptWaits]. Returns whether it succeeded. */
    suspend fun runOnce(feed: Feed): Boolean {
        var lastError: Throwable? = null
        for ((attempt, wait) in attemptWaits.withIndex()) {
            delay(wait)
            try {
                val rows = feed.refresh(http)
                FeedStatusStore.recordSuccess(feed.name, rows, now())
                log.info("Feed ${feed.name} stored $rows rows")
                onSuccess(feed)
                return true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                log.warn("Feed ${feed.name} failed (attempt ${attempt + 1} of ${attemptWaits.size}): ${e.message}")
            }
        }
        FeedStatusStore.recordFailure(feed.name, lastError?.message ?: lastError.toString(), now())
        return false
    }

    internal fun dueIn(feed: Feed, status: FeedStatus?): Duration {
        val elapsed = { from: Long -> (now() - from).milliseconds }
        return when {
            status == null -> Duration.ZERO
            status.lastError != null -> (minOf(feed.every, RETRY_FAILED_AFTER) - elapsed(status.lastAttemptAt)).coerceAtLeast(Duration.ZERO)
            else -> (feed.every - elapsed(status.lastSuccessAt ?: 0)).coerceAtLeast(Duration.ZERO)
        }
    }

    private companion object {
        val RETRY_FAILED_AFTER = 1.hours
    }
}

/** An hour-of-week profile: 168 values, Monday 00:00 first. */
object Profiles {
    const val HOURS_IN_WEEK = 168

    fun encode(values: IntArray): String {
        require(values.size == HOURS_IN_WEEK)
        return values.joinToString(",")
    }

    fun decode(text: String): IntArray = text.split(',').map { it.toInt() }.toIntArray().also { require(it.size == HOURS_IN_WEEK) }

    fun hourOfWeek(time: java.time.ZonedDateTime): Int = (time.dayOfWeek.value - 1) * 24 + time.hour
}
