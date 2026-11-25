package ie.hushpath.backend.security

import com.auth0.jwt.JWT
import com.auth0.jwt.JWTVerifier
import com.auth0.jwt.algorithms.Algorithm
import java.security.SecureRandom
import java.util.Base64
import java.util.Date

object JwtConfig {
    // Uses HUSHPATH_JWT_SECRET if set, otherwise a random per-startup secret (so none is stored in source).
    private val secret: String = System.getenv("HUSHPATH_JWT_SECRET")?.takeIf { it.isNotBlank() }
        ?: ByteArray(32).also { SecureRandom().nextBytes(it) }.let { Base64.getEncoder().encodeToString(it) }

    private const val issuer = "hushpath.ie"
    private const val audience = "hushpath_users"
    const val realm = "HushPath Backend"
    private const val validityInMs = 24L * 60 * 60 * 1000 // 24 hours

    private val algorithm = Algorithm.HMAC256(secret)

    val verifier: JWTVerifier = JWT
        .require(algorithm)
        .withIssuer(issuer)
        .withAudience(audience)
        .build()

    fun generateToken(userId: String, email: String): String = JWT.create()
        .withSubject("Authentication")
        .withIssuer(issuer)
        .withAudience(audience)
        .withClaim("userId", userId)
        .withClaim("email", email)
        .withExpiresAt(Date(System.currentTimeMillis() + validityInMs))
        .sign(algorithm)
}
