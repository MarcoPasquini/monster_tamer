package it.uni.monstertamer.iam.application.port.outbound

import it.uni.monstertamer.iam.application.result.AuthorizationServerMetadataResult
import it.uni.monstertamer.iam.domain.model.AuthenticationSession
import it.uni.monstertamer.iam.domain.model.AuthorizationCode
import it.uni.monstertamer.iam.domain.model.OAuthScopes
import it.uni.monstertamer.iam.domain.model.RefreshToken
import java.time.Instant
import java.util.UUID

data class OAuthClient(
    val clientId: String,
    val redirectUris: Set<String>,
    val allowedScopes: Set<String>,
)

interface OAuthClientRegistry {
    fun find(clientId: String): OAuthClient?
}

data class ServiceClient(
    val clientId: String,
    val secretHash: String,
    val audience: String,
    val allowedScopes: Set<String>,
)

interface ServiceClientRegistry {
    fun find(clientId: String): ServiceClient?
}

interface AuthenticationSessionRepository {
    fun findByTokenHash(tokenHash: String): AuthenticationSession?

    fun save(session: AuthenticationSession)
}

interface AuthorizationCodeRepository {
    fun findByCodeHashForUpdate(codeHash: String): AuthorizationCode?

    fun save(code: AuthorizationCode)
}

interface RefreshTokenRepository {
    fun findByTokenHashForUpdate(tokenHash: String): RefreshToken?

    fun save(token: RefreshToken)

    fun revokeActiveFamily(familyId: UUID, revokedAt: Instant)
}

interface AuthorizationServerMetadataProvider {
    fun metadata(): AuthorizationServerMetadataResult
}

interface TokenLifetimeProvider {
    fun authenticationSessionLifetimeSeconds(): Long

    fun authorizationCodeLifetimeSeconds(): Long

    fun refreshTokenLifetimeSeconds(): Long

    fun supportedScopes(): OAuthScopes
}
