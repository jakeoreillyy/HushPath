package ie.hushpath.backend.routes

import ie.hushpath.backend.db.DatabaseFactory.dbQuery
import ie.hushpath.backend.db.FriendsTable
import ie.hushpath.backend.db.MAX_DESTINATION_LENGTH
import ie.hushpath.backend.db.MAX_SENSORY_TAGS_LENGTH
import ie.hushpath.backend.db.UsersTable
import ie.hushpath.backend.db.WalksTable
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

// Text must fit its column (longer values would be a database error and a 500), and numbers can't be negative.
private fun ShareWalkRequest.isValid(): Boolean =
    destination.isNotBlank() && destination.length <= MAX_DESTINATION_LENGTH &&
        sensoryTags.length <= MAX_SENSORY_TAGS_LENGTH &&
        distanceKm >= 0f && durationMinutes >= 0

fun Route.walkRoutes() {
    authenticate("auth-jwt") {
        route("/walks") {

            post("/share") {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asString()
                val request = runCatching { call.receive<ShareWalkRequest>() }.getOrNull()

                if (userId == null || request == null || !request.isValid()) {
                    call.respond(HttpStatusCode.BadRequest, ApiResponse<Unit>(false, error = "Invalid walk payload", code = "INVALID_WALK"))
                    return@post
                }

                val walkId = dbQuery {
                    WalksTable.insert {
                        it[WalksTable.userId] = userId
                        it[destination] = request.destination
                        it[distanceKm] = request.distanceKm
                        it[durationMinutes] = request.durationMinutes
                        it[sensoryTags] = request.sensoryTags
                        it[timestamp] = System.currentTimeMillis()
                    } get WalksTable.id
                }

                call.respond(HttpStatusCode.Created, ApiResponse(true, data = "Walk shared successfully with ID $walkId"))
            }

            get("/feed") {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asString()

                if (userId == null) {
                    call.respond(HttpStatusCode.Unauthorized, ApiResponse<List<SharedWalkDto>>(false, error = "Unauthorized"))
                    return@get
                }

                val feed = dbQuery {
                    // Find IDs of all accepted friends
                    val friendIds = FriendsTable.selectAll().where {
                        ((FriendsTable.userId eq userId) or (FriendsTable.friendId eq userId)) and
                                (FriendsTable.status eq "ACCEPTED")
                    }.map { row ->
                        if (row[FriendsTable.userId] == userId) row[FriendsTable.friendId] else row[FriendsTable.userId]
                    }.toSet() + userId // Include user's own walks in the feed

                    // Retrieve walks from friends and user
                    WalksTable.selectAll().where { WalksTable.userId inList friendIds }
                        .sortedByDescending { it[WalksTable.timestamp] }
                        .mapNotNull { walkRow ->
                            val walkerId = walkRow[WalksTable.userId]
                            val userRow = UsersTable.selectAll().where { UsersTable.id eq walkerId }.singleOrNull()
                            if (userRow != null) {
                                SharedWalkDto(
                                    id = walkRow[WalksTable.id],
                                    senderId = walkerId,
                                    senderName = userRow[UsersTable.username],
                                    destination = walkRow[WalksTable.destination],
                                    distanceKm = walkRow[WalksTable.distanceKm],
                                    durationMinutes = walkRow[WalksTable.durationMinutes],
                                    sensoryTags = walkRow[WalksTable.sensoryTags],
                                    timestamp = walkRow[WalksTable.timestamp]
                                )
                            } else null
                        }
                }

                call.respond(HttpStatusCode.OK, ApiResponse(true, data = feed))
            }
        }
    }
}
