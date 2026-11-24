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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.gms.maps.model.CameraPosition
import com.google.maps.android.compose.ComposeMapColorScheme
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.rememberCameraPositionState
import ie.hushpath.app.R
import ie.hushpath.app.data.api.ClientShareWalkRequest
import ie.hushpath.app.data.api.HushPathApiClient
import ie.hushpath.app.data.db.WalkHistoryEntity
import ie.hushpath.app.data.repository.HushPathRepository
import ie.hushpath.app.ui.plan.DublinCityCentre
import ie.hushpath.app.ui.plan.PlanViewModel
import ie.hushpath.app.ui.theme.HushPathTheme
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Date

private const val WALK_MAP_ZOOM = 15f

@Composable
fun ActiveWalkScreen(
    planViewModel: PlanViewModel? = null,
    activeWalkViewModel: ActiveWalkViewModel = viewModel(),
    onStopWalk: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uiState by activeWalkViewModel.uiState.collectAsState()
    val tripChoices by planViewModel?.choices?.collectAsState() ?: remember { mutableStateOf(null) }
    val tripDestination = tripChoices?.destination

    LaunchedEffect(tripDestination) {
        activeWalkViewModel.updateRouteInfo(tripDestination)
    }

    var showConfirmDialog by remember { mutableStateOf(false) }

    BackHandler { showConfirmDialog = true }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        val cameraPositionState = rememberCameraPositionState {
            position = CameraPosition.fromLatLngZoom(DublinCityCentre, WALK_MAP_ZOOM)
        }
        val density = LocalDensity.current
        var bottomPanelHeight by remember { mutableStateOf(0.dp) }
        GoogleMap(
            modifier = Modifier.fillMaxSize(),
            cameraPositionState = cameraPositionState,
            contentPadding = PaddingValues(bottom = bottomPanelHeight + 28.dp),
            uiSettings = MapUiSettings(zoomControlsEnabled = false),
            mapColorScheme = ComposeMapColorScheme.FOLLOW_SYSTEM
        )

        when (val state = uiState) {
            ActiveWalkUiState.Loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))

            is ActiveWalkUiState.Active -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .padding(20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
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
                                fontSize = 12.sp,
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
                                    fontSize = 12.sp,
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
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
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
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = NumberFormat.getIntegerInstance().format(state.stepCount),
                                    fontSize = 22.sp,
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
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.home_estimate, state.minutesLeft),
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    var isShared by remember { mutableStateOf(false) }

                    if (isShared) {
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
                    } else {
                        OutlinedButton(
                            onClick = {
                                isShared = true
                                scope.launch {
                                    HushPathApiClient.instance.shareWalk(
                                        ClientShareWalkRequest(
                                            destination = tripDestination ?: "Dublin City Centre",
                                            distanceKm = 1.2f,
                                            durationMinutes = 15,
                                            sensoryTags = "Avoid Steps, Lit Streets"
                                        )
                                    )
                                }
                            },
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
                            onClick = { activeWalkViewModel.triggerReroute() },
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
                                fontSize = 16.sp,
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
                                fontSize = 16.sp,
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
                        scope.launch {
                            HushPathRepository.getInstance(context).insertWalk(
                                WalkHistoryEntity(
                                    userId = "local_user",
                                    startLocation = "Current Location",
                                    destination = tripDestination ?: "Dublin City Centre",
                                    distanceKm = 1.2f,
                                    durationMinutes = 15,
                                    sensoryTags = "Avoid Steps, Lit Streets",
                                    timestamp = System.currentTimeMillis()
                                )
                            )
                        }
                        onStopWalk()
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

@Composable
private fun formatTime(epochMillis: Long): String =
    DateFormat.getTimeFormat(LocalContext.current).format(Date(epochMillis))

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun ActiveWalkScreenPreview() {
    HushPathTheme {
        ActiveWalkScreen()
    }
}
