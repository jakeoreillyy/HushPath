package ie.hushpath.app.data.places

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import ie.hushpath.app.ui.plan.RoutePoint
import java.io.IOException
import kotlin.coroutines.resume
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.async
import kotlinx.coroutines.suspendCancellableCoroutine

/** Finds what a spot on the map is called, such as the address of a place the user tapped. */
interface ReverseGeocoder {
    /** A short name for [point], or null if it has none or the lookup fails. Never throws. */
    suspend fun nameAt(point: RoutePoint): String?
}

/**
 * The street address if there is one, such as "12 Pearse Street", otherwise the name of the building or
 * the area. Null if none of them is known. A feature name that is only a number is the house number again.
 */
fun describeAddress(
    subThoroughfare: String?,
    thoroughfare: String?,
    featureName: String?,
    locality: String?
): String? {
    val street = thoroughfare?.takeIf { it.isNotBlank() }
    if (street != null) return listOfNotNull(subThoroughfare?.takeIf { it.isNotBlank() }, street).joinToString(" ")
    return featureName?.takeIf { it.isNotBlank() && !it.all(Char::isDigit) }
        ?: locality?.takeIf { it.isNotBlank() }
}

private fun Address.describe() = describeAddress(subThoroughfare, thoroughfare, featureName, locality)

/** Uses the platform [Geocoder], so it needs no Maps key and no Play services of its own. */
class AndroidReverseGeocoder(context: Context) : ReverseGeocoder {

    private val geocoder: Geocoder? = Geocoder(context.applicationContext).takeIf { Geocoder.isPresent() }

    override suspend fun nameAt(point: RoutePoint): String? {
        val geocoder = geocoder ?: return null
        return try {
            addressAt(geocoder, point)?.describe()
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private suspend fun addressAt(geocoder: Geocoder, point: RoutePoint): Address? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine { continuation ->
                geocoder.getFromLocation(point.lat, point.lng, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) = continuation.resume(addresses.firstOrNull())

                    override fun onError(errorMessage: String?) = continuation.resume(null)
                })
            }
        } else {
            // Blocks until Google answers and ignores cancellation, so it runs off the main thread and on its own:
            // a caller that times out stops waiting instead of waiting for it to finish. A late answer is dropped.
            @OptIn(DelicateCoroutinesApi::class)
            GlobalScope.async(Dispatchers.IO) {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(point.lat, point.lng, 1)?.firstOrNull()
            }.await()
        }
}
