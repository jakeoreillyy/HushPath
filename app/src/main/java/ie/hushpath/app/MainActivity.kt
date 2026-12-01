package ie.hushpath.app

import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.os.LocaleListCompat
import com.google.android.gms.maps.MapsInitializer
import ie.hushpath.app.ui.navigation.AppNavHost
import ie.hushpath.app.ui.settings.ThemeStore
import ie.hushpath.app.ui.theme.HushPathTheme

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Apply the saved theme before the first frame, so a restart doesn't fall back to the phone's setting.
        ThemeStore.init(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            HushPathTheme {
                AppNavHost()
            }
        }
        // Loads the Maps SDK while Login is on screen. Otherwise Home's first frame loads it on the main
        // thread, which froze the app for seconds after Continue as guest or logging in.
        window.decorView.post { MapsInitializer.initialize(applicationContext) }
    }

    override fun onLocalesChanged(locales: LocaleListCompat) {
        super.onLocalesChanged(locales)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) recreate()
    }
}
