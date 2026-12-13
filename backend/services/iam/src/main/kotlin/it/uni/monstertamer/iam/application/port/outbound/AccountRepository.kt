package it.uni.monstertamer.iam.application.port.outbound

import it.uni.monstertamer.iam.domain.model.Account
import it.uni.monstertamer.iam.domain.model.Username
import java.util.UUID

interface AccountRepository {
    fun findByUsername(username: Username): Account?

    fun findById(id: UUID): Account?

    fun findActiveById(id: UUID): Account?

    fun findActiveByIds(ids: Collection<UUID>): List<Account>

    fun searchActiveByUsername(
        normalizedQuery: String,
        excludeAccountId: UUID?,
        limit: Int,
    ): List<Account>

    fun countActiveByUsername(
        normalizedQuery: String,
        excludeAccountId: UUID?,
    ): Long

    fun save(account: Account)
}
