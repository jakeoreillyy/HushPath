package ie.hushpath.app.ui.home

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.ComposeMapColorScheme
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import ie.hushpath.app.R
import ie.hushpath.app.core.DEFAULT_DETOUR
import ie.hushpath.app.core.DublinCityCentre
import ie.hushpath.app.core.Place
import ie.hushpath.app.core.RouteComparison
import ie.hushpath.app.core.RoutePoint
import ie.hushpath.app.core.SavedPlace
import ie.hushpath.app.core.SensoryOption
import ie.hushpath.app.data.location.FallbackReason
import ie.hushpath.app.data.location.Origin
import ie.hushpath.app.data.places.PlaceSuggestion
import ie.hushpath.app.ui.map.toLatLng
import ie.hushpath.app.ui.map.toRoutePoint
import ie.hushpath.app.ui.plan.PlaceSearchUiState
import ie.hushpath.app.ui.plan.PlanUiState
import ie.hushpath.app.ui.plan.PlanViewModel
import ie.hushpath.app.ui.plan.RouteCompareUiState
import ie.hushpath.app.ui.plan.RouteEstimate
import ie.hushpath.app.ui.plan.SampleEstimate
import ie.hushpath.app.ui.plan.SearchTarget
import ie.hushpath.app.ui.plan.SuggestionsUiState
import ie.hushpath.app.ui.plan.TripChoices
import ie.hushpath.app.ui.routecompare.MinRouteFitHeight
import ie.hushpath.app.ui.routecompare.RouteFitPadding
import ie.hushpath.app.ui.routecompare.RouteLines
import ie.hushpath.app.ui.routecompare.RouteStatus
import ie.hushpath.app.ui.routecompare.routeBounds
import ie.hushpath.app.ui.theme.HushPathTheme
import kotlinx.coroutines.launch

private const val CITY_ZOOM = 14f

// The slider goes from the shortest route (1x) to twice its length (2x) in steps of 0.1.
private const val MIN_DETOUR = 1f
private const val MAX_DETOUR = 2f
private const val DETOUR_STEPS = 9

// The menu takes two thirds of the screen's width, so the map still shows beside it.
private const val MenuWidthFraction = 2f / 3f

// The menu button (48dp) and the space around it, which the menu leaves clear at its top.
private val MenuButtonRowHeight = 64.dp

@Composable
fun HomeScreen(
    viewModel: PlanViewModel,
    onFindQuietRoute: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToFriends: () -> Unit,
    onNavigateToFeed: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val choices by viewModel.choices.collectAsStateWithLifecycle()
    val origin by viewModel.origin.collectAsStateWithLifecycle()
    val routeState by viewModel.compareState.collectAsStateWithLifecycle()
    val search by viewModel.search.collectAsStateWithLifecycle()

    val locationAccess = rememberLocationAccess(origin = origin, onLookUp = viewModel::refreshOrigin)

    HomeContent(
        uiState = uiState,
        choices = choices,
        origin = origin,
        locationAccess = locationAccess,
        routeState = routeState,
        onRetryRoute = viewModel::retryCompare,
        search = search,
        onSearchPlaces = viewModel::searchPlaces,
        onPickSuggestion = viewModel::pickSuggestion,
        onRetrySearch = viewModel::retrySearch,
        onClearSearch = viewModel::clearSearch,
        onChooseDestination = viewModel::chooseDestination,
        onClearDestination = viewModel::clearDestination,
        onChooseStart = viewModel::chooseStart,
        onClearStart = viewModel::clearStart,
        onChooseDestinationAt = viewModel::chooseDestinationAt,
        onChooseStartAt = viewModel::chooseStartAt,
        onDetourChange = viewModel::setDetour,
        onSensoryOptionChange = viewModel::setSensoryOption,
        onFindQuietRoute = onFindQuietRoute,
        onNavigateToHistory = onNavigateToHistory,
        onNavigateToSettings = onNavigateToSettings,
        onNavigateToFriends = onNavigateToFriends,
        onNavigateToFeed = onNavigateToFeed
    )
}

