package ie.hushpath.app.ui.walk

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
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
import ie.hushpath.app.core.DublinCityCentre
import ie.hushpath.app.core.Maneuver
import ie.hushpath.app.core.RouteResult
import ie.hushpath.app.core.SampleRouteComparison
import ie.hushpath.app.data.location.WalkTrackingService
import ie.hushpath.app.data.location.hasPreciseLocationPermission
import ie.hushpath.app.ui.map.toLatLng
import ie.hushpath.app.ui.plan.PlanViewModel
import ie.hushpath.app.ui.plan.RouteCompareUiState
import ie.hushpath.app.ui.routecompare.MinRouteFitHeight
import ie.hushpath.app.ui.routecompare.RouteFitPadding
import ie.hushpath.app.ui.routecompare.RouteStatus
import ie.hushpath.app.ui.routecompare.SelectedRouteLine
import ie.hushpath.app.ui.routecompare.routeBounds
import ie.hushpath.app.ui.theme.HushPathTheme
import java.text.NumberFormat
import kotlinx.coroutines.flow.combine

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
    val context = LocalContext.current

    // The walk keeps the last route found, through a reroute that is loading or failed.
    val chosenRoute by activeWalkViewModel.route.collectAsStateWithLifecycle()
    // Shared and saved from the plan, as a reroute only covers the rest of the walk.
    val planned by activeWalkViewModel.planned.collectAsStateWithLifecycle()
    val summary = planned?.let { buildWalkSummary(tripChoices, it) }
    val walkName = tripDestination ?: stringResource(R.string.walk_unnamed)
    val startName = tripChoices.start?.name ?: stringResource(R.string.walk_current_location)

    // Tells the walk each route the plan finds and when it is looking for one. Passed on from a coroutine rather
    // than recomposition, which stops while the phone is locked, so the walk keeps up with its route then too.
    LaunchedEffect(Unit) {
        combine(planViewModel.compareState, planViewModel.choices) { state, choices -> state to choices.route }
            .collect { (state, type) -> activeWalkViewModel.onRouteState(state, type) }
    }

    // The walk asks for a new route when the walker leaves the route, or presses Reroute.
    LaunchedEffect(Unit) {
        activeWalkViewModel.rerouteRequests.collect { from ->
            if (from != null) planViewModel.rerouteFrom(from) else planViewModel.retryCompare()
        }
    }

    // Tracking runs in a foreground service so it goes on with the phone locked. Counting steps and showing its
    // notification need permissions, asked once here. If they are refused the walk goes on, with steps estimated.
    var permissionsAsked by rememberSaveable { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        WalkTrackingService.start(context)
    }
    LaunchedEffect(Unit) {
        // Without precise location nothing can be tracked, and Android refuses to start the service.
        if (!hasPreciseLocationPermission(context)) return@LaunchedEffect
        // A phone without a step counter has nothing to grant the activity permission for.
        val hasStepCounter = context.packageManager.hasSystemFeature(PackageManager.FEATURE_SENSOR_STEP_COUNTER)
        val missing = buildList {
            if (hasStepCounter && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(Manifest.permission.ACTIVITY_RECOGNITION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty() || permissionsAsked) {
            WalkTrackingService.start(context)
        } else {
            permissionsAsked = true
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    // After the app is killed it can reopen mid-walk, where nothing has found the user, so the route
    // (and the summary saved when the walk stops) would never arrive.
    LaunchedEffect(Unit) { planViewModel.lookUpOriginIfMissing() }

    // Leaves only after the walk is saved, which runs in the ViewModel and so isn't cancelled by leaving.
    LaunchedEffect(walkEnded) {
        if (walkEnded) {
            WalkTrackingService.stop(context)
            // Back to planning from the chosen start, not from where the walk last was.
            planViewModel.endReroutes()
            onStopWalk()
        }
    }

    ActiveWalkContent(
        uiState = uiState,
        chosenRoute = chosenRoute,
        routeState = compareState,
        shareState = shareState,
        // Only signed-in users can share, and only once there is a route to describe.
        canShare = activeWalkViewModel.canShare && summary != null,
        onRetryRoute = activeWalkViewModel::retryRoute,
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

        Column(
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
                    Text(
                        text = stringResource(R.string.walk_next_instruction),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    // Without a route on the map there is nothing to follow, and the status below says why.
                    val instructionText = when (val instruction = uiState.instruction) {
                        is WalkInstruction.Turn ->
                            stringResource(instruction.maneuver.instructionRes(), instruction.distanceMetres)
                        is WalkInstruction.Arrive ->
                            stringResource(R.string.turn_instruction_arrive, instruction.distanceMetres)
                        WalkInstruction.Rerouting -> stringResource(R.string.turn_instruction_rerouting)
                        null -> if (chosenRoute != null) stringResource(R.string.turn_instruction_follow_map) else null
                    }
                    instructionText?.let {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = it,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    // Google's wording, which names the street.
                    (uiState.instruction as? WalkInstruction.Turn)?.detail?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    // The walk goes on without a route, so say why there is none, or why a reroute hasn't replaced it.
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
                                text = uiState.stepCount?.let {
                                    val steps = NumberFormat.getIntegerInstance().format(it)
                                    if (uiState.stepsEstimated) stringResource(R.string.steps_estimated_format, steps) else steps
                                } ?: stringResource(R.string.walk_value_unknown),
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
                                text = uiState.minutesLeft?.let { stringResource(R.string.home_estimate, it) }
                                    ?: stringResource(R.string.walk_value_unknown),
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

private fun Maneuver.instructionRes(): Int = when (this) {
    Maneuver.STRAIGHT -> R.string.turn_instruction_straight
    Maneuver.LEFT -> R.string.turn_instruction_left
    Maneuver.RIGHT -> R.string.turn_instruction_right
    Maneuver.U_TURN -> R.string.turn_instruction_u_turn
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun ActiveWalkScreenPreview() {
    HushPathTheme {
        ActiveWalkContent(
            uiState = ActiveWalkUiState(
                instruction = WalkInstruction.Turn(Maneuver.LEFT, 40, "Turn left onto Wicklow St"),
                stepCount = 1240,
                minutesLeft = 6
            ),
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
