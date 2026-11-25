package ie.hushpath.app.ui.friends

import ie.hushpath.app.data.api.ClientApiResponse
import ie.hushpath.app.data.api.ClientFriendDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FriendsStateTest {

    private val accepted = ClientFriendDto("1", "bob", "bob@x.ie", "ACCEPTED")
    private val pending = ClientFriendDto("2", "carol", "carol@x.ie", "PENDING")

    @Test
    fun failedLoadIsAnErrorNotAnEmptyList() {
        val state = friendsStateFrom(ClientApiResponse(false, error = "Connection refused"))

        assertEquals(FriendsUiState.Error, state)
    }

    @Test
    fun successWithoutDataIsAnError() {
        assertEquals(FriendsUiState.Error, friendsStateFrom(ClientApiResponse(true, data = null)))
    }

    @Test
    fun noFriendsAtAllIsEmpty() {
        assertEquals(FriendsUiState.Empty, friendsStateFrom(ClientApiResponse(true, data = emptyList())))
    }

    @Test
    fun friendsAreSplitIntoAcceptedAndPending() {
        val state = friendsStateFrom(ClientApiResponse(true, data = listOf(accepted, pending)))

        assertEquals(FriendsUiState.Success(listOf(accepted), listOf(pending)), state)
    }

    @Test
    fun successfulActionGivesItsSuccessMessage() {
        val message = friendsMessageFrom(ClientApiResponse(true, data = "ok"), FriendsMessage.RequestSent)

        assertEquals(FriendsMessage.RequestSent, message)
    }

    @Test
    fun failedActionCarriesTheServersReason() {
        val message = friendsMessageFrom(ClientApiResponse(false, error = "User not found"), FriendsMessage.RequestSent)

        assertEquals(FriendsMessage.Failed("User not found"), message)
    }

    @Test
    fun failedActionWithNoReasonStillFails() {
        val message = friendsMessageFrom(ClientApiResponse(false), FriendsMessage.RequestAccepted)

        assertTrue(message is FriendsMessage.Failed && message.reason == null)
    }
}
