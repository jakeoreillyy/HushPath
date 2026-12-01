package ie.hushpath.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Properties

class SettingsTest {
    private fun props(vararg pairs: Pair<String, String>) = Properties().apply { pairs.forEach { (k, v) -> setProperty(k, v) } }
    private fun env(vararg pairs: Pair<String, String>): (String) -> String? = mapOf(*pairs)::get

    @Test
    fun `an environment variable wins over local properties`() {
        val value = Settings.lookup("KEY", env("KEY" to "from-env"), props("KEY" to "from-file"))

        assertEquals("from-env", value)
    }

    @Test
    fun `local properties are used when the environment has nothing`() {
        assertEquals("from-file", Settings.lookup("KEY", env(), props("KEY" to " from-file ")))
    }

    @Test
    fun `blank values count as not set`() {
        assertEquals("from-file", Settings.lookup("KEY", env("KEY" to "  "), props("KEY" to "from-file")))
        assertNull(Settings.lookup("KEY", env(), props("KEY" to "")))
    }

    @Test
    fun `an untouched placeholder from the example file counts as not set`() {
        assertNull(Settings.lookup("KEY", env(), props("KEY" to "<your-value>")))
    }

    @Test
    fun `a missing setting is null`() {
        assertNull(Settings.lookup("KEY", env(), props()))
    }
}
