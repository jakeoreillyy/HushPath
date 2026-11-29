package ie.hushpath.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "walk_history")
data class WalkHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val walkId: Long = 0,
    val userId: String,
    val startLocation: String,
    val destination: String,
    val distanceKm: Float,
    val durationMinutes: Int,
    val sensoryTags: String,
    val timestamp: Long,
    // Quietness score of the route walked; null for walks saved before scores were recorded.
    val score: Int? = null,
    // Steps taken on the walk, counted by the phone or estimated from the distance. Null for older walks.
    val steps: Int? = null
)
