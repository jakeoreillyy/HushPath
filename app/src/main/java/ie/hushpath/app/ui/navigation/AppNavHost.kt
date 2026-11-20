package ie.hushpath.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import ie.hushpath.app.ui.auth.CreateAccountScreen
import ie.hushpath.app.ui.auth.LoginScreen
import ie.hushpath.app.ui.history.HistoryScreen
import ie.hushpath.app.ui.home.HomeScreen
import ie.hushpath.app.ui.plan.PlanViewModel
import ie.hushpath.app.ui.routecompare.RouteCompareScreen
import ie.hushpath.app.ui.settings.SettingsScreen
import ie.hushpath.app.ui.walk.ActiveWalkScreen

object Routes {
    const val LOGIN = "login"
    const val CREATE_ACCOUNT = "create_account"
    const val HOME = "home"
    const val ROUTE_COMPARE = "route_compare"
    const val ACTIVE_WALK = "active_walk"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
}

@Composable
fun AppNavHost() {
    val navController = rememberNavController()
    val planViewModel: PlanViewModel = viewModel()

    NavHost(navController = navController, startDestination = Routes.LOGIN) {
        composable(Routes.LOGIN) {
            LoginScreen(
                // dropUnlessResumed ignores repeat taps while a transition is running.
                onLogin = dropUnlessResumed { navController.navigateAndClearBackStack(Routes.HOME) },
                onContinueAsGuest = dropUnlessResumed { navController.navigateAndClearBackStack(Routes.HOME) },
                onNavigateToCreateAccount = dropUnlessResumed { navController.navigate(Routes.CREATE_ACCOUNT) }
            )
        }
        composable(Routes.CREATE_ACCOUNT) {
            CreateAccountScreen(
                onCreateAccount = dropUnlessResumed { navController.popBackStack() },
                onNavigateToLogin = dropUnlessResumed { navController.popBackStack() },
                onContinueAsGuest = dropUnlessResumed { navController.navigateAndClearBackStack(Routes.HOME) }
            )
        }
        composable(Routes.HOME) {
            HomeScreen(
                viewModel = planViewModel,
                onFindQuietRoute = dropUnlessResumed {
                    navController.navigate(Routes.ROUTE_COMPARE) { launchSingleTop = true }
                },
                onNavigateToHistory = dropUnlessResumed { navController.navigate(Routes.HISTORY) },
                onNavigateToSettings = dropUnlessResumed { navController.navigate(Routes.SETTINGS) }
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
                onStopWalk = dropUnlessResumed {
                    navController.popBackStack(Routes.HOME, inclusive = false)
                }
            )
        }
        composable(Routes.HISTORY) {
            HistoryScreen()
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                // Opens Login on top of Settings, so Back returns here. Signing in from it
                // clears the whole back stack, leaving a single Home.
                onSignIn = dropUnlessResumed {
                    navController.navigate(Routes.LOGIN) { launchSingleTop = true }
                },
                // Ending the session comes with accounts; for now this only returns to Login.
                onLogOut = dropUnlessResumed { navController.navigateAndClearBackStack(Routes.LOGIN) }
            )
        }
    }
}

// Makes route the only screen on the back stack, so Back from it exits the app.
// Popping the whole graph also removes a Home and Settings left below a Login opened from Settings.
private fun NavHostController.navigateAndClearBackStack(route: String) {
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
    }
}
