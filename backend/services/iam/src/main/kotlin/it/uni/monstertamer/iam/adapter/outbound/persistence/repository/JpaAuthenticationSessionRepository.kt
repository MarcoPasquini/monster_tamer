package it.uni.monstertamer.iam.adapter.outbound.persistence.repository

import io.quarkus.hibernate.orm.panache.kotlin.PanacheRepositoryBase
import it.uni.monstertamer.iam.adapter.outbound.persistence.entity.AuthenticationSessionJpaEntity
import it.uni.monstertamer.iam.application.port.outbound.AuthenticationSessionRepository
import it.uni.monstertamer.iam.domain.model.AuthenticationSession
import jakarta.enterprise.context.ApplicationScoped
import java.util.UUID

@ApplicationScoped
class AuthenticationSessionPanacheRepository : PanacheRepositoryBase<AuthenticationSessionJpaEntity, UUID>

@ApplicationScoped
class JpaAuthenticationSessionRepository(
    private val panache: AuthenticationSessionPanacheRepository,
) : AuthenticationSessionRepository {
    override fun findByTokenHash(tokenHash: String): AuthenticationSession? =
        panache.find("tokenHash", tokenHash).firstResult()?.toDomain()

    override fun save(session: AuthenticationSession) {
        panache.getEntityManager().merge(session.toJpaEntity())
    }
}

private fun AuthenticationSessionJpaEntity.toDomain() = AuthenticationSession(
    id = id,
    accountId = accountId,
    tokenHash = tokenHash,
    createdAt = createdAt,
    expiresAt = expiresAt,
    revokedAt = revokedAt,
)

private fun AuthenticationSession.toJpaEntity() = AuthenticationSessionJpaEntity().also {
    it.id = id
    it.accountId = accountId
    it.tokenHash = tokenHash
    it.createdAt = createdAt
    it.expiresAt = expiresAt
    it.revokedAt = revokedAt
}
