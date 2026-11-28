package ie.hushpath.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "user_preferences")
data class UserPreferencesEntity(
    @PrimaryKey
    val userId: String,
    val avoidSteps: Boolean = false,
    val litStreets: Boolean = false,
    val preferParks: Boolean = false,
    val avoidBusy: Boolean = false,
    val defaultDetour: Float = 1.5f,
    val themeOption: String = "FOLLOW_SYSTEM"
)
