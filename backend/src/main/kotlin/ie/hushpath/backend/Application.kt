package ie.hushpath.backend

import ie.hushpath.backend.db.DatabaseFactory
import ie.hushpath.backend.routes.authRoutes
import ie.hushpath.backend.routes.friendRoutes
import ie.hushpath.backend.routes.userRoutes
import ie.hushpath.backend.routes.walkRoutes
import ie.hushpath.backend.security.JwtConfig
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.routing.*

fun main() {
    embeddedServer(CIO, port = 8080, host = "0.0.0.0", module = Application::module)
        .start(wait = true)
}

fun Application.module() {
    DatabaseFactory.init()

    install(ContentNegotiation) {
        json()
    }

    install(Authentication) {
        jwt("auth-jwt") {
            realm = JwtConfig.realm
            verifier(JwtConfig.verifier)
            validate { credential ->
                if (credential.payload.getClaim("userId").asString() != null) {
                    JWTPrincipal(credential.payload)
                } else null
            }
        }
    }

    routing {
        authRoutes()
        friendRoutes()
        walkRoutes()
        userRoutes()
    }
}
