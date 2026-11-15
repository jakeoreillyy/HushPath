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

object Routes {
    const val LOGIN = "login"
    const val CREATE_ACCOUNT = "create_account"
    const val HOME = "home"
    const val HISTORY = "history"
}

@Composable
fun AppNavHost() {
    val navController = rememberNavController()

    // Tip: Change startDestination to Routes.HISTORY if you want to preview the History screen immediately on app launch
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
                onNavigateToHistory = { navController.navigate(Routes.HISTORY) }
            )
        }
        composable(Routes.HISTORY) {
            HistoryScreen()
        }
    }
}

// Clears login/create_account off the back stack so Back from Home exits the app.
private fun NavHostController.navigateToHome() {
    navigate(Routes.HOME) {
        popUpTo(Routes.LOGIN) { inclusive = true }
    }
}
