package ie.hushpath.backend

import ie.hushpath.backend.db.DatabaseFactory
import ie.hushpath.backend.db.DatabaseFactory.dbQuery
import ie.hushpath.backend.db.FriendsTable
import ie.hushpath.backend.db.UsersTable
import ie.hushpath.backend.db.WalksTable
import ie.hushpath.backend.models.*
import ie.hushpath.backend.security.JwtConfig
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

        assertEquals(HttpStatusCode.Created, client.register("alice@hushpath.ie", "correct-horse-battery", "alice").status)

        val stored = dbQuery { UsersTable.selectAll().single()[UsersTable.passwordHash] }
        assertNotEquals("correct-horse-battery", stored)
        assertTrue(stored.startsWith("\$2"))
    }

    @Test
    fun loginSucceedsWithCorrectPasswordAndIsCaseInsensitiveOnEmail() = testApplication {
        application { module() }
        val client = jsonClient()
        client.register("alice@hushpath.ie", "correct-horse-battery", "alice")

        val response = client.login("  Alice@HushPath.ie ", "correct-horse-battery")

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("alice@hushpath.ie", response.body<ApiResponse<AuthResponse>>().data!!.user.email)
    }

    @Test
    fun loginFailsWithWrongPassword() = testApplication {
        application { module() }
        val client = jsonClient()
        client.register("alice@hushpath.ie", "correct-horse-battery", "alice")

        val response = client.login("alice@hushpath.ie", "wrong-password")

        assertEquals(HttpStatusCode.Unauthorized, response.status)
        assertEquals("INVALID_CREDENTIALS", response.body<ApiResponse<AuthResponse>>().code)
    }

    @Test
    fun loginFailsForUnknownUser() = testApplication {
        application { module() }
        val client = jsonClient()

        assertEquals(HttpStatusCode.Unauthorized, client.login("nobody@hushpath.ie", "correct-horse-battery").status)
    }

    @Test
    fun duplicateRegistrationIsRejectedEvenWithDifferentEmailCase() = testApplication {
        application { module() }
        val client = jsonClient()
        client.register("alice@hushpath.ie", "correct-horse-battery", "alice")

        val response = client.register("ALICE@hushpath.ie", "other-password", "alice2")

        assertEquals(HttpStatusCode.Conflict, response.status)
        assertEquals("EMAIL_TAKEN", response.body<ApiResponse<AuthResponse>>().code)
    }

    @Test
    fun registerRequiresAtLeastTenCharacterPasswords() = testApplication {
        application { module() }
        val client = jsonClient()

        val tooShort = client.register("alice@hushpath.ie", "123456789")

        assertEquals(HttpStatusCode.BadRequest, tooShort.status)
        assertEquals("PASSWORD_TOO_SHORT", tooShort.body<ApiResponse<AuthResponse>>().code)
        assertEquals(HttpStatusCode.Created, client.register("alice@hushpath.ie", "1234567890").status)
    }

    @Test
    fun registerRejectsBlankOrOverlongInput() = testApplication {
        application { module() }
        val client = jsonClient()

        assertEquals(HttpStatusCode.BadRequest, client.register("", "correct-horse-battery").status)
        assertEquals(HttpStatusCode.BadRequest, client.register("alice@hushpath.ie", "  ").status)
        assertEquals(HttpStatusCode.BadRequest, client.register("alice@hushpath.ie", "x".repeat(73)).status)
    }

    @Test
    fun registerRejectsEmailOrUsernameTooLongForTheirColumns() = testApplication {
        application { module() }
        val client = jsonClient()

        val longEmail = client.register("a".repeat(250) + "@hushpath.ie", "correct-horse-battery")
        val longUsername = client.register("alice@hushpath.ie", "correct-horse-battery", "a".repeat(129))

        assertEquals(HttpStatusCode.BadRequest, longEmail.status)
        assertEquals("EMAIL_TOO_LONG", longEmail.body<ApiResponse<AuthResponse>>().code)
        assertEquals(HttpStatusCode.BadRequest, longUsername.status)
        assertEquals("USERNAME_TOO_LONG", longUsername.body<ApiResponse<AuthResponse>>().code)
        assertEquals(HttpStatusCode.Created, client.register("alice@hushpath.ie", "correct-horse-battery", "a".repeat(128)).status)
    }

    @Test
    fun usernameFromALongEmailPrefixIsCutToFit() = testApplication {
        application { module() }
        val client = jsonClient()

        val response = client.register("b".repeat(200) + "@hushpath.ie", "correct-horse-battery")

        assertEquals(HttpStatusCode.Created, response.status)
        assertEquals("b".repeat(128), response.body<ApiResponse<AuthResponse>>().data!!.user.username)
    }

    @Test
    fun blankUsernameFallsBackToEmailPrefix() = testApplication {
        application { module() }
        val client = jsonClient()

        val response = client.register("alice@hushpath.ie", "correct-horse-battery", "   ")

        assertEquals("alice", response.body<ApiResponse<AuthResponse>>().data!!.user.username)
    }

    @Test
    fun protectedRoutesRequireAValidToken() = testApplication {
        application { module() }
        val client = jsonClient()

        assertEquals(HttpStatusCode.Unauthorized, client.get("/friends").status)
        val badToken = client.get("/walks/feed") { bearerAuth("not-a-real-token") }
        assertEquals(HttpStatusCode.Unauthorized, badToken.status)
        assertEquals("UNAUTHORIZED", badToken.body<ApiResponse<Unit>>().code)
        assertEquals("Bearer realm=\"${JwtConfig.realm}\"", badToken.headers[HttpHeaders.WWWAuthenticate])
    }

    @Test
    fun unknownRoutesAndMethodsGetAnApiResponse() = testApplication {
        application { module() }
        val client = jsonClient()

        val unknownRoute = client.get("/no-such-route")
        val wrongMethod = client.delete("/auth/login")

        assertEquals(HttpStatusCode.NotFound, unknownRoute.status)
        assertEquals("ROUTE_NOT_FOUND", unknownRoute.body<ApiResponse<Unit>>().code)
        assertEquals(HttpStatusCode.MethodNotAllowed, wrongMethod.status)
        assertEquals("METHOD_NOT_ALLOWED", wrongMethod.body<ApiResponse<Unit>>().code)
    }
}
