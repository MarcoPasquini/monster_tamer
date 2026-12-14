package it.uni.monstertamer.history

import it.uni.monstertamer.serviceauth.testing.KeycloakTestTokens
import java.time.Instant
import java.util.UUID

object TestJwtTokens {
    fun signedToken(
        playerId: UUID = UUID.randomUUID(),
        subjectOverride: String? = null,
        omitSubject: Boolean = false,
        issuer: String = KeycloakTestTokens.DEFAULT_ISSUER,
        audience: String = KeycloakTestTokens.DEFAULT_USER_AUDIENCE,
        expiresAt: Instant = Instant.now().plusSeconds(300),
        scope: String = "game:read game:write",
        clientId: String = KeycloakTestTokens.DEFAULT_USER_CLIENT_ID,
    ): String = KeycloakTestTokens.userToken(
        playerId = playerId,
        subject = if (omitSubject) null else (subjectOverride ?: playerId.toString()),
        issuer = issuer,
        audience = audience,
        expiresAt = expiresAt,
        scope = scope,
        clientId = clientId,
    )

    fun algNoneToken(playerId: UUID = UUID.randomUUID()): String = KeycloakTestTokens.algNoneToken(playerId)

    fun tamperedToken(playerId: UUID = UUID.randomUUID()): String = KeycloakTestTokens.tamperedToken(playerId)
}
