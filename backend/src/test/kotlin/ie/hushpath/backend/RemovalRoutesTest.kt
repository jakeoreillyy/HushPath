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
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

// Rejecting and unfriending, and deleting or rejecting walks.
class RemovalRoutesTest {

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

    private suspend fun HttpClient.befriend(from: AuthResponse, to: AuthResponse, toName: String) {
        post("/friends/request") {
            contentType(ContentType.Application.Json)
            bearerAuth(from.token)
            setBody(FriendRequestDto(toName))
        }
        post("/friends/accept") {
            contentType(ContentType.Application.Json)
            bearerAuth(to.token)
            setBody(AcceptFriendDto(from.user.id))
        }
    }

    private suspend fun HttpClient.friendsOf(user: AuthResponse) =
        get("/friends") { bearerAuth(user.token) }.body<ApiResponse<List<FriendDto>>>().data!!

    private suspend fun HttpClient.feedOf(user: AuthResponse) =
        get("/walks/feed") { bearerAuth(user.token) }.body<ApiResponse<List<SharedWalkDto>>>().data!!

    // Returns the new walk's id, which the share endpoint only reports inside its message.
    private suspend fun HttpClient.share(user: AuthResponse, destination: String): Long {
        post("/walks/share") {
            contentType(ContentType.Application.Json)
            bearerAuth(user.token)
            setBody(ShareWalkRequest(destination, 1f, 10, ""))
        }
        return feedOf(user).first { it.destination == destination && it.senderId == user.user.id }.id
    }

    @Test
    fun recipientCanRejectARequestAndTheSenderCanCancelOne() = testApplication {
        application { module() }
        val client = jsonClient()
        val alice = client.registerUser("alice@hushpath.ie", "alice")
        val bob = client.registerUser("bob@hushpath.ie", "bob")
        val carol = client.registerUser("carol@hushpath.ie", "carol")
        client.post("/friends/request") { contentType(ContentType.Application.Json); bearerAuth(alice.token); setBody(FriendRequestDto("bob")) }
        client.post("/friends/request") { contentType(ContentType.Application.Json); bearerAuth(alice.token); setBody(FriendRequestDto("carol")) }

        // Bob rejects Alice's request; Alice cancels the one she sent Carol.
        assertEquals(HttpStatusCode.OK, client.delete("/friends/${alice.user.id}") { bearerAuth(bob.token) }.status)
        assertEquals(HttpStatusCode.OK, client.delete("/friends/${carol.user.id}") { bearerAuth(alice.token) }.status)

        assertEquals(0, client.friendsOf(alice).size)
        assertEquals(0, client.friendsOf(bob).size)
        assertEquals(0, client.friendsOf(carol).size)
    }

    @Test
    fun unfriendingRemovesTheFriendshipForBothAndAllowsANewRequest() = testApplication {
        application { module() }
        val client = jsonClient()
        val alice = client.registerUser("alice@hushpath.ie", "alice")
        val bob = client.registerUser("bob@hushpath.ie", "bob")
        client.befriend(alice, bob, "bob")

        assertEquals(HttpStatusCode.OK, client.delete("/friends/${alice.user.id}") { bearerAuth(bob.token) }.status)

        assertEquals(0, client.friendsOf(alice).size)
        assertEquals(0, client.friendsOf(bob).size)
        val again = client.post("/friends/request") {
            contentType(ContentType.Application.Json)
            bearerAuth(alice.token)
            setBody(FriendRequestDto("bob"))
        }
        assertEquals(HttpStatusCode.Created, again.status)
    }

    @Test
    fun removingSomeoneYouHaveNoTiesWithIsNotFound() = testApplication {
        application { module() }
        val client = jsonClient()
        val alice = client.registerUser("alice@hushpath.ie", "alice")
        val bob = client.registerUser("bob@hushpath.ie", "bob")
        val carol = client.registerUser("carol@hushpath.ie", "carol")
        client.befriend(alice, bob, "bob")

        // Carol can't remove the Alice and Bob friendship, and an unknown id is the same answer.
        val notTheirs = client.delete("/friends/${alice.user.id}") { bearerAuth(carol.token) }
        val unknown = client.delete("/friends/nobody") { bearerAuth(carol.token) }

        assertEquals(HttpStatusCode.NotFound, notTheirs.status)
        assertEquals("FRIEND_NOT_FOUND", notTheirs.body<ApiResponse<Unit>>().code)
        assertEquals(HttpStatusCode.NotFound, unknown.status)
        assertEquals(1, client.friendsOf(alice).size)
    }

