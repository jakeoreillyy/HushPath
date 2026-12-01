package ie.hushpath.app.data.routing

/** Why a route could not be fetched, so the UI can tell the user something useful. */
sealed class RouteException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** Google found no walking route between the two places. */
    class NoRoute : RouteException("No walking route found")

    /** The request never got an answer: no connection, or it timed out. */
    class Network(cause: Throwable) : RouteException("Could not reach the routing service", cause)

    /** The key is missing, wrong, or not allowed to use the Routes API from this app. */
    class BadKey : RouteException("The Maps API key was rejected")

    /** Too many requests, or the key's quota is used up. */
    class QuotaExceeded : RouteException("Routing quota exceeded")

    /** This build has no Maps key, so there is no route service to ask. */
    class NoKey : RouteException("No Maps key in this build")

    /** Anything else, including a reply that could not be read. */
    class Failed(val status: Int, cause: Throwable? = null) : RouteException("Routing failed (status $status)", cause)
}
