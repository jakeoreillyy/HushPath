package ie.hushpath.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import ie.hushpath.app.ui.CreateAccountScreen
import ie.hushpath.app.ui.LoginScreen
import ie.hushpath.app.ui.theme.HushPathTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            HushPathTheme {
                var showCreateAccount by rememberSaveable { mutableStateOf(false) }
                if (showCreateAccount) {
                    CreateAccountScreen(
                        onNavigateToLogin = { showCreateAccount = false },
                        onContinueAsGuest = {}
                    )
                } else {
                    LoginScreen(
                        onNavigateToCreateAccount = { showCreateAccount = true },
                        onContinueAsGuest = {}
                    )
                }
            }
        }
    }
}
