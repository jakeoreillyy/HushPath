package ie.hushpath.app.ui.routecompare

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.Dash
import com.google.android.gms.maps.model.Gap
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.ComposeMapColorScheme
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.GoogleMapComposable
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import ie.hushpath.app.R
import ie.hushpath.app.ui.map.toLatLng
import ie.hushpath.app.ui.plan.RouteResult
import ie.hushpath.app.ui.plan.SampleRouteComparison
import ie.hushpath.app.ui.theme.HushPathTheme

private val MapHeight = 220.dp
private val MapPadding = 32.dp
private const val INITIAL_ZOOM = 15f

private val QuietWidth = 5.dp
private val ShortestWidth = 4.dp
private val DashLength = 6.dp
private val GapLength = 4.dp

/** Space left around a route when a full-screen map fits the camera to it. */
val RouteFitPadding = 48.dp

/**
 * The least height a route is fitted into, between whatever covers the map. Any less and it's too small to
 * read, and the Maps SDK throws once the padding leaves no room at all.
 */
val MinRouteFitHeight = 48.dp

/** The area the routes cover, or null if none has any points. */
fun routeBounds(vararg routes: RouteResult): LatLngBounds? =
    routes.flatMap { it.path }.takeIf { it.isNotEmpty() }
        ?.let { points -> LatLngBounds.builder().apply { points.forEach { include(it.toLatLng()) } }.build() }

/** The quiet route as a solid line over the shortest one as a dashed line, for any Google map. */
@GoogleMapComposable
@Composable
fun RouteLines(quiet: RouteResult, shortest: RouteResult) {
    val density = LocalDensity.current
    // The Maps SDK takes widths and dash lengths in pixels.
    with(density) {
        Polyline(
            points = shortest.path.map { it.toLatLng() },
            color = MaterialTheme.colorScheme.secondary,
            width = ShortestWidth.toPx(),
            pattern = listOf(Dash(DashLength.toPx()), Gap(GapLength.toPx()))
        )
        Polyline(
            points = quiet.path.map { it.toLatLng() },
            color = MaterialTheme.colorScheme.primary,
            width = QuietWidth.toPx(),
            zIndex = 1f
        )
    }
}

/** One route as a solid line, for the map shown while walking it. */
@GoogleMapComposable
@Composable
fun SelectedRouteLine(route: RouteResult) {
    Polyline(
        points = route.path.map { it.toLatLng() },
        color = MaterialTheme.colorScheme.primary,
        width = with(LocalDensity.current) { QuietWidth.toPx() }
    )
}

@Composable
fun RouteMap(
    quiet: RouteResult,
    shortest: RouteResult,
    modifier: Modifier = Modifier
) {
    val quietColor = MaterialTheme.colorScheme.primary
    val shortestColor = MaterialTheme.colorScheme.secondary
    val density = LocalDensity.current
    val bounds = routeBounds(quiet, shortest)
    // Start over the routes so the map doesn't show the whole world before onMapLoaded fits them.
    val cameraPositionState = rememberCameraPositionState {
        bounds?.let { position = CameraPosition.fromLatLngZoom(it.center, INITIAL_ZOOM) }
    }

    // Fit the camera once the map is ready, and again whenever the routes change.
    var mapLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(bounds, mapLoaded) {
        if (mapLoaded && bounds != null) {
            val padding = with(density) { MapPadding.roundToPx() }
            cameraPositionState.move(CameraUpdateFactory.newLatLngBounds(bounds, padding))
        }
    }

    Column(modifier = modifier) {
        GoogleMap(
            modifier = Modifier
                .fillMaxWidth()
                .height(MapHeight)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            cameraPositionState = cameraPositionState,
            contentDescription = stringResource(R.string.route_compare_map_description),
            uiSettings = MapUiSettings(
                zoomControlsEnabled = false,
                zoomGesturesEnabled = false,
                scrollGesturesEnabled = false,
                rotationGesturesEnabled = false,
                tiltGesturesEnabled = false,
                mapToolbarEnabled = false,
                myLocationButtonEnabled = false
            ),
            mapColorScheme = ComposeMapColorScheme.FOLLOW_SYSTEM,
            onMapLoaded = { mapLoaded = true }
        ) {
            RouteLines(quiet = quiet, shortest = shortest)
            quiet.path.lastOrNull()?.let { Marker(state = rememberUpdatedMarkerState(position = it.toLatLng())) }
        }

        Column(
            modifier = Modifier.padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            LegendItem(
                label = stringResource(R.string.route_compare_legend_quiet),
                color = quietColor,
                dashed = false
            )
            LegendItem(
                label = stringResource(R.string.route_compare_legend_shortest),
                color = shortestColor,
                dashed = true
            )
        }
    }
}

@Composable
private fun LegendItem(label: String, color: Color, dashed: Boolean) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(modifier = Modifier.size(width = 32.dp, height = 8.dp)) {
            drawLine(
                color = color,
                start = Offset(0f, size.height / 2),
                end = Offset(size.width, size.height / 2),
                strokeWidth = (if (dashed) ShortestWidth else QuietWidth).toPx(),
                cap = if (dashed) StrokeCap.Butt else StrokeCap.Round,
                pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(DashLength.toPx(), GapLength.toPx())) else null
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun RouteMapPreview() {
    HushPathTheme {
        Box(modifier = Modifier.background(MaterialTheme.colorScheme.background).padding(16.dp)) {
            RouteMap(
                quiet = SampleRouteComparison.quiet,
                shortest = SampleRouteComparison.shortest
            )
        }
    }
}
