package ie.hushpath.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "user_preferences")
data class UserPreferencesEntity(
    @PrimaryKey
    val userId: String,
    val avoidSteps: Boolean,
    val litStreets: Boolean,
    val preferParks: Boolean,
    val avoidBusy: Boolean,
    val defaultDetour: Float
)
