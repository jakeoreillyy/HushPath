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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.sql.deleteAll
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class FriendRoutesTest {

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

    private suspend fun HttpClient.registerUser(email: String, username: String): AuthResponse =
        post("/auth/register") {
            contentType(ContentType.Application.Json)
            setBody(AuthRequest(email, "correct-horse-battery", username))
        }.body<ApiResponse<AuthResponse>>().data!!

    private suspend fun HttpClient.sendRequest(token: String, target: String): HttpResponse =
        post("/friends/request") {
            contentType(ContentType.Application.Json)
            bearerAuth(token)
            setBody(FriendRequestDto(target))
        }

    private suspend fun HttpClient.accept(token: String, friendId: String): HttpResponse =
        post("/friends/accept") {
            contentType(ContentType.Application.Json)
            bearerAuth(token)
            setBody(AcceptFriendDto(friendId))
        }

    @Test
    fun requestCanTargetEmailOrUsernameIgnoringCase() = testApplication {
        application { module() }
        val client = jsonClient()
        val alice = client.registerUser("alice@hushpath.ie", "alice")
        client.registerUser("bob@hushpath.ie", "Bob")
        client.registerUser("carol@hushpath.ie", "carol")

        assertEquals(HttpStatusCode.Created, client.sendRequest(alice.token, "BOB").status)
        assertEquals(HttpStatusCode.Created, client.sendRequest(alice.token, " Carol@HushPath.ie ").status)
    }

    @Test
    fun duplicateRequestIsRejected() = testApplication {
        application { module() }
        val client = jsonClient()
        val alice = client.registerUser("alice@hushpath.ie", "alice")
        client.registerUser("bob@hushpath.ie", "bob")

        assertEquals(HttpStatusCode.Created, client.sendRequest(alice.token, "bob").status)
        assertEquals(HttpStatusCode.Conflict, client.sendRequest(alice.token, "bob").status)

        val friends = client.get("/friends") { bearerAuth(alice.token) }.body<ApiResponse<List<FriendDto>>>().data!!
        assertEquals(1, friends.size)
    }

    @Test
    fun pendingRequestsSayWhoSentThemAndHideTheRecipientsEmailUntilAccepted() = testApplication {
        application { module() }
        val client = jsonClient()
        val alice = client.registerUser("alice@hushpath.ie", "alice")
        val bob = client.registerUser("bob@hushpath.ie", "bob")
        client.sendRequest(alice.token, "bob")

        val aliceView = client.get("/friends") { bearerAuth(alice.token) }.body<ApiResponse<List<FriendDto>>>().data!!.single()
        val bobView = client.get("/friends") { bearerAuth(bob.token) }.body<ApiResponse<List<FriendDto>>>().data!!.single()
        assertEquals(true, aliceView.outgoing)
        assertEquals(false, bobView.outgoing)
        assertEquals("", aliceView.email)
        assertEquals("alice@hushpath.ie", bobView.email)

        client.accept(bob.token, alice.user.id)
        val accepted = client.get("/friends") { bearerAuth(alice.token) }.body<ApiResponse<List<FriendDto>>>().data!!.single()
        assertEquals("bob@hushpath.ie", accepted.email)
    }

    @Test
    fun reverseRequestIsRejectedWhileOneIsPending() = testApplication {
        application { module() }
        val client = jsonClient()
        val alice = client.registerUser("alice@hushpath.ie", "alice")
        val bob = client.registerUser("bob@hushpath.ie", "bob")

        client.sendRequest(alice.token, "bob")

        assertEquals(HttpStatusCode.Conflict, client.sendRequest(bob.token, "alice").status)
    }

    @Test
    fun requestToExistingFriendIsRejected() = testApplication {
        application { module() }
        val client = jsonClient()
        val alice = client.registerUser("alice@hushpath.ie", "alice")
        val bob = client.registerUser("bob@hushpath.ie", "bob")

        client.sendRequest(alice.token, "bob")
        client.accept(bob.token, alice.user.id)

        assertEquals(HttpStatusCode.Conflict, client.sendRequest(alice.token, "bob").status)
        assertEquals(HttpStatusCode.Conflict, client.sendRequest(bob.token, "alice").status)
    }

    @Test
    fun ambiguousUsernameReturnsConflictButEmailStillWorks() = testApplication {
        application { module() }
        val client = jsonClient()
        val alice = client.registerUser("alice@hushpath.ie", "alice")
        client.registerUser("sam1@hushpath.ie", "sam")
        client.registerUser("sam2@hushpath.ie", "Sam")

        assertEquals(HttpStatusCode.Conflict, client.sendRequest(alice.token, "sam").status)
        assertEquals(HttpStatusCode.Created, client.sendRequest(alice.token, "sam1@hushpath.ie").status)
    }

    @Test
    fun sharedUsernameSkipsYourself() = testApplication {
        application { module() }
        val client = jsonClient()
        val sam = client.registerUser("sam1@hushpath.ie", "sam")
        client.registerUser("sam2@hushpath.ie", "Sam")

        assertEquals(HttpStatusCode.Created, client.sendRequest(sam.token, "sam").status)
    }

    @Test
    fun simultaneousRequestsInEitherDirectionStoreOneRow() = testApplication {
        application { module() }
        val client = jsonClient()
        repeat(10) { i ->
            val a = client.registerUser("a$i@hushpath.ie", "a$i")
            val b = client.registerUser("b$i@hushpath.ie", "b$i")

            val statuses = coroutineScope {
                listOf(
                    async { client.sendRequest(a.token, "b$i") },
                    async { client.sendRequest(b.token, "a$i") },
                    async { client.sendRequest(a.token, "b$i") },
                    async { client.sendRequest(b.token, "a$i") },
                ).awaitAll().map { it.status }
            }

            assertEquals(1, statuses.count { it == HttpStatusCode.Created })
            assertEquals(3, statuses.count { it == HttpStatusCode.Conflict })
            val friends = client.get("/friends") { bearerAuth(a.token) }.body<ApiResponse<List<FriendDto>>>().data!!
            assertEquals(1, friends.size)
        }
    }

    @Test
    fun cannotFriendYourselfOrAnUnknownUser() = testApplication {
        application { module() }
        val client = jsonClient()
        val alice = client.registerUser("alice@hushpath.ie", "alice")

        val self = client.sendRequest(alice.token, "alice")
        val unknown = client.sendRequest(alice.token, "nobody")

        assertEquals(HttpStatusCode.BadRequest, self.status)
        assertEquals("SELF", self.body<ApiResponse<Unit>>().code)
        assertEquals(HttpStatusCode.NotFound, unknown.status)
        assertEquals("NOT_FOUND", unknown.body<ApiResponse<Unit>>().code)
    }

    @Test
    fun onlyTheRecipientCanAcceptARequest() = testApplication {
        application { module() }
        val client = jsonClient()
        val alice = client.registerUser("alice@hushpath.ie", "alice")
        val bob = client.registerUser("bob@hushpath.ie", "bob")
        client.sendRequest(alice.token, "bob")

        // Alice sent the request, so she can't accept it herself.
        val selfAccept = client.accept(alice.token, bob.user.id)
        assertEquals(HttpStatusCode.NotFound, selfAccept.status)
        assertEquals("PENDING_NOT_FOUND", selfAccept.body<ApiResponse<Unit>>().code)
        assertEquals(HttpStatusCode.OK, client.accept(bob.token, alice.user.id).status)
    }
}
