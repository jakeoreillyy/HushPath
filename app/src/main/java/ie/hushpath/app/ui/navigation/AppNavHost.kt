package ie.hushpath.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.dropUnlessResumed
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
            AndroidReverseGeocoder(context),
            repository
        )
    }

    NavHost(navController = navController, startDestination = Routes.LOGIN) {
        composable(Routes.LOGIN) {
            LoginScreen(
                // dropUnlessResumed ignores repeat taps while a transition is running. Callbacks that
                // run after a request or save are left unguarded: it would skip them if the app was left meanwhile.
                onLogin = { navController.navigateAndClearBackStack(Routes.HOME) },
                onContinueAsGuest = dropUnlessResumed { navController.navigateAndClearBackStack(Routes.HOME) },
                onNavigateToCreateAccount = dropUnlessResumed { navController.navigate(Routes.CREATE_ACCOUNT) }
            )
        }
        composable(Routes.CREATE_ACCOUNT) {
            CreateAccountScreen(
                // Registering signs the user in, so it ends on Home like a login.
                onCreateAccount = { navController.navigateAndClearBackStack(Routes.HOME) },
                onNavigateToLogin = dropUnlessResumed { navController.popBackStack() },
                onContinueAsGuest = dropUnlessResumed { navController.navigateAndClearBackStack(Routes.HOME) }
            )
        }
        composable(Routes.HOME) {
            HomeScreen(
                viewModel = planViewModel,
                onFindQuietRoute = dropUnlessResumed { navController.navigate(Routes.ROUTE_COMPARE) },
                onNavigateToHistory = dropUnlessResumed { navController.navigate(Routes.HISTORY) },
                onNavigateToSettings = dropUnlessResumed { navController.navigate(Routes.SETTINGS) },
                onNavigateToFriends = dropUnlessResumed { navController.navigate(Routes.FRIENDS) },
                onNavigateToFeed = dropUnlessResumed { navController.navigate(Routes.FEED) }
            )
        }
        composable(Routes.ROUTE_COMPARE) {
            RouteCompareScreen(
                viewModel = planViewModel,
                // Ignores repeat taps while the screen is leaving, which would pop Home or open two walks.
                onBack = dropUnlessResumed { navController.popBackStack() },
                onStartWalk = dropUnlessResumed { navController.navigate(Routes.ACTIVE_WALK) }
            )
        }
        composable(Routes.ACTIVE_WALK) {
            ActiveWalkScreen(
                planViewModel = planViewModel,
                onStopWalk = { navController.popBackStack(Routes.HOME, inclusive = false) }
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
            SettingsScreen(
                // Opens Login on top of Settings, so Back returns here. Signing in from it
                // clears the whole back stack, leaving a single Home.
                onSignIn = dropUnlessResumed { navController.navigate(Routes.LOGIN) },
                onLogOut = dropUnlessResumed { navController.navigateAndClearBackStack(Routes.LOGIN) },
                viewModel = settingsViewModel
            )
        }
        composable(Routes.FRIENDS) {
            FriendsScreen(onNavigateToLogin = dropUnlessResumed { navController.navigate(Routes.LOGIN) })
        }
        composable(Routes.FEED) {
            FeedScreen(onNavigateToLogin = dropUnlessResumed { navController.navigate(Routes.LOGIN) })
        }
    }
}

// Makes route the only screen on the back stack, so Back from it exits the app.
// Popping the whole graph also removes a Home, Friends or Settings left below a Login.
private fun NavHostController.navigateAndClearBackStack(route: String) {
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
    }
}
