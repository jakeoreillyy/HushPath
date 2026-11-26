package ie.hushpath.backend.db

import kotlinx.coroutines.Dispatchers
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.transactions.experimental.newSuspendedTransaction
import org.jetbrains.exposed.sql.transactions.transaction

object DatabaseFactory {
    fun init() {
        val driverClassName = "org.h2.Driver"
        // test-db-url.txt (src/test/resources) is only on the classpath when tests run, with any
        // runner, so tests use an in-memory database and never touch the dev server's file database.
        val jdbcUrl = javaClass.getResource("/test-db-url.txt")?.readText()?.trim()
            ?: "jdbc:h2:file:./h2db/hushpath;DB_CLOSE_DELAY=-1;AUTO_SERVER=TRUE"
        val database = Database.connect(jdbcUrl, driverClassName)

        transaction(database) {
            SchemaUtils.create(UsersTable, FriendsTable, WalksTable, UserPreferencesTable)
        }
    }

    suspend fun <T> dbQuery(block: suspend () -> T): T =
        newSuspendedTransaction(Dispatchers.IO) { block() }
}
