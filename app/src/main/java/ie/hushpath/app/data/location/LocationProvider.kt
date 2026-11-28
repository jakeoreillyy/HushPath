package ie.hushpath.app.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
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

/** True if the user allowed precise location. Allowing only approximate location is not enough. */
fun hasPreciseLocationPermission(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

/** Reads the device location with the platform [LocationManager], so no Play services are needed. */
class AndroidLocationProvider(context: Context) : LocationProvider {

    private val context = context.applicationContext

    override suspend fun currentOrigin(): Origin {
        // Only precise location counts. Approximate location, which Android 12 lets the user pick instead,
        // is treated as no permission, because a blurred start would give a route from the wrong street.
        val precise = hasPreciseLocationPermission(context)
        val manager = context.getSystemService(LocationManager::class.java)
        val locationOn = manager != null && LocationManagerCompat.isLocationEnabled(manager)

        val fix = if (precise && locationOn) findFix(manager) else null
        return chooseOrigin(permissionGranted = precise, locationOn = locationOn, fix = fix)
    }

    // Network is quick, and GPS is the more exact of the two when it has a fix.
    @SuppressLint("MissingPermission")
    private suspend fun findFix(manager: LocationManager): RoutePoint? {
        val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .filter { manager.isProviderEnabled(it) }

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
