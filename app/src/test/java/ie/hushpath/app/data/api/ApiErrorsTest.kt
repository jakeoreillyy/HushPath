package ie.hushpath.app.data.api

import ie.hushpath.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ApiErrorsTest {

    @Test
    fun knownCodesMapToTheirMessages() {
        assertEquals(R.string.error_invalid_credentials, errorMessageRes("INVALID_CREDENTIALS"))
        assertEquals(R.string.error_email_taken, errorMessageRes("EMAIL_TAKEN"))
        assertEquals(R.string.error_password_too_short, errorMessageRes("PASSWORD_TOO_SHORT"))
        assertEquals(R.string.error_email_too_long, errorMessageRes("EMAIL_TOO_LONG"))
        assertEquals(R.string.error_username_too_long, errorMessageRes("USERNAME_TOO_LONG"))
        assertEquals(R.string.friend_error_already_sent, errorMessageRes("ALREADY_SENT"))
        assertEquals(R.string.friend_error_pending_not_found, errorMessageRes("PENDING_NOT_FOUND"))
    }

    @Test
    fun unknownOrMissingCodesHaveNoMessage() {
        assertNull(errorMessageRes("SOMETHING_NEW"))
        assertNull(errorMessageRes(null))
    }
}
