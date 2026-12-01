package ie.hushpath.backend

import java.io.File
import java.util.Properties

object Settings {
    private val localProperties: Properties by lazy {
        Properties().apply {
            // `gradlew :backend:run` runs in backend/, so the file sits one level up; running from the repo root finds it directly.
            listOf(File("local.properties"), File("../local.properties"))
                .firstOrNull { it.isFile }
                ?.inputStream()?.use { load(it) }
        }
    }

    fun get(name: String): String? = lookup(name, System::getenv, localProperties)

    internal fun lookup(name: String, env: (String) -> String?, properties: Properties): String? =
        usable(env(name)) ?: usable(properties.getProperty(name))

    private fun usable(value: String?): String? =
        value?.trim()?.takeIf { it.isNotEmpty() && !(it.startsWith("<") && it.endsWith(">")) }
}
