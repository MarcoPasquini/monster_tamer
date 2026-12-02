package it.uni.monstertamer.iam.adapter.outbound.persistence.repository

import io.quarkus.hibernate.orm.panache.kotlin.PanacheRepositoryBase
import it.uni.monstertamer.iam.adapter.outbound.persistence.entity.AuthorizationCodeJpaEntity
import it.uni.monstertamer.iam.application.port.outbound.AuthorizationCodeRepository
import it.uni.monstertamer.iam.domain.model.AuthorizationCode
import it.uni.monstertamer.iam.domain.model.OAuthScopes
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.LockModeType
import java.util.UUID

@ApplicationScoped
class AuthorizationCodePanacheRepository : PanacheRepositoryBase<AuthorizationCodeJpaEntity, UUID>

@ApplicationScoped
class JpaAuthorizationCodeRepository(
    private val panache: AuthorizationCodePanacheRepository,
) : AuthorizationCodeRepository {
    override fun findByCodeHashForUpdate(codeHash: String): AuthorizationCode? =
        panache.find("codeHash", codeHash).withLock(LockModeType.PESSIMISTIC_WRITE).firstResult()?.toDomain()

    override fun save(code: AuthorizationCode) {
        panache.getEntityManager().merge(code.toJpaEntity())
    }
}

private fun AuthorizationCodeJpaEntity.toDomain() = AuthorizationCode(
    id = id,
    accountId = accountId,
    clientId = clientId,
    redirectUri = redirectUri,
    scopes = OAuthScopes.parse(scopes),
    codeChallenge = codeChallenge,
    codeHash = codeHash,
    createdAt = createdAt,
    expiresAt = expiresAt,
    consumedAt = consumedAt,
    refreshTokenFamilyId = refreshTokenFamilyId,
)

private fun AuthorizationCode.toJpaEntity() = AuthorizationCodeJpaEntity().also {
    it.id = id
    it.accountId = accountId
    it.clientId = clientId
    it.redirectUri = redirectUri
    it.scopes = scopes.asString()
    it.codeChallenge = codeChallenge
    it.codeHash = codeHash
    it.createdAt = createdAt
    it.expiresAt = expiresAt
    it.consumedAt = consumedAt
    it.refreshTokenFamilyId = refreshTokenFamilyId
}
