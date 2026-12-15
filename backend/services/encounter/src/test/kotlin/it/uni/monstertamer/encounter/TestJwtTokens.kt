package it.uni.monstertamer.encounter

import it.uni.monstertamer.serviceauth.testing.KeycloakTestTokens
import java.time.Instant
import java.util.UUID

object TestJwtTokens {
    fun signedToken(
        playerId: UUID = UUID.randomUUID(),
        scope: String = "game:read game:write",
        issuer: String = KeycloakTestTokens.DEFAULT_ISSUER,
        audience: String = KeycloakTestTokens.DEFAULT_USER_AUDIENCE,
        expiresAt: Instant = Instant.now().plusSeconds(600),
        subjectOverride: String? = null,
    ): String = KeycloakTestTokens.userToken(
        playerId = playerId,
        subject = subjectOverride ?: playerId.toString(),
        scope = scope,
        issuer = issuer,
        audience = audience,
        expiresAt = expiresAt,
    )

    fun serviceToken(
        clientId: String = "encounter",
        scope: String = "collection:read",
        audience: String = "collection-team-internal",
        issuer: String = KeycloakTestTokens.DEFAULT_ISSUER,
        expiresAt: Instant = Instant.now().plusSeconds(600),
    ): String = KeycloakTestTokens.serviceToken(
        clientId = clientId,
        scope = scope,
        audience = audience,
        issuer = issuer,
        expiresAt = expiresAt,
    )

    fun tamperedToken(playerId: UUID = UUID.randomUUID()): String = KeycloakTestTokens.tamperedToken(playerId)

    fun algNoneToken(playerId: UUID = UUID.randomUUID()): String = KeycloakTestTokens.algNoneToken(playerId)
}
