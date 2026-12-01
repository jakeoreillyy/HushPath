package ie.hushpath.backend.db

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

object DatabaseFactory {
    fun init() {
        val testUrl = javaClass.getResource("/test-db-url.txt")?.readText()?.trim()
        val config = resolveDbConfig(testUrl)
        val driverClassName = if (config.isPostgres) "org.postgresql.Driver" else "org.h2.Driver"
        val database = Database.connect(config.url, driverClassName)

        transaction(database) {
            SchemaUtils.create(
                UsersTable, FriendsTable, WalksTable, UserPreferencesTable, HiddenWalksTable,
                FeedStatusTable, StreetCellsTable, VenuesTable, TransitCellsTable, TrafficSitesTable,
                FootfallSitesTable, MonitorsTable, IndustrialSitesTable, ConditionsTable
            )
        }
    }

    suspend fun <T> dbQuery(block: suspend () -> T): T =
        newSuspendedTransaction(Dispatchers.IO) { block() }
}
