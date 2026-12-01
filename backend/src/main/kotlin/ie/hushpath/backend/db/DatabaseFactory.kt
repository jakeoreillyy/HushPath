package ie.hushpath.backend.db

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import kotlinx.coroutines.Dispatchers
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.transactions.experimental.newSuspendedTransaction
import org.jetbrains.exposed.sql.transactions.transaction

const val DB_URL_ENV_VAR = "DATABASE_URL"

data class DatabaseConfig(
    val url: String,
    val isPostgres: Boolean
)

fun resolveDbConfig(testUrl: String?, envProvider: (String) -> String? = { System.getenv(it) }): DatabaseConfig {
    val rawUrl = if (testUrl != null) testUrl else envProvider(DB_URL_ENV_VAR) ?: ""
    val trimmed = rawUrl.trim()
    val url = if (testUrl == null && trimmed.isEmpty()) "jdbc:h2:file:./h2db/hushpath;DB_CLOSE_DELAY=-1;AUTO_SERVER=TRUE" else trimmed

    if (url.isEmpty()) {
        return DatabaseConfig("", false)
    }
    if (url.startsWith("jdbc:postgresql://")) {
        if (!url.contains("user=")) {
            throw IllegalArgumentException("Postgres URL must contain user= credentials")
        }
        return DatabaseConfig(url, true)
    } else if (url.startsWith("postgresql://")) {
        throw IllegalArgumentException("Postgres URL must use jdbc:postgresql:// prefix")
    } else if (url.startsWith("jdbc:h2:")) {
        return DatabaseConfig(url, false)
    } else {
        throw IllegalArgumentException("Unsupported database URL: $url")
    }
}

// Small, so the pool stays well inside a hosted database's connection limit (Supabase's session pooler caps
// clients at its pool size). An idle server shrinks to one connection. A hosted pooler closes idle connections,
// so they are retired early, and the idle timeout stays under the lifetime as Hikari requires.
private const val MAX_POOL_SIZE = 5
private const val MIN_IDLE = 1
private const val MAX_LIFETIME_MS = 5 * 60 * 1000L
private const val IDLE_TIMEOUT_MS = 2 * 60 * 1000L

object DatabaseFactory {
    private val config by lazy {
        resolveDbConfig(javaClass.getResource("/test-db-url.txt")?.readText()?.trim())
    }

    // One pool for the whole process: the tests start the application many times, and each start reuses it.
    // Without a pool, every request would open (and pay the TLS handshake for) a new connection to Supabase.
    private val database by lazy {
        Database.connect(HikariDataSource(HikariConfig().apply {
            jdbcUrl = config.url
            driverClassName = if (config.isPostgres) "org.postgresql.Driver" else "org.h2.Driver"
            maximumPoolSize = MAX_POOL_SIZE
            minimumIdle = MIN_IDLE
            maxLifetime = MAX_LIFETIME_MS
            idleTimeout = IDLE_TIMEOUT_MS
        }))
    }

    fun init() {
        // Only the local H2 file and the tests build their tables here. Postgres (Supabase) is changed only by
        // the migrations in supabase/migrations, which also turn on row level security for each table.
        transaction(database) {
            if (!config.isPostgres) {
                SchemaUtils.create(
                    UsersTable, FriendsTable, WalksTable, UserPreferencesTable, HiddenWalksTable,
                    FeedStatusTable, StreetCellsTable, VenuesTable, TransitCellsTable, TrafficSitesTable,
                    FootfallSitesTable, MonitorsTable, IndustrialSitesTable, ConditionsTable
                )
            }
        }
    }

    suspend fun <T> dbQuery(block: suspend () -> T): T =
        newSuspendedTransaction(Dispatchers.IO) { block() }
}