@Composable
private fun HomeContent(
    uiState: PlanUiState,
    choices: TripChoices,
    onChooseDestination: (Place) -> Unit,
    onClearDestination: () -> Unit,
    onChooseStart: (Place) -> Unit,
    onClearStart: () -> Unit,
    onChooseDestinationAt: (RoutePoint, String) -> Unit,
    onChooseStartAt: (RoutePoint, String) -> Unit,
    onDetourChange: (Float) -> Unit,
    onSensoryOptionChange: (SensoryOption, Boolean) -> Unit,
    onFindQuietRoute: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToFriends: () -> Unit,
    onNavigateToFeed: () -> Unit,
    origin: Origin? = null,
    locationAccess: LocationAccess = LocationAccess.On,
    routeState: RouteCompareUiState = RouteCompareUiState.Empty,
    onRetryRoute: () -> Unit,
    search: PlaceSearchUiState = PlaceSearchUiState(),
    onSearchPlaces: (SearchTarget, String) -> Unit,
    onPickSuggestion: (SearchTarget, PlaceSuggestion) -> Unit,
    onRetrySearch: () -> Unit,
    onClearSearch: () -> Unit
) {
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val resources = LocalResources.current
    var panelHeight by remember { mutableStateOf(0.dp) }
    var menuButtonHeight by remember { mutableStateOf(0.dp) }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    // True from the moment the menu is told to open until it has finished closing, so the button flips at once.
    val menuOpen = drawerState.targetValue == DrawerValue.Open
    // Where the menu and its button keep clear of the status bar, the navigation bar and any cut-out.
    val menuInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)

    var query by rememberSaveable { mutableStateOf("") }
    var startQuery by rememberSaveable { mutableStateOf("") }

    val success = uiState as? PlanUiState.Success

    // True while the panel asks where the walk starts, so the next map tap or saved place is the start.
    var choosingStart by rememberSaveable { mutableStateOf(false) }
    // True once a suggestion is picked for the start, which is only chosen when its location is found.
    var pickingStart by rememberSaveable { mutableStateOf(false) }

    fun closeStartPicker() {
        focusManager.clearFocus()
        choosingStart = false
        pickingStart = false
        startQuery = ""
        onClearSearch()
    }

    // The search is cleared once the picked start is found, even if it was already the start, so the picker closes then.
    LaunchedEffect(search) {
        if (pickingStart && search.target == null) closeStartPicker()
    }

    fun openMenu() {
        focusManager.clearFocus()
        scope.launch { drawerState.open() }
    }

    fun closeMenu() {
        scope.launch { drawerState.close() }
    }

    // Closes the menu as the user leaves, so it isn't still open when they come back.
    fun goTo(destination: () -> Unit) {
        closeMenu()
        destination()
    }

    BackHandler(enabled = choices.destination != null, onBack = onClearDestination)
    // Registered after, so back closes the start picker before it clears the destination.
    BackHandler(enabled = choosingStart, onBack = ::closeStartPicker)
    // Registered last, so back closes the menu before anything behind it.
    BackHandler(enabled = menuOpen, onBack = ::closeMenu)

    Box(modifier = Modifier.fillMaxSize()) {
        ModalNavigationDrawer(
            drawerContent = {
                HomeMenu(
                    insets = menuInsets,
                    onNavigateToFriends = { goTo(onNavigateToFriends) },
                    onNavigateToFeed = { goTo(onNavigateToFeed) },
                    onNavigateToHistory = { goTo(onNavigateToHistory) },
                    onNavigateToSettings = { goTo(onNavigateToSettings) }
                )
            },
            drawerState = drawerState,
            // Swiping to open would fight the map's own panning, so only the button opens the menu.
            // Once it is open, swiping it shut is fine.
            gesturesEnabled = drawerState.isOpen
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                HomeMap(
                    topPadding = menuButtonHeight,
                    bottomPadding = panelHeight,
                    origin = origin,
                    start = choices.start?.point,
                    destination = choices.destination?.point,
                    route = success?.route,
                    // A tap sets the start while the picker asks for one, otherwise the destination while none is set.
                    onPlaceClick = { point, name ->
                        // A labelled place has its name, a bare spot is named by its address once that is found.
                        val fallbackName = resources.getString(R.string.home_selected_location)
                        if (choosingStart) {
                            if (name != null) onChooseStart(Place(name, point)) else onChooseStartAt(point, fallbackName)
                            closeStartPicker()
                        } else if (choices.destination == null) {
                            focusManager.clearFocus()
                            onClearSearch()
                            if (name != null) {
                                onChooseDestination(Place(name, point))
                            } else {
                                onChooseDestinationAt(point, fallbackName)
                            }
                        }
                    }
                )

                HomePanel(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        // Leaves the menu button clear when the panel grows tall, such as in landscape.
                        .padding(top = menuButtonHeight)
                        .onSizeChanged { panelHeight = with(density) { it.height.toDp() } }
                ) {
                    val destination = choices.destination
                    val originHint = origin?.fallbackReason?.hint()
                    if (choosingStart) {
                        StartPickerSection(
                            query = startQuery,
                            onQueryChange = {
                                startQuery = it
                                onSearchPlaces(SearchTarget.START, it)
                            },
                            locationAccess = locationAccess,
                            suggestions = search.suggestionsFor(SearchTarget.START),
                            onPickSuggestion = {
                                focusManager.clearFocus()
                                pickingStart = true
                                onPickSuggestion(SearchTarget.START, it)
                            },
                            onRetrySearch = onRetrySearch,
                            savedPlaces = success?.savedPlaces.orEmpty(),
                            onSavedPlaceClick = { place ->
                                onChooseStart(Place(place.name, place.point))
                                closeStartPicker()
                            },
                            onUseCurrentLocation = {
                                onClearStart()
                                closeStartPicker()
                            },
                            onCancel = ::closeStartPicker
                        )
                    } else if (destination == null) {
                        SearchSection(
                            query = query,
                            onQueryChange = {
                                query = it
                                onSearchPlaces(SearchTarget.DESTINATION, it)
                            },
                            locationAccess = locationAccess,
                            suggestions = search.suggestionsFor(SearchTarget.DESTINATION),
                            onPickSuggestion = {
                                focusManager.clearFocus()
                                onPickSuggestion(SearchTarget.DESTINATION, it)
                            },
                            onRetrySearch = onRetrySearch,
                            savedPlaces = success?.savedPlaces.orEmpty(),
                            isLoading = uiState is PlanUiState.Loading,
                            start = choices.start,
                            originHint = originHint,
                            onStartClick = { choosingStart = true },
                            onClearStart = onClearStart,
                            onSearch = {
                                if (query.isNotBlank()) {
                                    focusManager.clearFocus()
                                    onClearSearch()
                                    // A typed name has no location.
                                    onChooseDestination(Place(name = query.trim(), point = null))
                                }
                            },
                            onSavedPlaceClick = { place ->
                                focusManager.clearFocus()
                                onClearSearch()
                                onChooseDestination(Place(place.name, place.point))
                            }
                        )
                    } else {
                        RouteOptionsSection(
                            destination = destination.name,
                            onClearDestination = onClearDestination,
                            start = choices.start,
                            originHint = originHint,
                            onStartClick = { choosingStart = true },
                            onClearStart = onClearStart,
                            estimate = success?.estimate,
                            routeState = routeState,
                            onRetryRoute = onRetryRoute,
                            canFindRoute = destination.point != null,
                            detour = choices.detour,
                            onDetourChange = onDetourChange,
                            selectedOptions = choices.sensoryOptions,
                            onOptionChange = onSensoryOptionChange,
                            onFindQuietRoute = onFindQuietRoute
                        )
                    }
                }
            }
        }

        // After the menu, so it stays on top of it and becomes the menu's close button.
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                // Measured before the inset padding, so the height includes the status bar.
                .onSizeChanged { menuButtonHeight = with(density) { it.height.toDp() } }
                .windowInsetsPadding(menuInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Start))
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            MenuButton(open = menuOpen, onClick = { if (menuOpen) closeMenu() else openMenu() })
        }
    }
}

