package ie.hushpath.backend

import ie.hushpath.backend.db.DatabaseFactory
import ie.hushpath.backend.db.DatabaseFactory.dbQuery
import ie.hushpath.backend.db.FriendsTable
import ie.hushpath.backend.db.UsersTable
import ie.hushpath.backend.db.WalksTable
import ie.hushpath.backend.models.*
import io.ktor.client.call.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.testing.*
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.sql.deleteAll
import org.jetbrains.exposed.sql.selectAll
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AuthRoutesTest {

    @Before
    fun cleanDatabase() {
        DatabaseFactory.init()
        runBlocking {
            dbQuery {
                WalksTable.deleteAll()
                FriendsTable.deleteAll()
                UsersTable.deleteAll()
            }
        }
    }

    private fun ApplicationTestBuilder.jsonClient() = createClient {
        install(ContentNegotiation) { json() }
    }

    private suspend fun io.ktor.client.HttpClient.register(email: String, password: String, username: String? = null) =
        post("/auth/register") {
            contentType(ContentType.Application.Json)
            setBody(AuthRequest(email, password, username))
        }

    private suspend fun io.ktor.client.HttpClient.login(email: String, password: String) =
        post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(AuthRequest(email, password))
        }

    @Test
    fun passwordIsStoredHashedNotPlainText() = testApplication {
        application { module() }
        val client = jsonClient()

        assertEquals(HttpStatusCode.Created, client.register("alice@hushpath.ie", "password123", "alice").status)

        val stored = dbQuery { UsersTable.selectAll().single()[UsersTable.passwordHash] }
        assertNotEquals("password123", stored)
        assertTrue(stored.startsWith("\$2"))
    }

    @Test
    fun loginSucceedsWithCorrectPasswordAndIsCaseInsensitiveOnEmail() = testApplication {
        application { module() }
        val client = jsonClient()
        client.register("alice@hushpath.ie", "password123", "alice")

        val response = client.login("  Alice@HushPath.ie ", "password123")

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("alice@hushpath.ie", response.body<ApiResponse<AuthResponse>>().data!!.user.email)
    }

    @Test
    fun loginFailsWithWrongPassword() = testApplication {
        application { module() }
        val client = jsonClient()
        client.register("alice@hushpath.ie", "password123", "alice")

        val response = client.login("alice@hushpath.ie", "wrong-password")

        assertEquals(HttpStatusCode.Unauthorized, response.status)
        assertEquals("INVALID_CREDENTIALS", response.body<ApiResponse<AuthResponse>>().code)
    }

    @Test
    fun loginFailsForUnknownUser() = testApplication {
        application { module() }
        val client = jsonClient()

        assertEquals(HttpStatusCode.Unauthorized, client.login("nobody@hushpath.ie", "password123").status)
    }

    @Test
    fun duplicateRegistrationIsRejectedEvenWithDifferentEmailCase() = testApplication {
        application { module() }
        val client = jsonClient()
        client.register("alice@hushpath.ie", "password123", "alice")

        val response = client.register("ALICE@hushpath.ie", "other-password", "alice2")

        assertEquals(HttpStatusCode.Conflict, response.status)
        assertEquals("EMAIL_TAKEN", response.body<ApiResponse<AuthResponse>>().code)
    }

    @Test
    fun registerRejectsBlankOrOverlongInput() = testApplication {
        application { module() }
        val client = jsonClient()

        assertEquals(HttpStatusCode.BadRequest, client.register("", "password123").status)
        assertEquals(HttpStatusCode.BadRequest, client.register("alice@hushpath.ie", "  ").status)
        assertEquals(HttpStatusCode.BadRequest, client.register("alice@hushpath.ie", "x".repeat(73)).status)
    }

    @Test
    fun blankUsernameFallsBackToEmailPrefix() = testApplication {
        application { module() }
        val client = jsonClient()

        val response = client.register("alice@hushpath.ie", "password123", "   ")

        assertEquals("alice", response.body<ApiResponse<AuthResponse>>().data!!.user.username)
    }

    @Test
    fun protectedRoutesRequireAValidToken() = testApplication {
        application { module() }
        val client = jsonClient()

        assertEquals(HttpStatusCode.Unauthorized, client.get("/friends").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/walks/feed") { bearerAuth("not-a-real-token") }.status)
    }
}
