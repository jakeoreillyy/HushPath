package ie.hushpath.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import ie.hushpath.app.ui.CreateAccountScreen
import ie.hushpath.app.ui.HistoryScreen
import ie.hushpath.app.ui.HomeScreen
import ie.hushpath.app.ui.LoginScreen
import ie.hushpath.app.ui.SettingsScreen

object Routes {
    const val LOGIN = "login"
    const val CREATE_ACCOUNT = "create_account"
    const val HOME = "home"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
}

@Composable
fun AppNavHost() {
    val navController = rememberNavController()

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
                onNavigateToHistory = { navController.navigate(Routes.HISTORY) },
                onNavigateToSettings = { navController.navigate(Routes.SETTINGS) }
            )
        }
        composable(Routes.HISTORY) {
            HistoryScreen()
        }
        composable(Routes.SETTINGS) {
            SettingsScreen()
        }
    }
}

// Clears login/create_account off the back stack so Back from Home exits the app.
private fun NavHostController.navigateToHome() {
    navigate(Routes.HOME) {
        popUpTo(Routes.LOGIN) { inclusive = true }
    }
}
