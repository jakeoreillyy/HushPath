package ie.hushpath.app.data.places

import ie.hushpath.app.ui.plan.Place
import ie.hushpath.app.ui.plan.RoutePoint

/** One address or place offered while the user types. It has no location until it is resolved. */
data class PlaceSuggestion(
    /** What [PlaceSearch.resolve] needs to find the place again. */
    val id: String,
    val title: String,
    /** The rest of the address, such as the area, or null if there is none. */
    val subtitle: String? = null
)

/** Why a place search failed, so the UI can tell the user something useful. */
sealed class PlaceSearchException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** The suggestion no longer matches a place. */
    class NotFound : PlaceSearchException("Place not found")

    /** The request never got an answer: no connection, or it timed out. */
    class Network(cause: Throwable) : PlaceSearchException("Could not reach the place search", cause)

    /** The key is missing, wrong, or not allowed to use the Places API from this app. */
    class BadKey : PlaceSearchException("The Maps API key was rejected")

    /** Too many requests, or the key's quota is used up. */
    class QuotaExceeded : PlaceSearchException("Place search quota exceeded")

    /** Anything else, including a reply that could not be read. */
    class Failed(val status: Int, cause: Throwable? = null) :
        PlaceSearchException("Place search failed (status $status)", cause)
}

/** Where address suggestions come from, so the app can use Google Places or a fixed list. */
interface PlaceSearch {
    /**
     * Places matching what the user has typed so far, best first. [near] favours places close to it.
     * Throws a [PlaceSearchException] if the search fails.
     */
    suspend fun suggest(query: String, near: RoutePoint?): List<PlaceSuggestion>

    /** Finds where [suggestion] is. Throws a [PlaceSearchException] if that fails. */
    suspend fun resolve(suggestion: PlaceSuggestion): Place
}

/** Matches the typed text against a list of places, for builds without a Maps key and for tests. */
class MockPlaceSearch(private val placesProvider: () -> List<Place> = { emptyList() }) : PlaceSearch {
    constructor(places: List<Place>) : this({ places })

    override suspend fun suggest(query: String, near: RoutePoint?): List<PlaceSuggestion> {
        val text = query.trim()
        if (text.isEmpty()) return emptyList()
        return placesProvider()
            .filter { it.name.contains(text, ignoreCase = true) }
            .map { PlaceSuggestion(id = it.name, title = it.name) }
    }

    override suspend fun resolve(suggestion: PlaceSuggestion): Place =
        placesProvider().firstOrNull { it.name == suggestion.id } ?: throw PlaceSearchException.NotFound()
}
