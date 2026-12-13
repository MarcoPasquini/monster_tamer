package it.uni.monstertamer.iam.adapter.outbound.persistence.repository

import io.quarkus.hibernate.orm.panache.kotlin.PanacheRepositoryBase
import it.uni.monstertamer.iam.adapter.outbound.persistence.entity.AccountJpaEntity
import it.uni.monstertamer.iam.application.exception.UsernameAlreadyExistsException
import it.uni.monstertamer.iam.application.port.outbound.AccountRepository
import it.uni.monstertamer.iam.domain.model.Account
import it.uni.monstertamer.iam.domain.model.AccountStatus
import it.uni.monstertamer.iam.domain.model.Username
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import jakarta.persistence.PersistenceException
import java.util.UUID

@ApplicationScoped
class AccountPanacheRepository : PanacheRepositoryBase<AccountJpaEntity, UUID>

@ApplicationScoped
class JpaAccountRepository(
    private val panache: AccountPanacheRepository,
    private val entityManager: EntityManager,
) : AccountRepository {
    override fun findByUsername(username: Username): Account? =
        panache.find("normalizedUsername", username.value).firstResult()?.toDomain()

    override fun findById(id: UUID): Account? = panache.findById(id)?.toDomain()

    override fun findActiveById(id: UUID): Account? =
        entityManager.createQuery(
            "SELECT a FROM AccountJpaEntity a WHERE a.id = :id AND a.status = :status",
            AccountJpaEntity::class.java,
        )
            .setParameter("id", id)
            .setParameter("status", AccountStatus.ACTIVE)
            .resultList
            .firstOrNull()
            ?.toDomain()

    override fun findActiveByIds(ids: Collection<UUID>): List<Account> {
        if (ids.isEmpty()) {
            return emptyList()
        }
        return entityManager.createQuery(
            "SELECT a FROM AccountJpaEntity a WHERE a.id IN :ids AND a.status = :status",
            AccountJpaEntity::class.java,
        )
            .setParameter("ids", ids.distinct())
            .setParameter("status", AccountStatus.ACTIVE)
            .resultList
            .map { it.toDomain() }
    }

    override fun searchActiveByUsername(
        normalizedQuery: String,
        excludeAccountId: UUID?,
        limit: Int,
    ): List<Account> {
        val escaped = escapeLike(normalizedQuery)
        val excludeClause = if (excludeAccountId != null) " AND a.id <> :excludeAccountId" else ""
        val query = entityManager.createQuery(
            """
                SELECT a FROM AccountJpaEntity a
                WHERE a.status = :status
                  AND a.normalizedUsername LIKE :containsPattern ESCAPE '\'$excludeClause
                ORDER BY
                    CASE
                        WHEN a.normalizedUsername = :exactQuery THEN 0
                        WHEN a.normalizedUsername LIKE :prefixPattern ESCAPE '\' THEN 1
                        ELSE 2
                    END,
                    a.normalizedUsername ASC,
                    a.id ASC
            """.trimIndent(),
            AccountJpaEntity::class.java,
        )
            .setParameter("status", AccountStatus.ACTIVE)
            .setParameter("containsPattern", "%$escaped%")
            .setParameter("exactQuery", normalizedQuery)
            .setParameter("prefixPattern", "$escaped%")
            .setMaxResults(limit)
        if (excludeAccountId != null) {
            query.setParameter("excludeAccountId", excludeAccountId)
        }
        return query.resultList.map { it.toDomain() }
    }

    override fun countActiveByUsername(
        normalizedQuery: String,
        excludeAccountId: UUID?,
    ): Long {
        val escaped = escapeLike(normalizedQuery)
        val excludeClause = if (excludeAccountId != null) " AND a.id <> :excludeAccountId" else ""
        val query = entityManager.createQuery(
            """
                SELECT COUNT(a) FROM AccountJpaEntity a
                WHERE a.status = :status
                  AND a.normalizedUsername LIKE :containsPattern ESCAPE '\'$excludeClause
            """.trimIndent(),
            Long::class.javaObjectType,
        )
            .setParameter("status", AccountStatus.ACTIVE)
            .setParameter("containsPattern", "%$escaped%")
        if (excludeAccountId != null) {
            query.setParameter("excludeAccountId", excludeAccountId)
        }
        return query.singleResult
    }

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

    private fun escapeLike(value: String): String =
        value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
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
