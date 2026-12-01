package ie.hushpath.app.ui.home

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import ie.hushpath.app.data.location.FallbackReason
import ie.hushpath.app.data.location.Origin

/** Whether the user's precise location is available, and how to ask for it when it isn't. */
class LocationAccess(
    /**
     * True once the user has allowed precise location and turned location on, or while that is still being checked.
     * Not having a fix yet doesn't count, since that's nothing the user can turn on.
     */
    val isOn: Boolean,
    /** Whatever turns it on: the permission dialog, the app's settings, or the device's location settings. */
    val turnOn: () -> Unit
) {
    companion object {
        /** For previews, where location is never asked for. */
        val On = LocationAccess(isOn = true, turnOn = {})
    }
}

/**
 * Looks up where the user is each time the screen resumes, so turning location on in Settings takes
 * effect, and asks for location permission the first time a lookup finds it missing. The permission
 * dialog pauses the screen, so closing it resumes the screen and looks up again.
 * The returned [LocationAccess] lets the screen ask again when the user wants something that needs location.
 */
@Composable
fun rememberLocationAccess(origin: Origin?, onLookUp: () -> Unit): LocationAccess {
    val context = LocalContext.current
    var asked by rememberSaveable { mutableStateOf(false) }
    // Set when a request comes back without precise location and Android won't explain why again, which
    // happens once the dialog has been refused twice and Android stops showing it. Then only settings can allow it.
    var blocked by rememberSaveable { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        val activity = context.findActivity()
        blocked = granted[Manifest.permission.ACCESS_FINE_LOCATION] != true && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.ACCESS_FINE_LOCATION)
    }

    // Both are asked for, as Android 12 and later need, but only precise location is accepted.
    fun requestPermission() {
        asked = true
        launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onLookUp() }

    LaunchedEffect(origin?.fallbackReason) {
        if (origin?.fallbackReason == FallbackReason.PERMISSION_DENIED && !asked) requestPermission()
    }

    val reason = origin?.fallbackReason
    return remember(reason) {
        LocationAccess(
            isOn = reason == null || reason == FallbackReason.UNAVAILABLE,
            turnOn = {
                when (reason) {
                    FallbackReason.PERMISSION_DENIED -> if (blocked) context.openAppSettings() else requestPermission()
                    FallbackReason.LOCATION_OFF -> context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                    else -> Unit
                }
            }
        )
    }
}

private fun Context.openAppSettings() {
    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
}

private fun Context.findActivity(): Activity? {
    var context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}
