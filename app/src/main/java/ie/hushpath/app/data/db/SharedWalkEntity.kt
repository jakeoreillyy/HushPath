package ie.hushpath.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "shared_walks")
data class SharedWalkEntity(
    @PrimaryKey
    val walkId: Long,
    val senderId: String,
    val senderName: String,
    val destination: String,
    val distanceKm: Float,
    val durationMinutes: Int,
    val sensoryTags: String,
    val timestamp: Long
)
