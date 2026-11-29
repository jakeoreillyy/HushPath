package ie.hushpath.backend.routes

import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*

// The signed-in user's id, for routes inside authenticate("auth-jwt"): its validate step
// already rejects tokens without a userId claim, so the claim is always there.
internal val ApplicationCall.userId: String
    get() = principal<JWTPrincipal>()!!.payload.getClaim("userId").asString()
