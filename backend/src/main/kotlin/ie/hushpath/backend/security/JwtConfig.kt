package ie.hushpath.backend.security

import com.auth0.jwt.JWT
import com.auth0.jwt.JWTVerifier
import com.auth0.jwt.algorithms.Algorithm
import ie.hushpath.backend.Settings
import org.slf4j.LoggerFactory
import java.security.SecureRandom
import java.util.Base64
import java.util.Date

object JwtConfig {
    private const val SECRET_ENV_VAR = "HUSHPATH_JWT_SECRET"
    // RFC 7518 §3.2: an HS256 key must be at least as long as the hash output (256 bits).
    internal const val MIN_SECRET_BYTES = 32
    private val log = LoggerFactory.getLogger(JwtConfig::class.java)

    // Declared after `log`, which resolveSecret uses while the object initialises.
    private val secret: String = resolveSecret(Settings.get(SECRET_ENV_VAR))

    // Uses the configured secret if set, otherwise a random per-startup one (so none is stored in source).
    // A configured secret that is too short stops the server starting rather than signing weak tokens.
    internal fun resolveSecret(configured: String?): String {
        if (configured.isNullOrBlank()) {
            log.warn("$SECRET_ENV_VAR is not set: using a random secret, so every session ends when the server restarts")
            return ByteArray(MIN_SECRET_BYTES).also { SecureRandom().nextBytes(it) }
                .let { Base64.getEncoder().encodeToString(it) }
        }
        require(configured.toByteArray().size >= MIN_SECRET_BYTES) {
            "$SECRET_ENV_VAR must be at least $MIN_SECRET_BYTES bytes long"
        }
        return configured
    }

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
