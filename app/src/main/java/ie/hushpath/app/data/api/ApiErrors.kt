package ie.hushpath.app.data.api

import androidx.annotation.StringRes
import ie.hushpath.app.R

// Set by the client itself (not the server) when a signed-in request gets a 401.
const val SESSION_EXPIRED = "SESSION_EXPIRED"

// Maps a failure code from the server to a translated message, or null for codes the app doesn't know.
@StringRes
fun errorMessageRes(code: String?): Int? = when (code) {
    "INVALID_INPUT" -> R.string.error_fill_all_fields
    "PASSWORD_TOO_LONG" -> R.string.error_password_too_long
    "PASSWORD_TOO_SHORT" -> R.string.error_password_too_short
    "EMAIL_TOO_LONG" -> R.string.error_email_too_long
    "USERNAME_TOO_LONG" -> R.string.error_username_too_long
    "EMAIL_TAKEN" -> R.string.error_email_taken
    "INVALID_CREDENTIALS" -> R.string.error_invalid_credentials
    "NOT_FOUND" -> R.string.friend_error_not_found
    "AMBIGUOUS" -> R.string.friend_error_ambiguous
    "SELF" -> R.string.friend_error_self
    "ALREADY_FRIENDS" -> R.string.friend_error_already_friends
    "ALREADY_SENT" -> R.string.friend_error_already_sent
    "INCOMING_PENDING" -> R.string.friend_error_incoming_pending
    "PENDING_NOT_FOUND" -> R.string.friend_error_pending_not_found
    "FRIEND_NOT_FOUND" -> R.string.friend_error_friend_not_found
    "WALK_NOT_FOUND" -> R.string.walk_error_not_found
    else -> null
}
