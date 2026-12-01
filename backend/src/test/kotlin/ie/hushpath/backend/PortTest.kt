package ie.hushpath.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PortTest {
    @Test
    fun `uses 8080 when PORT is unset or blank`() {
        assertEquals(8080, resolvePort(null))
        assertEquals(8080, resolvePort("  "))
    }

    @Test
    fun `uses the port the host sets`() {
        assertEquals(10000, resolvePort("10000"))
        assertEquals(3000, resolvePort(" 3000 "))
    }

    @Test
    fun `a PORT that is not a usable port stops the server starting`() {
        for (bad in listOf("abc", "0", "65536", "-1", "80.5")) {
            assertThrows(bad, IllegalArgumentException::class.java) { resolvePort(bad) }
        }
    }
}
