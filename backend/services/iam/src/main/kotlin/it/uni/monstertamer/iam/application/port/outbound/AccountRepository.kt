package it.uni.monstertamer.iam.application.port.outbound

import it.uni.monstertamer.iam.domain.model.Account
import it.uni.monstertamer.iam.domain.model.Username
import java.util.UUID

interface AccountRepository {
    fun findByUsername(username: Username): Account?

    fun findById(id: UUID): Account?

    fun save(account: Account)
}
