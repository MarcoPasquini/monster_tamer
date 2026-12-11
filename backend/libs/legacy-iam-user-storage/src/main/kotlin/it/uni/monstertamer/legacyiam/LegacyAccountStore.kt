package it.uni.monstertamer.legacyiam

import java.util.UUID

interface LegacyAccountStore {
    fun findById(id: UUID): LegacyIamAccount?
    fun findByUsername(username: String): LegacyIamAccount?
}
