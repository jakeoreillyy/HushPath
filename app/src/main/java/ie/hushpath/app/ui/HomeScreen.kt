package ie.hushpath.app.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.ComposeMapColorScheme
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.rememberCameraPositionState
import ie.hushpath.app.R
import ie.hushpath.app.ui.theme.HushPathTheme

private val DublinCityCentre = LatLng(53.3498, -6.2603)
private const val CITY_ZOOM = 14f

@Composable
fun HomeScreen() {
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(DublinCityCentre, CITY_ZOOM)
    }

    GoogleMap(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant),
        cameraPositionState = cameraPositionState,
        contentDescription = stringResource(R.string.map_content_description),
        // Keeps the Google logo and map buttons clear of the status and navigation bars.
        contentPadding = WindowInsets.systemBars.asPaddingValues(),
        // Follows the phone for now. Switch to the app's own theme setting once Settings (#9) adds one.
        mapColorScheme = ComposeMapColorScheme.FOLLOW_SYSTEM
    )
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun HomeScreenPreview() {
    HushPathTheme {
        HomeScreen()
    }
}
