package ie.hushpath.backend

import ie.hushpath.backend.db.DatabaseFactory
import ie.hushpath.backend.db.DatabaseFactory.dbQuery
import ie.hushpath.backend.db.FriendsTable
import ie.hushpath.backend.db.UsersTable
import ie.hushpath.backend.db.WalksTable
import ie.hushpath.backend.models.*
import io.ktor.client.HttpClient
import io.ktor.client.call.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.testing.*
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.sql.deleteAll
import org.jetbrains.exposed.sql.selectAll
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class WalkRoutesTest {

    @Before
    fun cleanDatabase() {
        DatabaseFactory.init()
        runBlocking {
            dbQuery {
                ie.hushpath.backend.db.HiddenWalksTable.deleteAll()
                ie.hushpath.backend.db.UserPreferencesTable.deleteAll()
                WalksTable.deleteAll()
                FriendsTable.deleteAll()
                UsersTable.deleteAll()
            }
        }
    }

    private fun ApplicationTestBuilder.jsonClient() = createClient {
        install(ContentNegotiation) { json() }
    }

    private suspend fun HttpClient.registerToken(): String =
        post("/auth/register") {
            contentType(ContentType.Application.Json)
            setBody(AuthRequest("alice@hushpath.ie", "correct-horse-battery", "alice"))
        }.body<ApiResponse<AuthResponse>>().data!!.token

    private suspend fun HttpClient.share(token: String, walk: ShareWalkRequest): HttpResponse =
        post("/walks/share") {
            contentType(ContentType.Application.Json)
            bearerAuth(token)
            setBody(walk)
        }

    private val validWalk = ShareWalkRequest("Grand Canal Dock", 2.1f, 25, "AVOID_STEPS")

    @Test
    fun validWalkIsSharedIncludingTextAtTheColumnLimit() = testApplication {
        application { module() }
        val client = jsonClient()
        val token = client.registerToken()

        assertEquals(HttpStatusCode.Created, client.share(token, validWalk).status)
        assertEquals(
            HttpStatusCode.Created,
            client.share(token, validWalk.copy(destination = "d".repeat(256), sensoryTags = "t".repeat(256))).status
        )
        assertEquals(HttpStatusCode.Created, client.share(token, validWalk.copy(distanceKm = 0f, durationMinutes = 0)).status)
    }

    @Test
    fun invalidWalksAreRejectedWithoutBeingStored() = testApplication {
        application { module() }
        val client = jsonClient()
        val token = client.registerToken()

        val invalid = listOf(
            validWalk.copy(destination = "  "),
            validWalk.copy(destination = "d".repeat(257)),
            validWalk.copy(sensoryTags = "t".repeat(257)),
            validWalk.copy(distanceKm = -1f),
            validWalk.copy(durationMinutes = -5),
        )
        for (walk in invalid) {
            val response = client.share(token, walk)
            assertEquals(HttpStatusCode.BadRequest, response.status)
            assertEquals("INVALID_WALK", response.body<ApiResponse<Unit>>().code)
        }

        assertEquals(0L, dbQuery { WalksTable.selectAll().count() })
    }

    @Test
    fun feedListsNewestWalksFirstWithTheWalkersName() = testApplication {
        application { module() }
        val client = jsonClient()
        val token = client.registerToken()
        // Shared back to back, so some may have the same timestamp; the newest still comes first.
        listOf("First", "Second", "Third").forEach { client.share(token, validWalk.copy(destination = it)) }

        val feed = client.get("/walks/feed") { bearerAuth(token) }.body<ApiResponse<List<SharedWalkDto>>>().data!!

        assertEquals(listOf("Third", "Second", "First"), feed.map { it.destination })
        assertEquals(setOf("alice"), feed.map { it.senderName }.toSet())
    }
}
