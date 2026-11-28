package ie.hushpath.backend.routes

import ie.hushpath.backend.db.DatabaseFactory.dbQuery
import ie.hushpath.backend.db.FriendsTable
import ie.hushpath.backend.db.UsersTable
import ie.hushpath.backend.models.*
import io.ktor.http.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.lowerCase
import org.jetbrains.exposed.sql.or
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update

private enum class RequestOutcome(val status: HttpStatusCode, val message: String) {
    SENT(HttpStatusCode.Created, "Friend request sent"),
    NOT_FOUND(HttpStatusCode.NotFound, "User not found"),
    AMBIGUOUS(HttpStatusCode.Conflict, "Several users have that username, use their email instead"),
    SELF(HttpStatusCode.BadRequest, "Cannot add yourself as friend"),
    ALREADY_FRIENDS(HttpStatusCode.Conflict, "You are already friends"),
    ALREADY_SENT(HttpStatusCode.Conflict, "Friend request already sent"),
    INCOMING_PENDING(HttpStatusCode.Conflict, "This user has already sent you a request, accept it instead"),
}

// Must run inside a transaction; finds the target by email or username and inserts a PENDING request if allowed.
private fun createFriendRequest(userId: String, emailOrUsername: String): RequestOutcome {
    val input = emailOrUsername.trim().lowercase()
    val matches = UsersTable.selectAll().where {
        (UsersTable.email eq input) or (UsersTable.username.lowerCase() eq input)
    }.toList()
    if (matches.isEmpty()) return RequestOutcome.NOT_FOUND

    // An exact email match wins; otherwise the username must identify exactly one user other than the sender.
    val target = matches.firstOrNull { it[UsersTable.email] == input }
        ?: matches.singleOrNull()
        ?: matches.singleOrNull { it[UsersTable.id] != userId }
        ?: return RequestOutcome.AMBIGUOUS
    val targetId = target[UsersTable.id]
    if (targetId == userId) return RequestOutcome.SELF

    // Lock both users' rows so requests between the same pair, in either direction, run one at a time.
    UsersTable.selectAll().where { UsersTable.id inList listOf(userId, targetId) }
        .orderBy(UsersTable.id).forUpdate().toList()

    val existing = FriendsTable.selectAll().where {
        ((FriendsTable.userId eq userId) and (FriendsTable.friendId eq targetId)) or
                ((FriendsTable.userId eq targetId) and (FriendsTable.friendId eq userId))
    }.firstOrNull()
    if (existing != null) {
        return when {
            existing[FriendsTable.status] == "ACCEPTED" -> RequestOutcome.ALREADY_FRIENDS
            existing[FriendsTable.userId] == userId -> RequestOutcome.ALREADY_SENT
            else -> RequestOutcome.INCOMING_PENDING
        }
    }

    FriendsTable.insert {
        it[FriendsTable.userId] = userId
        it[friendId] = targetId
        it[status] = "PENDING"
        it[createdAt] = System.currentTimeMillis()
    }
    return RequestOutcome.SENT
}

fun Route.friendRoutes() {
    authenticate("auth-jwt") {
        route("/friends") {

            get {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asString()
                if (userId == null) {
                    call.respond(HttpStatusCode.Unauthorized, ApiResponse<List<FriendDto>>(false, error = "Unauthorized"))
                    return@get
                }

                val friendsList = dbQuery {
                    val rows = FriendsTable.selectAll().where {
                        (FriendsTable.userId eq userId) or (FriendsTable.friendId eq userId)
                    }.toList()

                    rows.mapNotNull { row ->
                        val outgoing = row[FriendsTable.userId] == userId
                        val otherUserId = if (outgoing) row[FriendsTable.friendId] else row[FriendsTable.userId]
                        val status = row[FriendsTable.status]

                        val userRow = UsersTable.selectAll().where { UsersTable.id eq otherUserId }.singleOrNull()
                        if (userRow != null) {
                            FriendDto(
                                id = userRow[UsersTable.id],
                                username = userRow[UsersTable.username],
                                // The sender only sees the recipient's email once accepted; the recipient
                                // always sees the sender's, since usernames aren't unique.
                                email = if (outgoing && status != "ACCEPTED") "" else userRow[UsersTable.email],
                                status = status,
                                outgoing = outgoing
                            )
                        } else null
                    }
                }

                call.respond(HttpStatusCode.OK, ApiResponse(true, data = friendsList))
            }

            post("/request") {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asString()
                val request = runCatching { call.receive<FriendRequestDto>() }.getOrNull()

                if (userId == null || request == null || request.targetEmailOrUsername.isBlank()) {
                    call.respond(HttpStatusCode.BadRequest, ApiResponse<Unit>(false, error = "Invalid request"))
                    return@post
                }

                val outcome = dbQuery { createFriendRequest(userId, request.targetEmailOrUsername) }
                if (outcome == RequestOutcome.SENT) {
                    call.respond(outcome.status, ApiResponse(true, data = outcome.message))
                } else {
                    call.respond(outcome.status, ApiResponse<Unit>(false, error = outcome.message, code = outcome.name))
                }
            }

            post("/accept") {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asString()
                val request = runCatching { call.receive<AcceptFriendDto>() }.getOrNull()

                if (userId == null || request == null) {
                    call.respond(HttpStatusCode.BadRequest, ApiResponse<Unit>(false, error = "Invalid request"))
                    return@post
                }

                val updatedCount = dbQuery {
                    FriendsTable.update({
                        (FriendsTable.userId eq request.friendId) and
                                (FriendsTable.friendId eq userId) and
                                (FriendsTable.status eq "PENDING")
                    }) {
                        it[status] = "ACCEPTED"
                    }
                }

                if (updatedCount > 0) {
                    call.respond(HttpStatusCode.OK, ApiResponse(true, data = "Friend request accepted"))
                } else {
                    call.respond(HttpStatusCode.NotFound, ApiResponse<Unit>(false, error = "Pending request not found", code = "PENDING_NOT_FOUND"))
                }
            }
        }
    }
}
