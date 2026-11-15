package ie.hushpath.app.ui

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.ComposeMapColorScheme
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.rememberCameraPositionState
import ie.hushpath.app.R
import ie.hushpath.app.ui.theme.HushPathTheme

private val DublinCityCentre = LatLng(53.3498, -6.2603)
private const val CITY_ZOOM = 14f

private enum class SavedPlace(@param:StringRes val label: Int, @param:DrawableRes val icon: Int) {
    HOME(R.string.saved_place_home, R.drawable.ic_home),
    WORK(R.string.saved_place_work, R.drawable.ic_work),
    CAFE(R.string.saved_place_cafe, R.drawable.ic_local_cafe)
}

private enum class SensoryOption(@param:StringRes val label: Int) {
    AVOID_STEPS(R.string.sensory_avoid_steps),
    LIT_STREETS(R.string.sensory_lit_streets),
    PREFER_PARKS(R.string.sensory_prefer_parks),
    AVOID_BUSY(R.string.sensory_avoid_busy)
}

// The slider goes from the shortest route (1x) to twice its length (2x) in steps of 0.1.
private const val MIN_DETOUR = 1f
private const val MAX_DETOUR = 2f
private const val DETOUR_STEPS = 9
private const val DEFAULT_DETOUR = 1.5f

private data class RouteEstimate(val minutes: Int, val distanceKm: Float, val extraMinutes: Int)

private val SampleEstimate = RouteEstimate(minutes = 14, distanceKm = 1.1f, extraMinutes = 3)

@Composable
fun HomeScreen(onFindQuietRoute: () -> Unit) {
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val resources = LocalResources.current
    var panelHeight by remember { mutableStateOf(0.dp) }

    var query by rememberSaveable { mutableStateOf("") }
    var destination by rememberSaveable { mutableStateOf<String?>(null) }
    var detour by rememberSaveable { mutableFloatStateOf(DEFAULT_DETOUR) }
    var selectedOptions by rememberSaveable { mutableStateOf(emptySet<SensoryOption>()) }

    BackHandler(enabled = destination != null) { destination = null }

    Box(modifier = Modifier.fillMaxSize()) {
        HomeMap(bottomPadding = panelHeight)

        HomePanel(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .onSizeChanged { panelHeight = with(density) { it.height.toDp() } }
        ) {
            val chosenDestination = destination
            if (chosenDestination == null) {
                SearchSection(
                    query = query,
                    onQueryChange = { query = it },
                    onSearch = {
                        if (query.isNotBlank()) {
                            focusManager.clearFocus()
                            destination = query.trim()
                        }
                    },
                    onSavedPlaceClick = { place ->
                        focusManager.clearFocus()
                        destination = resources.getString(place.label)
                    }
                )
            } else {
                RouteOptionsSection(
                    destination = chosenDestination,
                    onClearDestination = { destination = null },
                    estimate = SampleEstimate,
                    detour = detour,
                    onDetourChange = { detour = it },
                    selectedOptions = selectedOptions,
                    onOptionChange = { option, checked ->
                        selectedOptions = if (checked) selectedOptions + option else selectedOptions - option
                    },
                    onFindQuietRoute = onFindQuietRoute
                )
            }
        }
    }
}

@Composable
private fun HomeMap(bottomPadding: Dp) {
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(DublinCityCentre, CITY_ZOOM)
    }

    GoogleMap(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant),
        cameraPositionState = cameraPositionState,
        contentDescription = stringResource(R.string.map_content_description),
        // Keeps the Google logo and map buttons clear of the status bar and the panel.
        contentPadding = PaddingValues(
            top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
            bottom = bottomPadding
        ),
        mapColorScheme = ComposeMapColorScheme.FOLLOW_SYSTEM
    )
}

@Composable
private fun HomePanel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = MaterialTheme.colorScheme.background,
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp)
                .animateContentSize(),
            content = content
        )
    }
}