@StringRes
private fun FallbackReason.hint() = when (this) {
    FallbackReason.PERMISSION_DENIED -> R.string.home_origin_permission_denied
    FallbackReason.LOCATION_OFF -> R.string.home_origin_location_off
    FallbackReason.UNAVAILABLE -> R.string.home_origin_unavailable
}

// The hamburger, which becomes a cross while the menu is open. It floats over the map, and over the menu
// once that has opened, so the same button closes it.
@Composable
private fun MenuButton(open: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(if (open) R.string.home_menu_close else R.string.home_menu_open)
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.background,
        shadowElevation = 4.dp
    ) {
        IconButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = label }) {
            Crossfade(targetState = open, label = "menu icon") { isOpen ->
                Icon(
                    painter = painterResource(if (isOpen) R.drawable.ic_close else R.drawable.ic_menu),
                    contentDescription = null
                )
            }
        }
    }
}

// Where the other screens are reached from Home. It slides in over the left of the map, which dims behind it.
@Composable
private fun HomeMenu(
    insets: WindowInsets,
    onNavigateToFriends: () -> Unit,
    onNavigateToFeed: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    ModalDrawerSheet(
        // Capped before the fraction is taken, so it is no wider than a standard menu on a landscape or
        // tablet screen. The sheet's own cap can't do this, as it comes after and can't shrink a set width.
        modifier = Modifier
            .widthIn(max = DrawerDefaults.MaximumDrawerWidth / MenuWidthFraction)
            .fillMaxWidth(MenuWidthFraction),
        windowInsets = insets.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)
    ) {
        // Room for the menu button, which stays on top of the menu as its close button.
        Spacer(modifier = Modifier.height(MenuButtonRowHeight))
        // Scrolls, so every item can be reached in landscape or with large text.
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            HomeMenuItem(label = R.string.friends_title, onClick = onNavigateToFriends)
            HomeMenuItem(label = R.string.feed_title, onClick = onNavigateToFeed)
            HomeMenuItem(label = R.string.walk_history_title, onClick = onNavigateToHistory)
            HomeMenuItem(label = R.string.settings_title, onClick = onNavigateToSettings)
        }
    }
}

