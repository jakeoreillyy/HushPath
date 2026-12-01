package ie.hushpath.backend.routes

import ie.hushpath.backend.db.DatabaseFactory.dbQuery
import ie.hushpath.backend.db.FriendsTable
import ie.hushpath.backend.db.HiddenWalksTable
import ie.hushpath.backend.db.MAX_DESTINATION_LENGTH
import ie.hushpath.backend.db.MAX_SENSORY_TAGS_LENGTH
import ie.hushpath.backend.db.UsersTable
import ie.hushpath.backend.db.WalksTable
import ie.hushpath.backend.models.*
import io.ktor.http.*
import io.ktor.server.auth.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import org.jetbrains.exposed.exceptions.ExposedSQLException
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.or
import org.jetbrains.exposed.sql.selectAll

// The feed returns only the most recent walks.
private const val FEED_LIMIT = 100
private const val SQL_STATE_UNIQUE_VIOLATION = "23505"

// Text must fit its column (longer values would be a database error and a 500), and numbers can't be negative.
private fun ShareWalkRequest.isValid(): Boolean =
    destination.isNotBlank() && destination.length <= MAX_DESTINATION_LENGTH &&
        sensoryTags.length <= MAX_SENSORY_TAGS_LENGTH &&
        distanceKm >= 0f && durationMinutes >= 0

// Must run inside a transaction: the ids of everyone with an accepted friendship with the user.
private fun acceptedFriendIds(userId: String): Set<String> =
    FriendsTable.selectAll().where {
        ((FriendsTable.userId eq userId) or (FriendsTable.friendId eq userId)) and
                (FriendsTable.status eq "ACCEPTED")
    }.map { row ->
        if (row[FriendsTable.userId] == userId) row[FriendsTable.friendId] else row[FriendsTable.userId]
    }.toSet()

fun Route.walkRoutes() {
    authenticate("auth-jwt") {
        route("/walks") {

            post("/share") {
                val userId = call.userId
                val request = runCatching { call.receive<ShareWalkRequest>() }.getOrNull()

                if (request == null || !request.isValid()) {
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

            // Deletes one of the user's own walks, which removes it from every friend's feed too.
            delete("/{walkId}") {
                val userId = call.userId
                val walkId = call.parameters["walkId"]?.toLongOrNull()

                val removed = if (walkId == null) 0 else dbQuery {
                    WalksTable.deleteWhere { (WalksTable.id eq walkId) and (WalksTable.userId eq userId) }
                }

                if (removed > 0) {
                    call.respond(HttpStatusCode.OK, ApiResponse(true, data = "Walk deleted"))
                } else {
                    call.respond(HttpStatusCode.NotFound, ApiResponse<Unit>(false, error = "Walk not found", code = "WALK_NOT_FOUND"))
                }
            }

            // Rejects a friend's walk: it stops showing in this user's feed. Only a friend's walk can be rejected,
            // so the answer for anyone else's (or a missing) walk is the same 404.
            post("/{walkId}/reject") {
                val userId = call.userId
                val walkId = call.parameters["walkId"]?.toLongOrNull()

                // Two taps at once can both try to insert; the primary key refuses the second, which is fine.
                val rejected = walkId != null && try {
                    dbQuery {
                        val walkerId = WalksTable.selectAll().where { WalksTable.id eq walkId }
                            .singleOrNull()?.get(WalksTable.userId)
                        if (walkerId == null || walkerId == userId || walkerId !in acceptedFriendIds(userId)) {
                            false
                        } else {
                            val alreadyRejected = HiddenWalksTable.selectAll().where {
                                (HiddenWalksTable.userId eq userId) and (HiddenWalksTable.walkId eq walkId)
                            }.any()
                            if (!alreadyRejected) {
                                HiddenWalksTable.insert {
                                    it[HiddenWalksTable.userId] = userId
                                    it[HiddenWalksTable.walkId] = walkId
                                }
                            }
                            true
                        }
                    }
                } catch (e: ExposedSQLException) {
                    if (e.sqlState == SQL_STATE_UNIQUE_VIOLATION) true else throw e
                }

                if (rejected) {
                    call.respond(HttpStatusCode.OK, ApiResponse(true, data = "Walk rejected"))
                } else {
                    call.respond(HttpStatusCode.NotFound, ApiResponse<Unit>(false, error = "Walk not found", code = "WALK_NOT_FOUND"))
                }
            }

            get("/feed") {
                val userId = call.userId
                val feed = dbQuery {
                    val friendIds = acceptedFriendIds(userId) + userId // Include user's own walks in the feed
                    val rejectedIds = HiddenWalksTable.select(HiddenWalksTable.walkId).where { HiddenWalksTable.userId eq userId }

                    // The newest walks from friends and user, each with its walker's name; id breaks timestamp ties.
                    (WalksTable innerJoin UsersTable).select(WalksTable.columns + UsersTable.username)
                        .where { (WalksTable.userId inList friendIds) and (WalksTable.id notInSubQuery rejectedIds) }
                        .orderBy(WalksTable.timestamp to SortOrder.DESC, WalksTable.id to SortOrder.DESC)
                        .limit(FEED_LIMIT)
                        .map { row ->
                            SharedWalkDto(
                                id = row[WalksTable.id],
                                senderId = row[WalksTable.userId],
                                senderName = row[UsersTable.username],
                                destination = row[WalksTable.destination],
                                distanceKm = row[WalksTable.distanceKm],
                                durationMinutes = row[WalksTable.durationMinutes],
                                sensoryTags = row[WalksTable.sensoryTags],
                                timestamp = row[WalksTable.timestamp]
                            )
                        }
                }

                call.respond(HttpStatusCode.OK, ApiResponse(true, data = feed))
            }
        }
    }
}
