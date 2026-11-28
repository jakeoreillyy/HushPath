package ie.hushpath.app.ui.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.edit

// Keeps the chosen theme in SharedPreferences. It is not tied to a user, so it can be
// applied at startup before anyone has logged in. AppCompat does not remember it itself.
object ThemeStore {
    private const val KEY_THEME = "theme_option"

    private var prefs: SharedPreferences? = null

    // Call before super.onCreate() so the first frame already uses the saved theme.
    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences("hushpath_settings", Context.MODE_PRIVATE)
        applyNightMode(load())
    }

    fun load(): ThemeOption {
        val name = prefs?.getString(KEY_THEME, null)
        return ThemeOption.entries.find { it.name == name } ?: ThemeOption.FOLLOW_SYSTEM
    }

    // Saves the choice and switches the app to it.
    fun set(option: ThemeOption) {
        prefs?.edit { putString(KEY_THEME, option.name) }
        applyNightMode(option)
    }

    private fun applyNightMode(option: ThemeOption) = AppCompatDelegate.setDefaultNightMode(
        when (option) {
            ThemeOption.FOLLOW_SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            ThemeOption.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            ThemeOption.DARK -> AppCompatDelegate.MODE_NIGHT_YES
        }
    )
}