    @Test
    fun deletingYourOwnWalkRemovesItFromEveryonesFeed() = testApplication {
        application { module() }
        val client = jsonClient()
        val alice = client.registerUser("alice@hushpath.ie", "alice")
        val bob = client.registerUser("bob@hushpath.ie", "bob")
        client.befriend(alice, bob, "bob")
        val walkId = client.share(alice, "Canal")
        assertEquals(1, client.feedOf(bob).size)

        assertEquals(HttpStatusCode.OK, client.delete("/walks/$walkId") { bearerAuth(alice.token) }.status)

        assertEquals(0, client.feedOf(alice).size)
        assertEquals(0, client.feedOf(bob).size)
    }

    @Test
    fun cannotDeleteSomeoneElsesWalk() = testApplication {
        application { module() }
        val client = jsonClient()
        val alice = client.registerUser("alice@hushpath.ie", "alice")
        val bob = client.registerUser("bob@hushpath.ie", "bob")
        client.befriend(alice, bob, "bob")
        val walkId = client.share(alice, "Canal")

        val response = client.delete("/walks/$walkId") { bearerAuth(bob.token) }

        assertEquals(HttpStatusCode.NotFound, response.status)
        assertEquals("WALK_NOT_FOUND", response.body<ApiResponse<Unit>>().code)
        assertEquals(1, client.feedOf(alice).size)
        assertEquals(HttpStatusCode.NotFound, client.delete("/walks/not-a-number") { bearerAuth(bob.token) }.status)
    }

    @Test
    fun rejectingAFriendsWalkHidesItOnlyForTheRejecter() = testApplication {
        application { module() }
        val client = jsonClient()
        val alice = client.registerUser("alice@hushpath.ie", "alice")
        val bob = client.registerUser("bob@hushpath.ie", "bob")
        client.befriend(alice, bob, "bob")
        val walkId = client.share(alice, "Canal")
        client.share(alice, "Park")

        assertEquals(HttpStatusCode.OK, client.post("/walks/$walkId/reject") { bearerAuth(bob.token) }.status)
        // Rejecting twice is harmless.
        assertEquals(HttpStatusCode.OK, client.post("/walks/$walkId/reject") { bearerAuth(bob.token) }.status)

        assertEquals(listOf("Park"), client.feedOf(bob).map { it.destination })
        assertEquals(setOf("Canal", "Park"), client.feedOf(alice).map { it.destination }.toSet())
    }

    @Test
    fun onlyAFriendsWalkCanBeRejected() = testApplication {
        application { module() }
        val client = jsonClient()
        val alice = client.registerUser("alice@hushpath.ie", "alice")
        val bob = client.registerUser("bob@hushpath.ie", "bob")
        val carol = client.registerUser("carol@hushpath.ie", "carol")
        client.befriend(alice, bob, "bob")
        val walkId = client.share(alice, "Canal")

        // Carol isn't Alice's friend, and Alice can't reject her own walk (she deletes it instead).
        assertEquals(HttpStatusCode.NotFound, client.post("/walks/$walkId/reject") { bearerAuth(carol.token) }.status)
        assertEquals(HttpStatusCode.NotFound, client.post("/walks/$walkId/reject") { bearerAuth(alice.token) }.status)
        assertEquals(HttpStatusCode.NotFound, client.post("/walks/9999/reject") { bearerAuth(bob.token) }.status)
        assertEquals(1, client.feedOf(bob).size)
    }

    @Test
    fun theseRoutesNeedALogin() = testApplication {
        application { module() }
        val client = jsonClient()

        assertEquals(HttpStatusCode.Unauthorized, client.delete("/friends/x").status)
        assertEquals(HttpStatusCode.Unauthorized, client.delete("/walks/1").status)
        assertEquals(HttpStatusCode.Unauthorized, client.post("/walks/1/reject").status)
    }
}
