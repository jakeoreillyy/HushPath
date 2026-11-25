package ie.hushpath.app.data.api

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HushPathApiClientTest {

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")

    // A client whose every request gets this status and body.
    private fun clientReplying(status: HttpStatusCode, body: String = "") =
        HushPathApiClient(
            baseUrl = "http://test",
            engine = MockEngine { respond(body, status, if (body.isEmpty()) headersOf() else jsonHeaders) }
        )

    @Test
    fun unauthorizedOnASignedInCallMeansTheSessionExpired() = runBlocking {
        val client = clientReplying(HttpStatusCode.Unauthorized).apply { authToken = "old-token" }

        val response = client.getFriends()

        assertFalse(response.success)
        assertEquals(SESSION_EXPIRED, response.code)
        assertNull(client.authToken)
    }

    @Test
    fun aLateUnauthorizedKeepsATokenFromANewerLogin() = runBlocking {
        lateinit var client: HushPathApiClient
        client = HushPathApiClient(
            baseUrl = "http://test",
            // The user logs in again while the request made with the old token is still in flight.
            engine = MockEngine { client.authToken = "new-token"; respond("", HttpStatusCode.Unauthorized) }
        ).apply { authToken = "old-token" }

        val response = client.getFriends()

        assertEquals(SESSION_EXPIRED, response.code)
        assertEquals("new-token", client.authToken)
    }

    @Test
    fun unauthorizedOnLoginIsWrongCredentialsNotAnExpiredSession() = runBlocking {
        val client = clientReplying(
            HttpStatusCode.Unauthorized,
            """{"success":false,"error":"Invalid email or password","code":"INVALID_CREDENTIALS"}"""
        )

        val response = client.login(ClientAuthRequest("a@b.ie", "wrong"))

        assertEquals("INVALID_CREDENTIALS", response.code)
    }

    @Test
    fun otherFailuresKeepTheToken() = runBlocking {
        val client = clientReplying(HttpStatusCode.InternalServerError).apply { authToken = "token" }

        val response = client.getWalkFeed()

        assertFalse(response.success)
        assertNull(response.code)
        assertEquals("token", client.authToken)
    }

    @Test
    fun continuingAsGuestDropsAnEarlierLogin() {
        val client = clientReplying(HttpStatusCode.OK).apply { authToken = "token" }

        client.continueAsGuest()

        assertTrue(client.isGuest)
        assertNull(client.authToken)
    }
}
