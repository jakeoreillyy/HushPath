package ie.hushpath.app.data.api

import ie.hushpath.app.R
import ie.hushpath.app.ui.feed.FeedMessage
import ie.hushpath.app.ui.feed.feedMessageFrom
import ie.hushpath.app.ui.friends.FriendsMessage
import ie.hushpath.app.ui.friends.friendsMessageFrom
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemovalCallsTest {

    private val ok = """{"success":true,"data":"done"}"""

    // Records the method and path of every request the client makes.
    private fun recordingClient(requests: MutableList<String>) = HushPathApiClient(
        baseUrl = "http://test",
        engine = MockEngine { request ->
            requests += "${request.method.value} ${request.url.encodedPath}"
            respond(ok, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }
    ).apply { authToken = "token" }

    @Test
    fun removeFriendDeletesThatFriendsPath() = runBlocking {
        val requests = mutableListOf<String>()

        val response = recordingClient(requests).removeFriend("user 1/2")

        assertTrue(response.success)
        // An id with a space or slash can't change which route the request reaches.
        assertEquals(listOf("DELETE /friends/user%201%2F2"), requests)
    }

    @Test
    fun deleteWalkDeletesAndRejectWalkPostsToReject() = runBlocking {
        val requests = mutableListOf<String>()
        val client = recordingClient(requests)

        client.deleteWalk(7)
        client.rejectWalk(8)

        assertEquals(listOf("DELETE /walks/7", "POST /walks/8/reject"), requests)
    }

    @Test
    fun anExpiredSessionIsReportedForTheNewCalls() = runBlocking {
        val client = HushPathApiClient(
            baseUrl = "http://test",
            engine = MockEngine { respond("", HttpStatusCode.Unauthorized) }
        ).apply { authToken = "old" }

        assertEquals(SESSION_EXPIRED, client.deleteWalk(1).code)
        assertEquals(SESSION_EXPIRED, client.removeFriend("x").code)
    }

    @Test
    fun theNewServerCodesHaveMessages() {
        assertEquals(R.string.friend_error_friend_not_found, errorMessageRes("FRIEND_NOT_FOUND"))
        assertEquals(R.string.walk_error_not_found, errorMessageRes("WALK_NOT_FOUND"))
    }

    @Test
    fun feedAndFriendsMessagesFollowTheResponse() {
        assertEquals(FeedMessage.WalkDeleted, feedMessageFrom(ClientApiResponse(true, data = "x"), FeedMessage.WalkDeleted))
        assertEquals(
            FeedMessage.Failed(R.string.walk_error_not_found),
            feedMessageFrom(ClientApiResponse(false, code = "WALK_NOT_FOUND"), FeedMessage.WalkDeleted)
        )
        assertEquals(
            FriendsMessage.FriendRemoved,
            friendsMessageFrom(ClientApiResponse(true, data = "x"), FriendsMessage.FriendRemoved)
        )
    }
}
