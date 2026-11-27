package ie.hushpath.app.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationCompat
import androidx.core.location.LocationManagerCompat
import ie.hushpath.app.ui.plan.DublinCityCentre
import ie.hushpath.app.ui.plan.RoutePoint
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Why the walk starts from the city centre instead of the user's location. */
enum class FallbackReason { PERMISSION_DENIED, LOCATION_OFF, UNAVAILABLE }

/** Where a route starts. [fallbackReason] is null when [point] is the user's real location. */
data class Origin(val point: RoutePoint, val fallbackReason: FallbackReason? = null)

/** Uses the user's location when there is one, otherwise [DublinCityCentre] and the reason why not. */
fun chooseOrigin(permissionGranted: Boolean, locationOn: Boolean, fix: RoutePoint?): Origin = when {
    !permissionGranted -> Origin(DublinCityCentre, FallbackReason.PERMISSION_DENIED)
    !locationOn -> Origin(DublinCityCentre, FallbackReason.LOCATION_OFF)
    fix == null -> Origin(DublinCityCentre, FallbackReason.UNAVAILABLE)
    else -> Origin(fix)
}

interface LocationProvider {
    /** Never throws: any problem finding the user gives the city centre fallback. */
    suspend fun currentOrigin(): Origin
}

private const val FIX_TIMEOUT_MS = 5_000L

// An older last known fix could be from somewhere else entirely, so the city centre is used instead.
private const val MAX_LAST_FIX_AGE_MS = 10 * 60_000L

/** Reads the device location with the platform [LocationManager], so no Play services are needed. */
class AndroidLocationProvider(context: Context) : LocationProvider {

    private val context = context.applicationContext

    override suspend fun currentOrigin(): Origin {
        val fine = isGranted(Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = isGranted(Manifest.permission.ACCESS_COARSE_LOCATION)
        val manager = context.getSystemService(LocationManager::class.java)
        val locationOn = manager != null && LocationManagerCompat.isLocationEnabled(manager)

        val fix = if ((fine || coarse) && locationOn) findFix(manager, fine) else null
        return chooseOrigin(permissionGranted = fine || coarse, locationOn = locationOn, fix = fix)
    }

    private fun isGranted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    // Network is quick and works with approximate location. GPS needs the precise permission before
    // Android 12; from then on it works with approximate location too and the fix comes back blurred.
    @SuppressLint("MissingPermission")
    private suspend fun findFix(manager: LocationManager, fine: Boolean): RoutePoint? {
        val providers = buildList {
            add(LocationManager.NETWORK_PROVIDER)
            if (fine || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.GPS_PROVIDER)
        }.filter { manager.isProviderEnabled(it) }

        return try {
            providers.firstNotNullOfOrNull { provider ->
                withTimeoutOrNull(FIX_TIMEOUT_MS) { currentLocation(manager, provider) }
            } ?: providers.mapNotNull { manager.getLastKnownLocation(it) }.firstOrNull {
                SystemClock.elapsedRealtime() - LocationCompat.getElapsedRealtimeMillis(it) < MAX_LAST_FIX_AGE_MS
            }
        } catch (_: SecurityException) {
            null
        }?.let { RoutePoint(it.latitude, it.longitude) }
    }

    @SuppressLint("MissingPermission")
    private suspend fun currentLocation(manager: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            LocationManagerCompat.getCurrentLocation(
                manager,
                provider,
                signal,
                ContextCompat.getMainExecutor(context)
            ) { location -> continuation.resume(location) }
        }
}
