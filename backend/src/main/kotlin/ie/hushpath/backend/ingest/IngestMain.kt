package ie.hushpath.backend.ingest

import ie.hushpath.backend.db.DatabaseFactory
import ie.hushpath.backend.geo.Area
import kotlin.system.exitProcess
import kotlinx.coroutines.runBlocking

/**
 * Runs data feeds once, by name, into the database the server would use (`gradlew :backend:runIngest --args="streets"`).
 * With no names it runs them all. Exits with 1 if any feed failed.
 */
fun main(args: Array<String>) {
    DatabaseFactory.init()
    val feeds = dataFeeds(Area.configured())
    val chosen = if (args.isEmpty()) feeds else args.map { name ->
        feeds.find { it.name == name } ?: run {
            System.err.println("No feed named \"$name\". Feeds: ${feeds.joinToString { it.name }}")
            exitProcess(2)
        }
    }
    val failed = Http().use { http ->
        val runner = FeedRunner(http)
        runBlocking { chosen.filterNot { runner.runOnce(it) } }
    }
    if (failed.isNotEmpty()) {
        System.err.println("Failed: ${failed.joinToString { it.name }}")
        exitProcess(1)
    }
}
