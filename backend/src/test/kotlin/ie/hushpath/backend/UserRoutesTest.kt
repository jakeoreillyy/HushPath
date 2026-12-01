package ie.hushpath.backend

import ie.hushpath.backend.db.DatabaseFactory
import ie.hushpath.backend.db.DatabaseFactory.dbQuery
import ie.hushpath.backend.db.FriendsTable
import ie.hushpath.backend.db.UserPreferencesTable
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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class UserRoutesTest {

    @Before
    fun cleanDatabase() {
        DatabaseFactory.init()
        clearTables()
    }

    // Preferences reference users, and the other test classes delete users without deleting preferences first.
    @After
    fun removePreferences() {
        clearTables()
    }

    private fun clearTables() {
        runBlocking {
            dbQuery {
                ie.hushpath.backend.db.HiddenWalksTable.deleteAll()
                UserPreferencesTable.deleteAll()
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

    private suspend fun HttpClient.savePreferences(token: String, prefs: UserPreferencesDto): HttpResponse =
        put("/user/preferences") {
            contentType(ContentType.Application.Json)
            bearerAuth(token)
            setBody(prefs)
        }

    private suspend fun HttpClient.storedDetour(token: String): Float =
        get("/user/preferences") { bearerAuth(token) }
            .body<ApiResponse<UserPreferencesDto>>().data!!.defaultDetour

    @Test
    fun detoursAtEitherEndOfTheSliderAreSaved() = testApplication {
        application { module() }
        val client = jsonClient()
        val token = client.registerToken()

        for (detour in listOf(1f, 2f)) {
            assertEquals(HttpStatusCode.OK, client.savePreferences(token, UserPreferencesDto(defaultDetour = detour)).status)
            assertEquals(detour, client.storedDetour(token), 0f)
        }
    }

    @Test
    fun detoursOutsideTheSliderAreRejectedWithoutBeingStored() = testApplication {
        application { module() }
        val client = jsonClient()
        val token = client.registerToken()
        client.savePreferences(token, UserPreferencesDto(defaultDetour = 1.2f))

        val invalid = listOf(0.99f, 2.01f, 0f, -1f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)
        for (detour in invalid) {
            val response = client.savePreferences(token, UserPreferencesDto(defaultDetour = detour))
            assertEquals("detour $detour", HttpStatusCode.BadRequest, response.status)
            assertEquals("detour $detour", "INVALID_DETOUR", response.body<ApiResponse<UserPreferencesDto>>().code)
        }
        assertEquals(1.2f, client.storedDetour(token), 0f)
    }
}
