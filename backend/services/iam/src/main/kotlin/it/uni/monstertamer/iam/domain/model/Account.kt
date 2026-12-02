package it.uni.monstertamer.iam.domain.model

import java.time.Instant
import java.util.UUID

enum class AccountStatus {
    ACTIVE,
    DISABLED,
}

data class Account(
    val id: UUID,
    val username: Username,
    val passwordHash: String,
    val status: AccountStatus,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    fun canAuthenticate(): Boolean = status == AccountStatus.ACTIVE
}
