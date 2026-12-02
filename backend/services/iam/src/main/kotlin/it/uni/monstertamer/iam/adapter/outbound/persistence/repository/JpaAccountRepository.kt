package it.uni.monstertamer.iam.adapter.outbound.persistence.repository

import io.quarkus.hibernate.orm.panache.kotlin.PanacheRepositoryBase
import it.uni.monstertamer.iam.adapter.outbound.persistence.entity.AccountJpaEntity
import it.uni.monstertamer.iam.application.exception.UsernameAlreadyExistsException
import it.uni.monstertamer.iam.application.port.outbound.AccountRepository
import it.uni.monstertamer.iam.domain.model.Account
import it.uni.monstertamer.iam.domain.model.Username
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.PersistenceException
import java.util.UUID

@ApplicationScoped
class AccountPanacheRepository : PanacheRepositoryBase<AccountJpaEntity, UUID>

@ApplicationScoped
class JpaAccountRepository(
    private val panache: AccountPanacheRepository,
) : AccountRepository {
    override fun findByUsername(username: Username): Account? =
        panache.find("normalizedUsername", username.value).firstResult()?.toDomain()

    override fun findById(id: UUID): Account? = panache.findById(id)?.toDomain()

    override fun save(account: Account) {
        try {
            panache.persist(account.toJpaEntity())
            panache.flush()
        } catch (exception: PersistenceException) {
            if (exception.message?.contains("uq_accounts_normalized_username") == true ||
                exception.cause?.message?.contains("uq_accounts_normalized_username") == true
            ) {
                throw UsernameAlreadyExistsException()
            }
            throw exception
        }
    }
}

private fun AccountJpaEntity.toDomain() = Account(
    id = id,
    username = Username.parse(normalizedUsername),
    passwordHash = passwordHash,
    status = status,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

private fun Account.toJpaEntity() = AccountJpaEntity().also {
    it.id = id
    it.normalizedUsername = username.value
    it.passwordHash = passwordHash
    it.status = status
    it.createdAt = createdAt
    it.updatedAt = updatedAt
}
