package ie.hushpath.backend.routes

import ie.hushpath.backend.db.DatabaseFactory.dbQuery
import ie.hushpath.backend.db.MAX_EMAIL_LENGTH
import ie.hushpath.backend.db.MAX_USERNAME_LENGTH
import ie.hushpath.backend.db.UsersTable
import ie.hushpath.backend.models.*
import ie.hushpath.backend.security.JwtConfig
import io.ktor.http.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.exceptions.ExposedSQLException
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.mindrot.jbcrypt.BCrypt

// BCrypt ignores anything past 72 bytes, so longer passwords are rejected.
private const val MAX_PASSWORD_BYTES = 72
private const val SQL_STATE_UNIQUE_VIOLATION = "23505"

// A minimum length with no composition rules, as NIST SP 800-63B recommends.
// Only enforced when choosing a password, so existing accounts can still sign in.
private const val MIN_PASSWORD_LENGTH = 10

// BCrypt is slow by design, so it runs off the request threads.
private suspend fun hashPassword(password: String): String =
    withContext(Dispatchers.Default) { BCrypt.hashpw(password, BCrypt.gensalt()) }

private suspend fun passwordMatches(password: String, hash: String): Boolean =
    withContext(Dispatchers.Default) {
        // A non-BCrypt stored value (e.g. an old plain-text password) counts as a mismatch.
        runCatching { BCrypt.checkpw(password, hash) }.getOrDefault(false)
    }

fun Route.authRoutes() {
    route("/auth") {
        post("/register") {
            val request = runCatching { call.receive<AuthRequest>() }.getOrNull()
            val email = request?.email?.trim()?.lowercase()
            if (request == null || email.isNullOrBlank() || request.password.isBlank()) {
                call.respond(HttpStatusCode.BadRequest, ApiResponse<AuthResponse>(false, error = "Invalid email or password", code = "INVALID_INPUT"))
                return@post
            }
            if (request.password.toByteArray().size > MAX_PASSWORD_BYTES) {
                call.respond(HttpStatusCode.BadRequest, ApiResponse<AuthResponse>(false, error = "Password is too long", code = "PASSWORD_TOO_LONG"))
                return@post
            }
            if (request.password.codePointCount(0, request.password.length) < MIN_PASSWORD_LENGTH) {
                call.respond(HttpStatusCode.BadRequest, ApiResponse<AuthResponse>(false, error = "Password must be at least $MIN_PASSWORD_LENGTH characters", code = "PASSWORD_TOO_SHORT"))
                return@post
            }
            // Longer values don't fit the columns and would fail as a database error (a 500).
            if (email.length > MAX_EMAIL_LENGTH) {
                call.respond(HttpStatusCode.BadRequest, ApiResponse<AuthResponse>(false, error = "Email is too long", code = "EMAIL_TOO_LONG"))
                return@post
            }
            val chosenUsername = request.username?.trim()?.takeIf { it.isNotEmpty() }
            if (chosenUsername != null && chosenUsername.length > MAX_USERNAME_LENGTH) {
                call.respond(HttpStatusCode.BadRequest, ApiResponse<AuthResponse>(false, error = "Username is too long", code = "USERNAME_TOO_LONG"))
                return@post
            }

            val userId = UUID.randomUUID().toString()
            // An email's local part can be longer than a username column, so the fallback is cut to fit.
            val username = chosenUsername ?: email.substringBefore("@").take(MAX_USERNAME_LENGTH)
            val passwordHash = hashPassword(request.password)

            // The unique email index also catches two simultaneous registrations, which become a 409.
            val created = try {
                dbQuery {
                    val exists = UsersTable.selectAll().where { UsersTable.email eq email }.any()
                    if (exists) {
                        false
                    } else {
                        UsersTable.insert {
                            it[id] = userId
                            it[UsersTable.username] = username
                            it[UsersTable.email] = email
                            it[UsersTable.passwordHash] = passwordHash
                            it[createdAt] = System.currentTimeMillis()
                        }
                        true
                    }
                }
            } catch (e: ExposedSQLException) {
                if (e.sqlState == SQL_STATE_UNIQUE_VIOLATION) false else throw e
            }

            if (!created) {
                call.respond(HttpStatusCode.Conflict, ApiResponse<AuthResponse>(false, error = "User with this email already exists", code = "EMAIL_TAKEN"))
                return@post
            }

            val token = JwtConfig.generateToken(userId, email)
            val userDto = UserDto(id = userId, username = username, email = email)

            call.respond(HttpStatusCode.Created, ApiResponse(true, data = AuthResponse(token, userDto)))
        }

        post("/login") {
            val request = runCatching { call.receive<AuthRequest>() }.getOrNull()
            val email = request?.email?.trim()?.lowercase()
            if (request == null || email.isNullOrBlank() || request.password.isBlank() ||
                request.password.toByteArray().size > MAX_PASSWORD_BYTES) {
                call.respond(HttpStatusCode.BadRequest, ApiResponse<AuthResponse>(false, error = "Invalid credentials", code = "INVALID_CREDENTIALS"))
                return@post
            }

            val userRow = dbQuery {
                UsersTable.selectAll().where { UsersTable.email eq email }.singleOrNull()
            }

            if (userRow == null || !passwordMatches(request.password, userRow[UsersTable.passwordHash])) {
                call.respond(HttpStatusCode.Unauthorized, ApiResponse<AuthResponse>(false, error = "Invalid email or password", code = "INVALID_CREDENTIALS"))
                return@post
            }

            val userId = userRow[UsersTable.id]
            val username = userRow[UsersTable.username]

            val token = JwtConfig.generateToken(userId, email)
            val userDto = UserDto(id = userId, username = username, email = email)

            call.respond(HttpStatusCode.OK, ApiResponse(true, data = AuthResponse(token, userDto)))
        }
    }
}
