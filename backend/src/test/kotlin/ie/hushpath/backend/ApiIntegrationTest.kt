package ie.hushpath.backend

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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ApiIntegrationTest {

    @Before
    fun cleanDatabase() {
        ie.hushpath.backend.db.DatabaseFactory.init()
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

    @Test
    fun testFullSocialAndWalkSharingFlow() = testApplication {
        application {
            module()
        }

        val client = createClient {
            install(ContentNegotiation) {
                json()
            }
        }

        // 1. Register Alice
        val aliceRegisterResponse = client.post("/auth/register") {
            contentType(ContentType.Application.Json)
            setBody(AuthRequest("alice@hushpath.ie", "correct-horse-battery", "alice"))
        }
        assertEquals(HttpStatusCode.Created, aliceRegisterResponse.status)
        val aliceAuth = aliceRegisterResponse.body<ApiResponse<AuthResponse>>().data!!
        val aliceToken = aliceAuth.token

        // 2. Register Bob
        val bobRegisterResponse = client.post("/auth/register") {
            contentType(ContentType.Application.Json)
            setBody(AuthRequest("bob@hushpath.ie", "correct-horse-battery", "bob"))
        }
        assertEquals(HttpStatusCode.Created, bobRegisterResponse.status)
        val bobAuth = bobRegisterResponse.body<ApiResponse<AuthResponse>>().data!!
        val bobToken = bobAuth.token

        // 3. Alice sends Friend Request to Bob
        val sendReqResponse = client.post("/friends/request") {
            contentType(ContentType.Application.Json)
            bearerAuth(aliceToken)
            setBody(FriendRequestDto("bob"))
        }
        assertEquals(HttpStatusCode.Created, sendReqResponse.status)

        // 4. Bob checks pending requests
        val bobFriendsResponse = client.get("/friends") {
            bearerAuth(bobToken)
        }
        assertEquals(HttpStatusCode.OK, bobFriendsResponse.status)
        val bobFriendsList = bobFriendsResponse.body<ApiResponse<List<FriendDto>>>().data!!
        assertEquals(1, bobFriendsList.size)
        assertEquals("alice", bobFriendsList[0].username)
        assertEquals("PENDING", bobFriendsList[0].status)

        // 5. Bob accepts Alice's request
        val acceptResponse = client.post("/friends/accept") {
            contentType(ContentType.Application.Json)
            bearerAuth(bobToken)
            setBody(AcceptFriendDto(aliceAuth.user.id))
        }
        assertEquals(HttpStatusCode.OK, acceptResponse.status)

        // 6. Confirm Bob and Alice are ACCEPTED friends
        val bobFriendsAfter = client.get("/friends") {
            bearerAuth(bobToken)
        }.body<ApiResponse<List<FriendDto>>>().data!!
        assertEquals("ACCEPTED", bobFriendsAfter[0].status)

        // 7. Alice shares a quiet walk
        val shareWalkResponse = client.post("/walks/share") {
            contentType(ContentType.Application.Json)
            bearerAuth(aliceToken)
            setBody(ShareWalkRequest("Grand Canal Dock", 2.4f, 28, "Avoid Steps, Lit Streets"))
        }
        assertEquals(HttpStatusCode.Created, shareWalkResponse.status)

        // 8. Bob views his Activity Feed and sees Alice's shared walk
        val bobFeedResponse = client.get("/walks/feed") {
            bearerAuth(bobToken)
        }
        assertEquals(HttpStatusCode.OK, bobFeedResponse.status)
        val bobFeed = bobFeedResponse.body<ApiResponse<List<SharedWalkDto>>>().data!!
        assertTrue(bobFeed.any { it.senderName == "alice" && it.destination == "Grand Canal Dock" })
    }
}
