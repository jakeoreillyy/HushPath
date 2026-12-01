package ie.hushpath.backend.db

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import ie.hushpath.backend.Settings
import kotlinx.coroutines.Dispatchers
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.transactions.experimental.newSuspendedTransaction
import org.jetbrains.exposed.sql.transactions.transaction

/** The setting that chooses the database. Unset, the server uses a local H2 file. */
const val DB_URL_ENV_VAR = "HUSHPATH_DB_URL"

private const val DEFAULT_H2_URL = "jdbc:h2:file:./h2db/hushpath;DB_CLOSE_DELAY=-1;AUTO_SERVER=TRUE"

// Small, so the pool stays well inside a hosted database's connection limit (Supabase's session pooler caps
// clients at its pool size, shared by every server pointed at it). An idle server shrinks to one connection.
private const val MAX_POOL_SIZE = 5
private const val MIN_IDLE = 1

// A hosted pooler closes connections that sit idle, so a pooled one can be dead by the next request. Retiring
// connections early (Hikari already pings idle ones every 2 minutes by default) keeps the first request after a
// quiet spell from failing.
private const val MAX_LIFETIME_MS = 5 * 60 * 1000L

internal data class DbConfig(val url: String) {
    // A Postgres database is changed only by the migrations in supabase/migrations, never by the server.
    val isPostgres: Boolean get() = url.startsWith("jdbc:postgresql:")
}

/**
 * Picks the database, in this order: the test database URL, then [DB_URL_ENV_VAR] (Postgres or H2), then the
 * local H2 file so a fresh checkout runs with no setup. A Postgres URL carries its own user and password,
 * so the whole connection is one setting. A test URL, even a blank one, never falls through to the
 * environment, since the tests delete every row. [env] gives values as [Settings.get] does: trimmed, with
 * blanks as null. The error messages never repeat the URL, which holds a password.
 */
internal fun resolveDbConfig(testUrl: String?, env: (String) -> String?): DbConfig {
    if (testUrl != null) return DbConfig(testUrl.trim())

    val config = DbConfig(env(DB_URL_ENV_VAR) ?: return DbConfig(DEFAULT_H2_URL))
    require(config.isPostgres || config.url.startsWith("jdbc:h2:")) {
        "$DB_URL_ENV_VAR must be a JDBC URL such as " +
            "jdbc:postgresql://host:5432/postgres?user=<user>&password=<password>&sslmode=require"
    }
    require(!config.isPostgres || ("user=" in config.url && "password=" in config.url)) {
        "$DB_URL_ENV_VAR must include the user and password, as ?user=<user>&password=<password>&sslmode=require " +
            "(percent-encode any special characters in the password)"
    }
    return config
}

object DatabaseFactory {
    // One pool for the whole process: the tests start the application many times, and each start reuses it.
    // test-db-url.txt (src/test/resources) is only on the classpath when tests run, with any
    // runner, so tests use an in-memory database and never touch the dev server's file database.
    private val config by lazy {
        resolveDbConfig(javaClass.getResource("/test-db-url.txt")?.readText(), Settings::get)
    }

    private val database by lazy {
        Database.connect(HikariDataSource(HikariConfig().apply {
            jdbcUrl = config.url
            maximumPoolSize = MAX_POOL_SIZE
            minimumIdle = MIN_IDLE
            maxLifetime = MAX_LIFETIME_MS
        }))
    }

    // Only the local H2 file and the tests build their tables here. Postgres (Supabase) is changed by the
    // migrations in supabase/migrations, so a server on an old branch can't alter the shared schema.
    // createMissingTablesAndColumns is deprecated in Exposed in favour of a migration tool, but it is the
    // simplest way to keep the throwaway H2 file up to date. withLogs = false, since otherwise every start logs
    // timings and warns about the indexes H2 adds for foreign keys.
    @Suppress("DEPRECATION")
    fun init() {
        transaction(database) {
            if (!config.isPostgres) {
                SchemaUtils.createMissingTablesAndColumns(
                    UsersTable, FriendsTable, WalksTable, HiddenWalksTable, UserPreferencesTable, withLogs = false
                )
            }
        }
    }

    suspend fun <T> dbQuery(block: suspend () -> T): T =
        newSuspendedTransaction(Dispatchers.IO) { block() }
}
