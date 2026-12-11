package it.uni.monstertamer.legacyiam

import java.util.UUID

data class LegacyIamAccount(
    val id: UUID,
    val username: String,
    val passwordHash: String,
    val enabled: Boolean,
)
