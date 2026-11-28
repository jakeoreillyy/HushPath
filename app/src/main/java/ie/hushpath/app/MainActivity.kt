package ie.hushpath.app

import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.os.LocaleListCompat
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
    }

    override fun onLocalesChanged(locales: LocaleListCompat) {
        super.onLocalesChanged(locales)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) recreate()
    }
}
