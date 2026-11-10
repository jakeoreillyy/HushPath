package ie.hushpath.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import ie.hushpath.app.ui.navigation.AppNavHost
import ie.hushpath.app.ui.theme.HushPathTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            HushPathTheme {
                AppNavHost()
            }
        }
    }
}
