package it.uni.monstertamer.iam.adapter.outbound.persistence.repository

import io.quarkus.hibernate.orm.panache.kotlin.PanacheRepositoryBase
import it.uni.monstertamer.iam.adapter.outbound.persistence.entity.RefreshTokenJpaEntity
import it.uni.monstertamer.iam.application.port.outbound.RefreshTokenRepository
import it.uni.monstertamer.iam.domain.model.OAuthScopes
import it.uni.monstertamer.iam.domain.model.RefreshToken
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.LockModeType
import java.time.Instant
import java.util.UUID

@ApplicationScoped
class RefreshTokenPanacheRepository : PanacheRepositoryBase<RefreshTokenJpaEntity, UUID>

@ApplicationScoped
class JpaRefreshTokenRepository(
    private val panache: RefreshTokenPanacheRepository,
) : RefreshTokenRepository {
    override fun findByTokenHashForUpdate(tokenHash: String): RefreshToken? =
        panache.find("tokenHash", tokenHash).withLock(LockModeType.PESSIMISTIC_WRITE).firstResult()?.toDomain()

    override fun save(token: RefreshToken) {
        panache.getEntityManager().merge(token.toJpaEntity())
    }

    override fun revokeActiveFamily(familyId: UUID, revokedAt: Instant) {
        panache.update(
            "revokedAt = :revokedAt WHERE familyId = :familyId AND rotatedAt IS NULL AND revokedAt IS NULL",
            mapOf("revokedAt" to revokedAt, "familyId" to familyId),
        )
    }
}

private fun RefreshTokenJpaEntity.toDomain() = RefreshToken(
    id = id,
    accountId = accountId,
    clientId = clientId,
    familyId = familyId,
    tokenHash = tokenHash,
    scopes = OAuthScopes.parse(scopes),
    createdAt = createdAt,
    expiresAt = expiresAt,
    rotatedAt = rotatedAt,
    revokedAt = revokedAt,
)

private fun RefreshToken.toJpaEntity() = RefreshTokenJpaEntity().also {
    it.id = id
    it.accountId = accountId
    it.clientId = clientId
    it.familyId = familyId
    it.tokenHash = tokenHash
    it.scopes = scopes.asString()
    it.createdAt = createdAt
    it.expiresAt = expiresAt
    it.rotatedAt = rotatedAt
    it.revokedAt = revokedAt
}
