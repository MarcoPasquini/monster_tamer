package it.uni.monstertamer.iam.domain.model

import java.time.Instant
import java.util.UUID

data class AuthenticationSession(
    val id: UUID,
    val accountId: UUID,
    val tokenHash: String,
    val createdAt: Instant,
    val expiresAt: Instant,
    val revokedAt: Instant? = null,
) {
    fun isActive(at: Instant): Boolean = revokedAt == null && expiresAt.isAfter(at)

    fun revoke(at: Instant): AuthenticationSession =
        if (revokedAt == null) copy(revokedAt = at) else this
}
