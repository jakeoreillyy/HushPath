package ie.hushpath.backend.db

import org.jetbrains.exposed.sql.ReferenceOption
import org.jetbrains.exposed.sql.Table

// Column sizes, shared with the routes so they can reject longer input with a 400 instead of a database error.
const val MAX_USERNAME_LENGTH = 128
const val MAX_EMAIL_LENGTH = 256
const val MAX_DESTINATION_LENGTH = 256
const val MAX_SENSORY_TAGS_LENGTH = 256

object UsersTable : Table("users") {
    val id = varchar("id", 128)
    val username = varchar("username", MAX_USERNAME_LENGTH)
    val email = varchar("email", MAX_EMAIL_LENGTH).uniqueIndex()
    val passwordHash = varchar("password_hash", 256)
    val createdAt = long("created_at")

    override val primaryKey = PrimaryKey(id)
}

object FriendsTable : Table("friends") {
    val id = long("id").autoIncrement()
    val userId = varchar("user_id", 128).references(UsersTable.id, onDelete = ReferenceOption.CASCADE)
    val friendId = varchar("friend_id", 128).references(UsersTable.id, onDelete = ReferenceOption.CASCADE)
    val status = varchar("status", 32) // PENDING, ACCEPTED
    val createdAt = long("created_at")

    override val primaryKey = PrimaryKey(id)

    init {
        uniqueIndex(userId, friendId)
        index(false, friendId)
    }
}

object WalksTable : Table("walks") {
    val id = long("id").autoIncrement()
    val userId = varchar("user_id", 128).references(UsersTable.id, onDelete = ReferenceOption.CASCADE)
    val destination = varchar("destination", MAX_DESTINATION_LENGTH)
    val distanceKm = float("distance_km")
    val durationMinutes = integer("duration_minutes")
    val sensoryTags = varchar("sensory_tags", MAX_SENSORY_TAGS_LENGTH)
    val timestamp = long("timestamp")

    override val primaryKey = PrimaryKey(id)

    init {
        index(false, userId, timestamp)
    }
}

// A friend's walk the user has rejected: it no longer shows in that user's feed (the walker's own copy is untouched).
object HiddenWalksTable : Table("hidden_walks") {
    val userId = varchar("user_id", 128).references(UsersTable.id, onDelete = ReferenceOption.CASCADE)
    val walkId = long("walk_id").references(WalksTable.id, onDelete = ReferenceOption.CASCADE)

    override val primaryKey = PrimaryKey(userId, walkId)
}

object UserPreferencesTable : Table("user_preferences") {
    val userId = varchar("user_id", 128).references(UsersTable.id, onDelete = ReferenceOption.CASCADE)
    val avoidSteps = bool("avoid_steps").default(false)
    val litStreets = bool("lit_streets").default(false)
    val preferParks = bool("prefer_parks").default(false)
    val avoidBusy = bool("avoid_busy").default(false)
    val defaultDetour = float("default_detour").default(1.5f)

    override val primaryKey = PrimaryKey(userId)
}