@Composable
private fun HomeMenuItem(@StringRes label: Int, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(stringResource(label)) },
        selected = false,
        onClick = onClick,
        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
    )
}

@Composable
private fun HomeMap(
    topPadding: Dp,
    bottomPadding: Dp,
    origin: Origin?,
    start: RoutePoint?,
    destination: RoutePoint?,
    route: RouteComparison?,
    // [name] is null for a bare spot on the map, which has none.
    onPlaceClick: (point: RoutePoint, name: String?) -> Unit
) {
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(DublinCityCentre.toLatLng(), CITY_ZOOM)
    }
    val density = LocalDensity.current
    // Null unless there is a real fix, which also means the permission was granted (the blue dot needs it).
    val myLocation = origin?.takeIf { it.fallbackReason == null }?.point
    // The blue dot only needs the permission, so it shows as soon as that is granted, before the fix arrives.
    val permissionGranted = origin != null && origin.fallbackReason != FallbackReason.PERMISSION_DENIED
    // Saved with the camera, so the map centres on the user once, not after every lookup or return to Home.
    var centredOnUser by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(myLocation != null) {
        if (myLocation != null && !centredOnUser) {
            centredOnUser = true
            cameraPositionState.animate(CameraUpdateFactory.newLatLngZoom(myLocation.toLatLng(), CITY_ZOOM))
        }
    }

    // Show each new route whole, clear of the chips and the panel. The camera can't be fitted before the map
    // has been laid out, nor into the gap left when the panel covers most of the map (a small screen, landscape
    // or large text). What was fitted is saved, so returning to Home leaves the camera where the user put it.
    var mapLoaded by remember { mutableStateOf(false) }
    var mapHeight by remember { mutableStateOf(0.dp) }
    var fittedBounds by rememberSaveable { mutableStateOf<LatLngBounds?>(null) }
    val bounds = remember(route) { route?.let { routeBounds(it.quiet, it.shortest) } }
    val hasRoom = mapHeight - topPadding - bottomPadding >= RouteFitPadding * 2 + MinRouteFitHeight
    LaunchedEffect(bounds, mapLoaded, hasRoom) {
        if (bounds == null) {
            // Gone, so the same route found again is fitted again.
            fittedBounds = null
        } else if (mapLoaded && hasRoom && bounds != fittedBounds) {
            fittedBounds = bounds
            val padding = with(density) { RouteFitPadding.roundToPx() }
            cameraPositionState.animate(CameraUpdateFactory.newLatLngBounds(bounds, padding))
        }
    }

    GoogleMap(
        properties = MapProperties(isMyLocationEnabled = permissionGranted),
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { mapHeight = with(density) { it.height.toDp() } }
            .background(MaterialTheme.colorScheme.surfaceVariant),
        cameraPositionState = cameraPositionState,
        contentDescription = stringResource(R.string.map_content_description),
        // Keeps the Google logo and map buttons clear of the menu button, the status bar and the panel.
        contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
        mapColorScheme = ComposeMapColorScheme.FOLLOW_SYSTEM,
        onMapLoaded = { mapLoaded = true },
        onMapClick = { onPlaceClick(it.toRoutePoint(), null) },
        // Labelled places don't send map clicks, so without this tapping a café or shop does nothing.
        onPOIClick = { onPlaceClick(it.latLng.toRoutePoint(), it.name) }
    ) {
        route?.let { RouteLines(quiet = it.quiet, shortest = it.shortest) }
        // Green, so the start reads differently from the destination's red pin.
        start?.let {
            Marker(
                state = rememberUpdatedMarkerState(position = it.toLatLng()),
                icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN)
            )
        }
        destination?.let { Marker(state = rememberUpdatedMarkerState(position = it.toLatLng())) }
    }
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