@Composable
private fun SearchSection(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onSavedPlaceClick: (SavedPlace) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.home_where_to),
            style = MaterialTheme.typography.titleLarge
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(stringResource(R.string.home_search_placeholder)) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() })
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_my_location),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = stringResource(R.string.home_from_current_location),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SavedPlace.entries.forEach { place ->
                AssistChip(
                    onClick = { onSavedPlaceClick(place) },
                    label = { Text(stringResource(place.label)) },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(place.icon),
                            contentDescription = null,
                            modifier = Modifier.size(AssistChipDefaults.IconSize)
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun RouteOptionsSection(
    destination: String,
    onClearDestination: () -> Unit,
    estimate: RouteEstimate,
    detour: Float,
    onDetourChange: (Float) -> Unit,
    selectedOptions: Set<SensoryOption>,
    onOptionChange: (SensoryOption, Boolean) -> Unit,
    onFindQuietRoute: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_location_on),
                contentDescription = null,
                modifier = Modifier.padding(horizontal = 12.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = destination,
                modifier = Modifier.weight(1f),
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                style = MaterialTheme.typography.bodyLarge
            )
            IconButton(onClick = onClearDestination) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.home_clear_destination),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.home_estimate, estimate.minutes),
                modifier = Modifier.alignByBaseline(),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = stringResource(
                    R.string.home_estimate_detail,
                    estimate.distanceKm,
                    estimate.extraMinutes
                ),
                modifier = Modifier
                    .alignByBaseline()
                    .weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                DetourSlider(detour = detour, onDetourChange = onDetourChange)

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                Text(
                    text = stringResource(R.string.home_sensory_profile),
                    style = MaterialTheme.typography.titleSmall
                )

                SensoryOption.entries.chunked(2).forEach { rowOptions ->
                    Row {
                        rowOptions.forEach { option ->
                            SensoryOptionRow(
                                label = stringResource(option.label),
                                checked = option in selectedOptions,
                                onCheckedChange = { checked -> onOptionChange(option, checked) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = onFindQuietRoute,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_directions_walk),
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.IconSize)
            )
            Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
            Text(
                text = stringResource(R.string.home_find_quiet_route),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun DetourSlider(detour: Float, onDetourChange: (Float) -> Unit) {
    val extraTimeLabel = stringResource(R.string.home_extra_time)
    val detourLabel = stringResource(R.string.home_detour_value, detour)

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = extraTimeLabel,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall
        )
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Text(
                text = detourLabel,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelMedium
            )
        }
    }

    Slider(
        value = detour,
        onValueChange = onDetourChange,
        modifier = Modifier.semantics {
            contentDescription = extraTimeLabel
            stateDescription = detourLabel
        },
        valueRange = MIN_DETOUR..MAX_DETOUR,
        steps = DETOUR_STEPS,
        colors = SliderDefaults.colors(
            inactiveTrackColor = MaterialTheme.colorScheme.outline,
            inactiveTickColor = MaterialTheme.colorScheme.surface
        )
    )

    Row {
        Text(
            text = stringResource(R.string.home_detour_shortest),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = stringResource(R.string.home_detour_max, MAX_DETOUR),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SensoryOptionRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun HomeScreenPreview() {
    HushPathTheme {
        HomeScreen(onFindQuietRoute = {})
    }
}

@Preview(name = "Search section - Light", showBackground = true)
@Preview(name = "Search section - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SearchSectionPreview() {
    HushPathTheme {
        HomePanel {
            SearchSection(query = "", onQueryChange = {}, onSearch = {}, onSavedPlaceClick = {})
        }
    }
}

@Preview(name = "Route options - Light", showBackground = true)
@Preview(name = "Route options - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun RouteOptionsSectionPreview() {
    var detour by remember { mutableFloatStateOf(DEFAULT_DETOUR) }
    var selectedOptions by remember { mutableStateOf(emptySet<SensoryOption>()) }

    HushPathTheme {
        HomePanel {
            RouteOptionsSection(
                destination = "Trinity College",
                onClearDestination = {},
                estimate = SampleEstimate,
                detour = detour,
                onDetourChange = { detour = it },
                selectedOptions = selectedOptions,
                onOptionChange = { option, checked ->
                    selectedOptions = if (checked) selectedOptions + option else selectedOptions - option
                },
                onFindQuietRoute = {}
            )
        }
    }
}
