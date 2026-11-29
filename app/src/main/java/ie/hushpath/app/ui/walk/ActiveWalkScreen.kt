package ie.hushpath.app.ui.walk

import android.content.res.Configuration
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.maps.android.compose.ComposeMapColorScheme
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import ie.hushpath.app.R
import ie.hushpath.app.data.location.hasPreciseLocationPermission
import ie.hushpath.app.ui.map.toLatLng
import ie.hushpath.app.ui.plan.DublinCityCentre
import ie.hushpath.app.ui.plan.PlanViewModel
import ie.hushpath.app.ui.plan.RouteCompareUiState
import ie.hushpath.app.ui.plan.RouteResult
import ie.hushpath.app.ui.plan.SampleRouteComparison
import ie.hushpath.app.ui.routecompare.MinRouteFitHeight
import ie.hushpath.app.ui.routecompare.RouteFitPadding
import ie.hushpath.app.ui.routecompare.RouteStatus
import ie.hushpath.app.ui.routecompare.SelectedRouteLine
import ie.hushpath.app.ui.routecompare.routeBounds
import ie.hushpath.app.ui.theme.HushPathTheme
import java.text.NumberFormat
import java.util.Date

private const val WALK_MAP_ZOOM = 15f

@Composable
fun ActiveWalkScreen(
    planViewModel: PlanViewModel,
    activeWalkViewModel: ActiveWalkViewModel,
    onStopWalk: () -> Unit
) {
    val uiState by activeWalkViewModel.uiState.collectAsStateWithLifecycle()
    val shareState by activeWalkViewModel.shareState.collectAsStateWithLifecycle()
    val walkEnded by activeWalkViewModel.walkEnded.collectAsStateWithLifecycle()
    val tripChoices by planViewModel.choices.collectAsStateWithLifecycle()
    val compareState by planViewModel.compareState.collectAsStateWithLifecycle()
    val tripDestination = tripChoices.destination?.name

    val comparison = (compareState as? RouteCompareUiState.Success)?.comparison
    val chosenRoute = comparison?.route(tripChoices.route)
    val summary = comparison?.let { buildWalkSummary(tripChoices, it) }
    val walkName = tripDestination ?: stringResource(R.string.walk_unnamed)
    val startName = tripChoices.start?.name ?: stringResource(R.string.walk_current_location)

    LaunchedEffect(tripDestination) {
        activeWalkViewModel.updateRouteInfo(tripDestination)
    }

    // After the app is killed it can reopen mid-walk, where nothing has found the user, so the route
    // (and the summary saved when the walk stops) would never arrive.
    LaunchedEffect(Unit) { planViewModel.lookUpOriginIfMissing() }

    // Leaves only after the walk is saved, which runs in the ViewModel and so isn't cancelled by leaving.
    LaunchedEffect(walkEnded) { if (walkEnded) onStopWalk() }

    ActiveWalkContent(
        uiState = uiState,
        chosenRoute = chosenRoute,
        routeState = compareState,
        shareState = shareState,
        // Only signed-in users can share, and only once there is a route to describe.
        canShare = activeWalkViewModel.canShare && summary != null,
        onRetryRoute = planViewModel::retryCompare,
        onReroute = activeWalkViewModel::triggerReroute,
        onShare = { summary?.let { activeWalkViewModel.shareWalk(walkName, it) } },
        onConfirmStop = { activeWalkViewModel.stopWalk(summary, startName, walkName) }
    )
}

