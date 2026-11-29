package ie.hushpath.app.ui.plan

import androidx.annotation.DrawableRes
import ie.hushpath.app.R
import ie.hushpath.app.data.db.SavedPlaceEntity
import java.io.Serializable

data class SavedPlace(
    val id: Long = 0,
    val name: String,
    val address: String = "",
    val point: RoutePoint,
    val iconResName: String = "ic_location_on"
) : Serializable {
    @get:DrawableRes
    val iconResId: Int
        get() = when (iconResName) {
            "ic_home" -> R.drawable.ic_home
            "ic_work" -> R.drawable.ic_work
            "ic_local_cafe" -> R.drawable.ic_local_cafe
            else -> R.drawable.ic_location_on
        }

    fun toPlace(): Place = Place(name, point)
}

fun SavedPlaceEntity.toSavedPlace(): SavedPlace = SavedPlace(
    id = placeId,
    name = name,
    address = address,
    point = RoutePoint(latitude, longitude),
    iconResName = iconResName
)

fun SavedPlace.toEntity(userId: String): SavedPlaceEntity = SavedPlaceEntity(
    placeId = id,
    userId = userId,
    name = name,
    address = address,
    latitude = point.lat,
    longitude = point.lng,
    iconResName = iconResName
)
