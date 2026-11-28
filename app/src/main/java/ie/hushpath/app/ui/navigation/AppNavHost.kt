package ie.hushpath.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import ie.hushpath.app.data.location.AndroidLocationProvider
import ie.hushpath.app.data.places.AndroidReverseGeocoder
import ie.hushpath.app.data.places.sharedPlaceSearch
import ie.hushpath.app.data.repository.HushPathRepository
import ie.hushpath.app.data.routing.sharedRouteRepository
import ie.hushpath.app.ui.auth.CreateAccountScreen
import ie.hushpath.app.ui.auth.LoginScreen
import ie.hushpath.app.ui.feed.FeedScreen
import ie.hushpath.app.ui.friends.FriendsScreen
import ie.hushpath.app.ui.history.HistoryScreen
import ie.hushpath.app.ui.history.HistoryViewModel
import ie.hushpath.app.ui.home.HomeScreen
import ie.hushpath.app.ui.plan.PlanViewModel
import ie.hushpath.app.ui.routecompare.RouteCompareScreen
import ie.hushpath.app.ui.settings.SettingsScreen
import ie.hushpath.app.ui.settings.SettingsViewModel
import ie.hushpath.app.ui.walk.ActiveWalkScreen

object Routes {
    const val LOGIN = "login"
    const val CREATE_ACCOUNT = "create_account"
    const val HOME = "home"
    const val ROUTE_COMPARE = "route_compare"
    const val ACTIVE_WALK = "active_walk"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
    const val FRIENDS = "friends"
    const val FEED = "feed"
}

@Composable
fun AppNavHost() {
    val navController = rememberNavController()
    val context = LocalContext.current
    val repository = remember { HushPathRepository.getInstance(context) }
    val planViewModel: PlanViewModel = viewModel {
        PlanViewModel(
            createSavedStateHandle(),
            AndroidLocationProvider(context),
            sharedRouteRepository(context),
            sharedPlaceSearch(context),
            AndroidReverseGeocoder(context)
        )
    }

    NavHost(navController = navController, startDestination = Routes.LOGIN) {
        composable(Routes.LOGIN) {
            LoginScreen(
                onLogin = { navController.navigateToHome() },
                onContinueAsGuest = { navController.navigateToHome() },
                onNavigateToCreateAccount = { navController.navigate(Routes.CREATE_ACCOUNT) }
            )
        }
        composable(Routes.CREATE_ACCOUNT) {
            CreateAccountScreen(
                onCreateAccount = { navController.popBackStack() },
                onNavigateToLogin = { navController.popBackStack() },
                onContinueAsGuest = { navController.navigateToHome() }
            )
        }
        composable(Routes.HOME) {
            HomeScreen(
                viewModel = planViewModel,
                onFindQuietRoute = {
                    navController.navigate(Routes.ROUTE_COMPARE) { launchSingleTop = true }
                },
                onNavigateToHistory = { navController.navigate(Routes.HISTORY) },
                onNavigateToSettings = { navController.navigate(Routes.SETTINGS) },
                onNavigateToFriends = { navController.navigate(Routes.FRIENDS) },
                onNavigateToFeed = { navController.navigate(Routes.FEED) }
            )
        }
        composable(Routes.ROUTE_COMPARE) {
            RouteCompareScreen(
                viewModel = planViewModel,
                onBack = { navController.popBackStack() },
                onStartWalk = { navController.navigate(Routes.ACTIVE_WALK) }
            )
        }
        composable(Routes.ACTIVE_WALK) {
            ActiveWalkScreen(
                planViewModel = planViewModel,
                onStopWalk = {
                    navController.popBackStack(Routes.HOME, inclusive = false)
                }
            )
        }
        composable(Routes.HISTORY) {
            val historyViewModel: HistoryViewModel = viewModel(
                factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T {
                        return HistoryViewModel(repository) as T
                    }
                }
            )
            HistoryScreen(viewModel = historyViewModel)
        }
        composable(Routes.SETTINGS) {
            val settingsViewModel: SettingsViewModel = viewModel(
                factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T {
                        return SettingsViewModel(repository) as T
                    }
                }
            )
            SettingsScreen(viewModel = settingsViewModel)
        }
        composable(Routes.FRIENDS) {
            FriendsScreen(onNavigateToLogin = { navController.navigate(Routes.LOGIN) })
        }
        composable(Routes.FEED) {
            FeedScreen(onNavigateToLogin = { navController.navigate(Routes.LOGIN) })
        }
    }
}

// Clears login/create_account off the back stack so Back from Home exits the app.
private fun NavHostController.navigateToHome() {
    navigate(Routes.HOME) {
        popUpTo(Routes.LOGIN) { inclusive = true }
    }
}
