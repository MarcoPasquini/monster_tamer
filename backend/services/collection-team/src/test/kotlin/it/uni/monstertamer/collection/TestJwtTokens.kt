package it.uni.monstertamer.collection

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
    ): String = KeycloakTestTokens.userToken(
        subject = subject,
        issuer = issuer,
        audience = audience,
        expiresAt = expiresAt,
        scope = scope,
        clientId = clientId,
    )

    fun signService(
        clientId: String,
        scope: String,
        audience: String = "collection-team-internal",
        issuer: String = KeycloakTestTokens.DEFAULT_ISSUER,
        expiresAt: Instant = Instant.now().plusSeconds(300),
    ): String = KeycloakTestTokens.serviceToken(
        clientId = clientId,
        audience = audience,
        scope = scope,
        issuer = issuer,
        expiresAt = expiresAt,
    )

    fun tamper(token: String): String = KeycloakTestTokens.tamperedToken()
}