@Composable
internal fun ActiveWalkContent(
    uiState: ActiveWalkUiState,
    chosenRoute: RouteResult?,
    routeState: RouteCompareUiState,
    shareState: ShareState,
    canShare: Boolean,
    onRetryRoute: () -> Unit,
    onReroute: () -> Unit,
    onShare: () -> Unit,
    onConfirmStop: () -> Unit
) {
    val context = LocalContext.current
    var showConfirmDialog by remember { mutableStateOf(false) }

    BackHandler { showConfirmDialog = true }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // Stops the map and buttons at the system navigation bar.
            .navigationBarsPadding()
    ) {
        val cameraPositionState = rememberCameraPositionState {
            position = CameraPosition.fromLatLngZoom(DublinCityCentre.toLatLng(), WALK_MAP_ZOOM)
        }
        // Heights of the cards, measured so the route and the map's own controls (Google logo, which the
        // Maps terms require to stay visible) stay clear of them.
        val density = LocalDensity.current
        var bottomPanelHeight by remember { mutableStateOf(0.dp) }
        var topPanelHeight by remember { mutableStateOf(0.dp) }
        var mapHeight by remember { mutableStateOf(0.dp) }
        // Plus the 20.dp screen padding around the cards and a small gap beside them. The top card also sits
        // below the status bar and any cutout, which the map (drawn edge to edge) runs under.
        val topPadding = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() + topPanelHeight + 28.dp
        val bottomPadding = bottomPanelHeight + 28.dp

        // Fit the route between the cards once the map has been laid out, unless they leave too little room
        // (landscape or large text), where the Maps SDK would throw.
        var mapLoaded by remember { mutableStateOf(false) }
        val bounds = remember(chosenRoute) { chosenRoute?.let { routeBounds(it) } }
        val hasRoom = mapHeight - topPadding - bottomPadding >= RouteFitPadding * 2 + MinRouteFitHeight
        LaunchedEffect(bounds, mapLoaded, hasRoom) {
            if (mapLoaded && hasRoom && bounds != null) {
                val padding = with(density) { RouteFitPadding.roundToPx() }
                cameraPositionState.animate(CameraUpdateFactory.newLatLngBounds(bounds, padding))
            }
        }

        GoogleMap(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { mapHeight = with(density) { it.height.toDp() } },
            cameraPositionState = cameraPositionState,
            // The blue dot where the user is. The map throws if it's turned on without the permission.
            properties = MapProperties(isMyLocationEnabled = hasPreciseLocationPermission(context)),
            contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
            uiSettings = MapUiSettings(zoomControlsEnabled = false),
            mapColorScheme = ComposeMapColorScheme.FOLLOW_SYSTEM,
            onMapLoaded = { mapLoaded = true }
        ) {
            chosenRoute?.let { route ->
                SelectedRouteLine(route)
                // Green for where the walk starts, the usual red pin for where it ends.
                route.path.firstOrNull()?.let {
                    Marker(
                        state = rememberUpdatedMarkerState(position = it.toLatLng()),
                        icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN)
                    )
                }
                route.path.lastOrNull()?.let { Marker(state = rememberUpdatedMarkerState(position = it.toLatLng())) }
            }
        }

        when (val state = uiState) {
            ActiveWalkUiState.Loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))

            is ActiveWalkUiState.Active -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    // Keeps the cards clear of the status bar and any display cutout.
                    .safeDrawingPadding()
                    .padding(20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { topPanelHeight = with(density) { it.height.toDp() } },
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.walk_next_instruction),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = stringResource(state.weather.condition.labelRes(), formatTime(state.weather.atMillis)),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = when (val instruction = state.instruction) {
                                is WalkInstruction.TurnLeft -> stringResource(
                                    R.string.turn_instruction_left,
                                    instruction.streetName,
                                    instruction.distanceMetres
                                )
                                WalkInstruction.Rerouting -> stringResource(R.string.turn_instruction_rerouting)
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        // The walk goes on without a route, so say why there is none on the map.
                        routeState.takeIf { it !is RouteCompareUiState.Success }?.let { notReady ->
                            Spacer(modifier = Modifier.height(8.dp))
                            RouteStatus(notReady, onRetry = onRetryRoute)
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { bottomPanelHeight = with(density) { it.height.toDp() } }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Card(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = stringResource(R.string.steps_card_label),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = NumberFormat.getIntegerInstance().format(state.stepCount),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        Card(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = stringResource(R.string.time_left_card_label),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.home_estimate, state.minutesLeft),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (shareState == ShareState.SHARED) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.walk_shared_success),
                                modifier = Modifier.padding(12.dp),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else if (shareState == ShareState.SESSION_EXPIRED) {
                        // No retry button: sharing can't work again until the user logs in.
                        Text(
                            text = stringResource(R.string.error_session_expired),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    } else if (canShare) {
                        if (shareState == ShareState.FAILED) {
                            Text(
                                text = stringResource(R.string.walk_share_failed),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                        }
                        OutlinedButton(
                            onClick = onShare,
                            enabled = shareState != ShareState.SENDING,
                            modifier = Modifier.fillMaxWidth().height(48.dp).padding(bottom = 8.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(stringResource(R.string.share_walk_button), fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = onReroute,
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            ),
                            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                        ) {
                            Text(
                                text = stringResource(R.string.reroute_button),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Button(
                            onClick = { showConfirmDialog = true },
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            )
                        ) {
                            Text(
                                text = stringResource(R.string.stop_walk_button),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }
        }
    }

    if (showConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            title = { Text(stringResource(R.string.confirm_stop_title)) },
            text = { Text(stringResource(R.string.confirm_stop_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConfirmDialog = false
                        onConfirmStop()
                    }
                ) {
                    Text(
                        stringResource(R.string.confirm_stop_yes),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDialog = false }) {
                    Text(stringResource(R.string.confirm_stop_no))
                }
            }
        )
    }
}

private fun WeatherCondition.labelRes(): Int = when (this) {
    WeatherCondition.RAIN -> R.string.weather_rain_at
}

// Formats a time in the app language, following the phone's 12/24-hour setting.
@Composable
private fun formatTime(epochMillis: Long): String =
    DateFormat.getTimeFormat(LocalContext.current).format(Date(epochMillis))

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun ActiveWalkScreenPreview() {
    HushPathTheme {
        ActiveWalkContent(
            uiState = ActiveWalkUiState.Active(),
            chosenRoute = SampleRouteComparison.quiet,
            routeState = RouteCompareUiState.Success(SampleRouteComparison),
            shareState = ShareState.IDLE,
            canShare = true,
            onRetryRoute = {},
            onReroute = {},
            onShare = {},
            onConfirmStop = {}
        )
    }
}
