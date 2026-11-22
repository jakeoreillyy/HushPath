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
import org.jetbrains.exposed.sql.or
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update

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
                        val otherUserId = if (row[FriendsTable.userId] == userId) row[FriendsTable.friendId] else row[FriendsTable.userId]
                        val status = row[FriendsTable.status]

                        val userRow = UsersTable.selectAll().where { UsersTable.id eq otherUserId }.singleOrNull()
                        if (userRow != null) {
                            FriendDto(
                                id = userRow[UsersTable.id],
                                username = userRow[UsersTable.username],
                                email = userRow[UsersTable.email],
                                status = status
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

                val targetUser = dbQuery {
                    UsersTable.selectAll().where {
                        (UsersTable.email eq request.targetEmailOrUsername.lowercase()) or
                                (UsersTable.username eq request.targetEmailOrUsername)
                    }.singleOrNull()
                }

                if (targetUser == null) {
                    call.respond(HttpStatusCode.NotFound, ApiResponse<Unit>(false, error = "User not found"))
                    return@post
                }

                val targetId = targetUser[UsersTable.id]
                if (targetId == userId) {
                    call.respond(HttpStatusCode.BadRequest, ApiResponse<Unit>(false, error = "Cannot add yourself as friend"))
                    return@post
                }

                dbQuery {
                    FriendsTable.insert {
                        it[FriendsTable.userId] = userId
                        it[friendId] = targetId
                        it[status] = "PENDING"
                        it[createdAt] = System.currentTimeMillis()
                    }
                }

                call.respond(HttpStatusCode.Created, ApiResponse(true, data = "Friend request sent"))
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
                    call.respond(HttpStatusCode.NotFound, ApiResponse<Unit>(false, error = "Pending request not found"))
                }
            }
        }
    }
}