// What address search found for one box, or nothing if the search is for the other box.
private fun PlaceSearchUiState.suggestionsFor(target: SearchTarget) =
    if (this.target == target) suggestions else SuggestionsUiState.Idle

@Composable
private fun SearchSection(
    query: String,
    onQueryChange: (String) -> Unit,
    savedPlaces: List<SavedPlace>,
    isLoading: Boolean,
    onSearch: () -> Unit,
    onSavedPlaceClick: (SavedPlace) -> Unit,
    modifier: Modifier = Modifier,
    locationAccess: LocationAccess = LocationAccess.On,
    suggestions: SuggestionsUiState = SuggestionsUiState.Idle,
    onPickSuggestion: (PlaceSuggestion) -> Unit,
    onRetrySearch: () -> Unit,
    start: Place? = null,
    @StringRes originHint: Int? = null,
    onStartClick: () -> Unit,
    onClearStart: () -> Unit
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

        if (!locationAccess.isOn) TurnOnLocationButton(onClick = locationAccess.turnOn)

        Spacer(modifier = Modifier.height(4.dp))

        StartRow(start = start, originHint = originHint, onClick = onStartClick, onClear = onClearStart)

        if (suggestions != SuggestionsUiState.Idle) {
            // Takes the saved places' place while the user is looking for something else.
            PlaceSuggestions(state = suggestions, onPick = onPickSuggestion, onRetry = onRetrySearch)
        } else if (isLoading) {
            Spacer(modifier = Modifier.height(12.dp))
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
        } else if (savedPlaces.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            SavedPlaceChips(savedPlaces = savedPlaces, onSavedPlaceClick = onSavedPlaceClick)
        }
    }
}

// Where the walk starts: the user's location, or a place they chose. Tapping it opens the start picker.
@Composable
private fun StartRow(
    start: Place?,
    @StringRes originHint: Int?,
    onClick: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick),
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
            text = if (start != null) {
                stringResource(R.string.home_start_from, start.name)
            } else {
                stringResource(originHint ?: R.string.home_from_current_location)
            },
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (start != null) {
            IconButton(onClick = onClear) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.home_start_use_current),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun StartPickerSection(
    query: String,
    onQueryChange: (String) -> Unit,
    locationAccess: LocationAccess,
    suggestions: SuggestionsUiState,
    onPickSuggestion: (PlaceSuggestion) -> Unit,
    onRetrySearch: () -> Unit,
    savedPlaces: List<SavedPlace>,
    onSavedPlaceClick: (SavedPlace) -> Unit,
    onUseCurrentLocation: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.home_start_prompt),
            style = MaterialTheme.typography.titleLarge
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.home_start_tap_map),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(stringResource(R.string.home_start_search_placeholder)) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp)
        )

        if (!locationAccess.isOn) TurnOnLocationButton(onClick = locationAccess.turnOn)

        if (suggestions != SuggestionsUiState.Idle) {
            PlaceSuggestions(state = suggestions, onPick = onPickSuggestion, onRetry = onRetrySearch)
        } else if (savedPlaces.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            SavedPlaceChips(savedPlaces = savedPlaces, onSavedPlaceClick = onSavedPlaceClick)
        }

        Spacer(modifier = Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onUseCurrentLocation) {
                Text(stringResource(R.string.home_start_use_current))
            }
            TextButton(onClick = onCancel) {
                Text(stringResource(R.string.home_start_cancel))
            }
        }
    }
}

// Optional: search works without location (biased to Dublin), but routes then start from the city centre.
@Composable
private fun TurnOnLocationButton(onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.padding(top = 8.dp)) {
        Icon(
            painter = painterResource(R.drawable.ic_my_location),
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.IconSize)
        )
        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
        Text(stringResource(R.string.home_turn_on_location))
    }
}

