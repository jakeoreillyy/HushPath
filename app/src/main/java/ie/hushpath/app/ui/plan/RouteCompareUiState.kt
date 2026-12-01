package ie.hushpath.app.ui.plan

import androidx.annotation.StringRes
import ie.hushpath.app.R
import ie.hushpath.app.core.RouteComparison

/** Why a route could not be loaded, and what to tell the user, so the screen can say more than "failed". */
enum class RouteFailure(@param:StringRes val message: Int, val canRetry: Boolean = true) {
    NETWORK(R.string.route_error_network),
    QUOTA(R.string.route_error_quota),
    // Asking again can't fix a rejected key.
    BAD_KEY(R.string.route_error_bad_key, canRetry = false),
    // Asking again can't add a key to the build.
    NO_KEY(R.string.route_error_no_key, canRetry = false),
    OTHER(R.string.route_compare_error)
}

sealed interface RouteCompareUiState {
    data object Loading : RouteCompareUiState
    data class Success(val comparison: RouteComparison) : RouteCompareUiState
    data object Empty : RouteCompareUiState
    data class Error(val reason: RouteFailure) : RouteCompareUiState
}
