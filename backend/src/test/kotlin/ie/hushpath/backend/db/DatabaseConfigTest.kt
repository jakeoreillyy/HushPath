package ie.hushpath.backend.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DatabaseConfigTest {
    private fun env(vararg pairs: Pair<String, String>): (String) -> String? = mapOf(*pairs)::get

    @Test
    fun `falls back to the local H2 file when nothing is set`() {
        val config = resolveDbConfig(null, env())

        assertTrue(config.url.startsWith("jdbc:h2:file:"))
        assertFalse(config.isPostgres)
    }

    @Test
    fun `the test database URL wins over the environment`() {
        val config = resolveDbConfig(
            " jdbc:h2:mem:test ",
            env(DB_URL_ENV_VAR to "jdbc:postgresql://host:5432/postgres")
        )

        assertEquals("jdbc:h2:mem:test", config.url)
    }

    @Test
    fun `a blank test database URL never falls through to the environment`() {
        val config = resolveDbConfig("  ", env(DB_URL_ENV_VAR to "jdbc:postgresql://host:5432/postgres"))

        assertEquals("", config.url)
    }

    @Test
    fun `a Postgres URL with its credentials is used as it is`() {
        val url = "jdbc:postgresql://pooler.example.com:5432/postgres?user=postgres.abc&password=secret&sslmode=require"

        val config = resolveDbConfig(null, env(DB_URL_ENV_VAR to url))

        assertEquals(url, config.url)
        assertTrue(config.isPostgres)
    }

    @Test
    fun `a Postgres URL without credentials is rejected without repeating it`() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            resolveDbConfig(null, env(DB_URL_ENV_VAR to "jdbc:postgresql://pooler.example.com:5432/postgres?sslmode=require"))
        }

        assertTrue(error.message!!.contains("user"))
        assertFalse(error.message!!.contains("pooler.example.com"))
    }

    @Test
    fun `a H2 URL in the environment is accepted`() {
        val config = resolveDbConfig(null, env(DB_URL_ENV_VAR to "jdbc:h2:mem:custom"))

        assertEquals("jdbc:h2:mem:custom", config.url)
    }

    @Test
    fun `a non-JDBC Postgres URL is rejected without repeating it`() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            resolveDbConfig(null, env(DB_URL_ENV_VAR to "postgresql://user:pw@host:5432/postgres"))
        }

        assertTrue(error.message!!.contains("jdbc:postgresql://"))
        assertFalse(error.message!!.contains("pw@"))
        assertFalse(error.message!!.contains("user:pw"))
    }

    @Test
    fun `an unsupported URL is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            resolveDbConfig(null, env(DB_URL_ENV_VAR to "mysql://host/db"))
        }
    }
}
