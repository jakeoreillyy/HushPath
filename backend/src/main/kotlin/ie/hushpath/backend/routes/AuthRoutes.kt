package ie.hushpath.backend.routes

import ie.hushpath.backend.db.DatabaseFactory.dbQuery
import ie.hushpath.backend.db.UsersTable
import ie.hushpath.backend.models.*
import ie.hushpath.backend.security.JwtConfig
import io.ktor.http.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import java.util.UUID
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll

fun Route.authRoutes() {
    route("/auth") {
        post("/register") {
            val request = runCatching { call.receive<AuthRequest>() }.getOrNull()
            if (request == null || request.email.isBlank() || request.password.isBlank()) {
                call.respond(HttpStatusCode.BadRequest, ApiResponse<AuthResponse>(false, error = "Invalid email or password"))
                return@post
            }

            val existingUser = dbQuery {
                UsersTable.selectAll().where { UsersTable.email eq request.email.lowercase() }.singleOrNull()
            }

            if (existingUser != null) {
                call.respond(HttpStatusCode.Conflict, ApiResponse<AuthResponse>(false, error = "User with this email already exists"))
                return@post
            }

            val userId = UUID.randomUUID().toString()
            val username = request.username ?: request.email.substringBefore("@")
            val passwordHash = request.password // Simple hash / password string for demo

            dbQuery {
                UsersTable.insert {
                    it[id] = userId
                    it[UsersTable.username] = username
                    it[email] = request.email.lowercase()
                    it[UsersTable.passwordHash] = passwordHash
                    it[createdAt] = System.currentTimeMillis()
                }
            }

            val token = JwtConfig.generateToken(userId, request.email)
            val userDto = UserDto(id = userId, username = username, email = request.email.lowercase())

            call.respond(HttpStatusCode.Created, ApiResponse(true, data = AuthResponse(token, userDto)))
        }

        post("/login") {
            val request = runCatching { call.receive<AuthRequest>() }.getOrNull()
            if (request == null || request.email.isBlank() || request.password.isBlank()) {
                call.respond(HttpStatusCode.BadRequest, ApiResponse<AuthResponse>(false, error = "Invalid credentials"))
                return@post
            }

            val userRow = dbQuery {
                UsersTable.selectAll().where { UsersTable.email eq request.email.lowercase() }.singleOrNull()
            }

            if (userRow == null || userRow[UsersTable.passwordHash] != request.password) {
                call.respond(HttpStatusCode.Unauthorized, ApiResponse<AuthResponse>(false, error = "Invalid email or password"))
                return@post
            }

            val userId = userRow[UsersTable.id]
            val username = userRow[UsersTable.username]
            val email = userRow[UsersTable.email]

            val token = JwtConfig.generateToken(userId, email)
            val userDto = UserDto(id = userId, username = username, email = email)

            call.respond(HttpStatusCode.OK, ApiResponse(true, data = AuthResponse(token, userDto)))
        }
    }
}
