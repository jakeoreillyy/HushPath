package ie.hushpath.backend.db

import org.jetbrains.exposed.sql.Table

object UsersTable : Table("users") {
    val id = varchar("id", 128)
    val username = varchar("username", 128)
    val email = varchar("email", 256).uniqueIndex()
    val passwordHash = varchar("password_hash", 256)
    val createdAt = long("created_at")

    override val primaryKey = PrimaryKey(id)
}

object FriendsTable : Table("friends") {
    val id = long("id").autoIncrement()
    val userId = varchar("user_id", 128).references(UsersTable.id)
    val friendId = varchar("friend_id", 128).references(UsersTable.id)
    val status = varchar("status", 32) // PENDING, ACCEPTED
    val createdAt = long("created_at")

    override val primaryKey = PrimaryKey(id)
}

object WalksTable : Table("walks") {
    val id = long("id").autoIncrement()
    val userId = varchar("user_id", 128).references(UsersTable.id)
    val destination = varchar("destination", 256)
    val distanceKm = float("distance_km")
    val durationMinutes = integer("duration_minutes")
    val sensoryTags = varchar("sensory_tags", 256)
    val timestamp = long("timestamp")

    override val primaryKey = PrimaryKey(id)
}
