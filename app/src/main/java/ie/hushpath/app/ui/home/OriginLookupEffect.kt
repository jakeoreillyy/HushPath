package ie.hushpath.app.ui.home

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import ie.hushpath.app.data.location.FallbackReason
import ie.hushpath.app.data.location.Origin

/**
 * Looks up where the user is each time the screen resumes, so turning location on in Settings takes
 * effect, and asks for location permission the first time a lookup finds it missing. The permission
 * dialog pauses the screen, so closing it resumes the screen and looks up again; the result needs no handling.
 */
@Composable
fun OriginLookupEffect(origin: Origin?, onLookUp: () -> Unit) {
    var asked by rememberSaveable { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {}

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onLookUp() }

    LaunchedEffect(origin?.fallbackReason) {
        if (origin?.fallbackReason == FallbackReason.PERMISSION_DENIED && !asked) {
            asked = true
            launcher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        }
    }
}