@Composable
private fun SavedPlaceChips(
    savedPlaces: List<SavedPlace>,
    onSavedPlaceClick: (SavedPlace) -> Unit
) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        savedPlaces.forEach { place ->
            AssistChip(
                onClick = { onSavedPlaceClick(place) },
                label = { Text(place.name) },
                leadingIcon = {
                    Icon(
                        painter = painterResource(place.iconResId),
                        contentDescription = null,
                        modifier = Modifier.size(AssistChipDefaults.IconSize)
                    )
                }
            )
        }
    }
}

@Composable
private fun RouteOptionsSection(
    destination: String,
    onClearDestination: () -> Unit,
    estimate: RouteEstimate?,
    detour: Float,
    onDetourChange: (Float) -> Unit,
    selectedOptions: Set<SensoryOption>,
    onOptionChange: (SensoryOption, Boolean) -> Unit,
    onFindQuietRoute: () -> Unit,
    modifier: Modifier = Modifier,
    canFindRoute: Boolean = true,
    routeState: RouteCompareUiState = RouteCompareUiState.Empty,
    onRetryRoute: () -> Unit,
    start: Place? = null,
    @StringRes originHint: Int? = null,
    onStartClick: () -> Unit,
    onClearStart: () -> Unit
) {
    Column(modifier = modifier) {
        StartRow(start = start, originHint = originHint, onClick = onStartClick, onClear = onClearStart)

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

        if (estimate != null) {
            Spacer(modifier = Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.home_estimate, estimate.minutes),
                    modifier = Modifier.alignByBaseline(),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = if (estimate.isSameRoute) {
                        stringResource(R.string.home_estimate_same_route, estimate.distanceKm)
                    } else {
                        stringResource(R.string.home_estimate_detail, estimate.distanceKm, estimate.extraMinutes)
                    },
                    modifier = Modifier
                        .alignByBaseline()
                        .weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else if (canFindRoute) {
            // No estimate: the route is loading, none exists, or loading it failed.
            Spacer(modifier = Modifier.height(12.dp))
            RouteStatus(routeState, onRetry = onRetryRoute)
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

        if (!canFindRoute) {
            // A typed name has no location, so there is nothing to route to.
            Text(
                text = stringResource(R.string.home_pick_a_place),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        Button(
            onClick = onFindQuietRoute,
            enabled = canFindRoute,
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
                style = MaterialTheme.typography.bodyLarge,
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

private val SampleSavedPlaces = listOf(
    SavedPlace(1, "Home", point = RoutePoint(53.3331, -6.2489), iconResName = "ic_home"),
    SavedPlace(2, "Work", point = RoutePoint(53.3438, -6.2546), iconResName = "ic_work")
)

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun HomeScreenPreview() {
    HushPathTheme {
        HomeContent(
            uiState = PlanUiState.Success(savedPlaces = SampleSavedPlaces, estimate = SampleEstimate),
            choices = TripChoices(),
            onChooseDestination = {},
            onClearDestination = {},
            onChooseStart = {},
            onClearStart = {},
            onChooseDestinationAt = { _, _ -> },
            onChooseStartAt = { _, _ -> },
            onDetourChange = {},
            onSensoryOptionChange = { _, _ -> },
            onRetryRoute = {},
            onSearchPlaces = { _, _ -> },
            onPickSuggestion = { _, _ -> },
            onRetrySearch = {},
            onClearSearch = {},
            onFindQuietRoute = {},
            onNavigateToHistory = {},
            onNavigateToSettings = {},
            onNavigateToFriends = {},
            onNavigateToFeed = {}
        )
    }
}

@Preview(name = "Menu - Light", showBackground = true)
@Preview(name = "Menu - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun HomeMenuPreview() {
    HushPathTheme {
        HomeMenu(
            insets = WindowInsets(0, 0, 0, 0),
            onNavigateToFriends = {},
            onNavigateToFeed = {},
            onNavigateToHistory = {},
            onNavigateToSettings = {}
        )
    }
}

@Preview(name = "Search section - Light", showBackground = true)
@Preview(name = "Search section - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SearchSectionPreview() {
    HushPathTheme {
        HomePanel {
            SearchSection(
                query = "",
                onQueryChange = {},
                savedPlaces = SampleSavedPlaces,
                isLoading = false,
                onSearch = {},
                onSavedPlaceClick = {},
                onPickSuggestion = {},
                onRetrySearch = {},
                onStartClick = {},
                onClearStart = {}
            )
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
                onFindQuietRoute = {},
                onRetryRoute = {},
                onStartClick = {},
                onClearStart = {}
            )
        }
    }
}
