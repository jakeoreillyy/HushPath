package ie.hushpath.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "friends")
data class FriendEntity(
    @PrimaryKey
    val friendId: String,
    val username: String,
    val email: String,
    val status: String
)
