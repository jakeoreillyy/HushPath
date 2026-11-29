package ie.hushpath.backend.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.util.Base64

class JwtConfigTest {

    @Test
    fun missingOrBlankSecretFallsBackToAFreshRandomOne() {
        val first = JwtConfig.resolveSecret(null)
        assertEquals(JwtConfig.MIN_SECRET_BYTES, Base64.getDecoder().decode(first).size)
        assertNotEquals(first, JwtConfig.resolveSecret(null))
        assertEquals(JwtConfig.MIN_SECRET_BYTES, Base64.getDecoder().decode(JwtConfig.resolveSecret("   ")).size)
    }

    @Test
    fun configuredSecretOfTheMinimumLengthIsUsedAsIs() {
        val secret = "s".repeat(JwtConfig.MIN_SECRET_BYTES)
        assertEquals(secret, JwtConfig.resolveSecret(secret))
    }

    @Test(expected = IllegalArgumentException::class)
    fun configuredSecretShorterThanTheMinimumIsRejected() {
        JwtConfig.resolveSecret("s".repeat(JwtConfig.MIN_SECRET_BYTES - 1))
    }
}
