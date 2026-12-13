package it.uni.monstertamer.serviceauth

import jakarta.enterprise.context.ApplicationScoped
import org.eclipse.microprofile.jwt.JsonWebToken
import java.util.UUID

data class AuthenticatedPlayer(
    val playerId: UUID,
    val username: String?,
    val scopes: Set<String>,
)

object JwtClaims {
    fun scopes(token: JsonWebToken): Set<String> = token
        .getClaim<String>(AuthConstants.CLAIM_SCOPE)
        ?.split(WHITESPACE)
        ?.filter(String::isNotBlank)
        ?.toSet()
        .orEmpty()

    fun clientId(token: JsonWebToken): String? = token
        .getClaim<String>(AuthConstants.CLAIM_CLIENT_ID)
        ?.trim()
        ?.takeIf(String::isNotBlank)

    fun preferredUsername(token: JsonWebToken): String? = token
        .getClaim<String>(AuthConstants.CLAIM_PREFERRED_USERNAME)
        ?.trim()
        ?.takeIf(String::isNotBlank)

    fun requirePlayerId(token: JsonWebToken): UUID {
        val subject = token.subject?.trim()?.takeIf(String::isNotBlank)
            ?: throw InvalidPlayerSubjectException()
        return try {
            UUID.fromString(subject)
        } catch (exception: IllegalArgumentException) {
            throw InvalidPlayerSubjectException(exception)
        }
    }

    fun requirePlayer(token: JsonWebToken): AuthenticatedPlayer = AuthenticatedPlayer(
        playerId = requirePlayerId(token),
        username = preferredUsername(token),
        scopes = scopes(token),
    )

    private val WHITESPACE = Regex("\\s+")
}

@ApplicationScoped
class AuthenticatedPlayerResolver(
    private val jsonWebToken: JsonWebToken,
) {
    fun requirePlayerId(): UUID = JwtClaims.requirePlayerId(jsonWebToken)

    fun requirePlayer(): AuthenticatedPlayer = JwtClaims.requirePlayer(jsonWebToken)

    fun preferredUsername(): String? = JwtClaims.preferredUsername(jsonWebToken)
}
