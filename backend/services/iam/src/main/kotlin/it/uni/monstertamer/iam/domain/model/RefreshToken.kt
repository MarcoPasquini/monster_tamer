package it.uni.monstertamer.iam.domain.model

import java.time.Instant
import java.util.UUID

data class RefreshToken(
    val id: UUID,
    val accountId: UUID,
    val clientId: String,
    val familyId: UUID,
    val tokenHash: String,
    val scopes: OAuthScopes,
    val createdAt: Instant,
    val expiresAt: Instant,
    val rotatedAt: Instant? = null,
    val revokedAt: Instant? = null,
) {
    fun wasReused(): Boolean = rotatedAt != null || revokedAt != null

    fun isExpired(at: Instant): Boolean = !expiresAt.isAfter(at)

    fun rotate(at: Instant): RefreshToken = copy(rotatedAt = at)
}
