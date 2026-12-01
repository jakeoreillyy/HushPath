package ie.hushpath.app.ui.plan

import androidx.lifecycle.SavedStateHandle
import ie.hushpath.app.core.Place
import ie.hushpath.app.core.RouteComparison
import ie.hushpath.app.core.RoutePoint
import ie.hushpath.app.core.SampleRouteComparison
import ie.hushpath.app.core.SensoryOption
import ie.hushpath.app.data.db.SavedPlaceEntity
import ie.hushpath.app.data.location.LocationProvider
import ie.hushpath.app.data.location.Origin
import ie.hushpath.app.data.places.MockPlaceSearch
import ie.hushpath.app.data.places.ReverseGeocoder
import ie.hushpath.app.data.repository.HushPathRepository
import ie.hushpath.app.data.routing.RouteRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

// Answers every request with the same comparison; these tests are about saved places, not routes.
private class FixedRouteRepository : RouteRepository {
    override suspend fun compare(origin: RoutePoint, destination: RoutePoint, detour: Float, sensoryOptions: Set<SensoryOption>): RouteComparison =
        SampleRouteComparison
}

private class FakeHushPathRepository : HushPathRepository() {
    private val placesFlow = MutableStateFlow<List<SavedPlaceEntity>>(emptyList())
    private var nextId = 1L

    override fun getSavedPlaces(userId: String): Flow<List<SavedPlaceEntity>> =
        placesFlow.map { list -> list.filter { it.userId == userId } }

    override suspend fun insertSavedPlace(place: SavedPlaceEntity) {
        val id = if (place.placeId == 0L) nextId++ else place.placeId
        val newPlace = place.copy(placeId = id)
        placesFlow.update { current ->
            current.filterNot { it.placeId == id } + newPlace
        }
    }

    override suspend fun deleteSavedPlace(placeId: Long) {
        placesFlow.update { current -> current.filterNot { it.placeId == placeId } }
    }
}

private class DummyLocationProvider : LocationProvider {
    override suspend fun currentOrigin(): Origin = CompletableDeferred<Origin>().await()
}

private class DummyReverseGeocoder : ReverseGeocoder {
    override suspend fun nameAt(point: RoutePoint): String? = "Dublin"
}

@OptIn(ExperimentalCoroutinesApi::class)
class SavedPlacesTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun guestGetsNoSavedPlaces() {
        val repo = FakeHushPathRepository()

        val viewModel = PlanViewModel(
            savedStateHandle = SavedStateHandle(),
            locationProvider = DummyLocationProvider(),
            routeRepository = FixedRouteRepository(),
            placeSearch = MockPlaceSearch(),
            reverseGeocoder = DummyReverseGeocoder(),
            repository = repo,
            currentUserIdFlow = MutableStateFlow(null)
        )

        val state = viewModel.uiState.value
        assertTrue(state is PlanUiState.Success)
        val success = state as PlanUiState.Success
        assertTrue(success.savedPlaces.isEmpty())
    }

    @Test
    fun newAccountGetsNoSavedPlaces() {
        val repo = FakeHushPathRepository()

        val viewModel = PlanViewModel(
            savedStateHandle = SavedStateHandle(),
            locationProvider = DummyLocationProvider(),
            routeRepository = FixedRouteRepository(),
            placeSearch = MockPlaceSearch(),
            reverseGeocoder = DummyReverseGeocoder(),
            repository = repo,
            currentUserIdFlow = MutableStateFlow("user_new_123")
        )

        val state = viewModel.uiState.value
        assertTrue(state is PlanUiState.Success)
        val success = state as PlanUiState.Success
        assertTrue(success.savedPlaces.isEmpty())
    }

    @Test
    fun savedPlaceAppearsInListThenIsDeleted() {
        val repo = FakeHushPathRepository()
        val userIdFlow = MutableStateFlow<String?>("user_456")

        val viewModel = PlanViewModel(
            savedStateHandle = SavedStateHandle(),
            locationProvider = DummyLocationProvider(),
            routeRepository = FixedRouteRepository(),
            placeSearch = MockPlaceSearch(),
            reverseGeocoder = DummyReverseGeocoder(),
            repository = repo,
            currentUserIdFlow = userIdFlow
        )

        // 1. Initial state: empty
        var state = viewModel.uiState.value as PlanUiState.Success
        assertTrue(state.savedPlaces.isEmpty())

        // 2. Insert place
        viewModel.saveSavedPlace("Gym", Place("Gym", RoutePoint(53.34, -6.25)))

        state = viewModel.uiState.value as PlanUiState.Success
        assertEquals(1, state.savedPlaces.size)
        val saved = state.savedPlaces.first()
        assertEquals("Gym", saved.name)
        assertEquals(53.34, saved.point.lat, 0.001)

        // 3. Delete place
        viewModel.deleteSavedPlace(saved)

        state = viewModel.uiState.value as PlanUiState.Success
        assertTrue(state.savedPlaces.isEmpty())
    }
}
