package it.uni.monstertamer.profile

import it.uni.monstertamer.serviceauth.testing.KeycloakTestTokens
import java.time.Instant
import java.util.UUID

object TestJwtTokens {
    fun sign(
        subject: String? = UUID.randomUUID().toString(),
        issuer: String = KeycloakTestTokens.DEFAULT_ISSUER,
        audience: String = KeycloakTestTokens.DEFAULT_USER_AUDIENCE,
        expiresAt: Instant = Instant.now().plusSeconds(300),
        scope: String = "game:read game:write",
        clientId: String = KeycloakTestTokens.DEFAULT_USER_CLIENT_ID,
        preferredUsername: String? = null,
    ): String = KeycloakTestTokens.userToken(
        subject = subject,
        username = preferredUsername,
        issuer = issuer,
        audience = audience,
        expiresAt = expiresAt,
        scope = scope,
        clientId = clientId,
    )

    fun signService(
        clientId: String = "player-profile",
        scope: String = "collection:write",
        audience: String = "collection-team-internal",
        issuer: String = KeycloakTestTokens.DEFAULT_ISSUER,
        expiresAt: Instant = Instant.now().plusSeconds(300),
    ): String = KeycloakTestTokens.serviceToken(
        clientId = clientId,
        scope = scope,
        audience = audience,
        issuer = issuer,
        expiresAt = expiresAt,
    )

    fun tamper(@Suppress("UNUSED_PARAMETER") token: String): String = KeycloakTestTokens.tamperedToken()
}
