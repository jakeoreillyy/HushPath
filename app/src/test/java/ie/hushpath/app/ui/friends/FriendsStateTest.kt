package ie.hushpath.app.ui.friends

import ie.hushpath.app.R
import ie.hushpath.app.data.api.ClientApiResponse
import ie.hushpath.app.data.api.ClientFriendDto
import ie.hushpath.app.data.api.SESSION_EXPIRED
import org.junit.Assert.assertEquals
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
    fun expiredSessionAsksToLogInAgain() {
        assertEquals(FriendsUiState.SessionExpired, friendsStateFrom(ClientApiResponse(false, code = SESSION_EXPIRED)))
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
    fun failedActionIsTranslatedFromTheServersCode() {
        val response = ClientApiResponse<String>(false, error = "User not found", code = "NOT_FOUND")

        val message = friendsMessageFrom(response, FriendsMessage.RequestSent)

        assertEquals(FriendsMessage.Failed(R.string.friend_error_not_found), message)
    }

    @Test
    fun failedActionWithAnUnknownOrMissingCodeFallsBackToAGenericMessage() {
        val unknown = friendsMessageFrom(ClientApiResponse(false, code = "SOMETHING_NEW"), FriendsMessage.RequestAccepted)
        val missing = friendsMessageFrom(ClientApiResponse(false), FriendsMessage.RequestAccepted)

        assertEquals(FriendsMessage.Failed(null), unknown)
        assertEquals(FriendsMessage.Failed(null), missing)
    }
}
