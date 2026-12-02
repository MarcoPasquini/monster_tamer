package it.uni.monstertamer.iam.domain.model

import java.time.Instant
import java.util.UUID

data class AuthorizationCode(
    val id: UUID,
    val accountId: UUID,
    val clientId: String,
    val redirectUri: String,
    val scopes: OAuthScopes,
    val codeChallenge: String,
    val codeHash: String,
    val createdAt: Instant,
    val expiresAt: Instant,
    val consumedAt: Instant? = null,
    val refreshTokenFamilyId: UUID? = null,
) {
    fun consume(at: Instant, familyId: UUID?): AuthorizationCode = copy(
        consumedAt = at,
        refreshTokenFamilyId = familyId,
    )
}
