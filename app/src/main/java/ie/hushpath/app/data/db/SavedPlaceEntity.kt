package ie.hushpath.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "saved_places")
data class SavedPlaceEntity(
    @PrimaryKey(autoGenerate = true)
    val placeId: Long = 0,
    val userId: String,
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val iconResName: String
)
