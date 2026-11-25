package ie.hushpath.app.ui.feed

import ie.hushpath.app.data.api.ClientApiResponse
import ie.hushpath.app.data.api.ClientSharedWalkDto
import ie.hushpath.app.data.api.SESSION_EXPIRED
import org.junit.Assert.assertEquals
import org.junit.Test

class FeedStateTest {

    private val walk = ClientSharedWalkDto(1, "u1", "Bob", "Grand Canal Dock", 2.1f, 25, "AVOID_STEPS", 0L)

    @Test
    fun failedLoadIsAnErrorNotAnEmptyFeed() {
        assertEquals(FeedUiState.Error, feedStateFrom(ClientApiResponse(false, error = "Unauthorized")))
    }

    @Test
    fun expiredSessionAsksToLogInAgain() {
        assertEquals(FeedUiState.SessionExpired, feedStateFrom(ClientApiResponse(false, code = SESSION_EXPIRED)))
    }

    @Test
    fun successWithoutDataIsAnError() {
        assertEquals(FeedUiState.Error, feedStateFrom(ClientApiResponse(true, data = null)))
    }

    @Test
    fun noWalksIsEmpty() {
        assertEquals(FeedUiState.Empty, feedStateFrom(ClientApiResponse(true, data = emptyList())))
    }

    @Test
    fun walksAreShown() {
        assertEquals(FeedUiState.Success(listOf(walk)), feedStateFrom(ClientApiResponse(true, data = listOf(walk))))
    }
}
