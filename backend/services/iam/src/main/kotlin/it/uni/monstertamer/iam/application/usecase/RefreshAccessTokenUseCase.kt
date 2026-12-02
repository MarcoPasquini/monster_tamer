package it.uni.monstertamer.iam.application.usecase

import it.uni.monstertamer.iam.application.exception.OAuthTokenException
import it.uni.monstertamer.iam.application.port.outbound.AccessTokenIssuer
import it.uni.monstertamer.iam.application.port.outbound.AccountRepository
import it.uni.monstertamer.iam.application.port.outbound.OAuthClientRegistry
import it.uni.monstertamer.iam.application.port.outbound.OpaqueTokenGenerator
import it.uni.monstertamer.iam.application.port.outbound.RefreshTokenRepository
import it.uni.monstertamer.iam.application.port.outbound.TimeProvider
import it.uni.monstertamer.iam.application.port.outbound.TokenDigest
import it.uni.monstertamer.iam.application.port.outbound.TokenLifetimeProvider
import it.uni.monstertamer.iam.application.result.TokenSetResult
import it.uni.monstertamer.iam.domain.exception.DomainValidationException
import it.uni.monstertamer.iam.domain.model.OAuthScopes
import it.uni.monstertamer.iam.domain.model.RefreshToken
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.util.UUID

@ApplicationScoped
class RefreshAccessTokenUseCase(
    private val clientRegistry: OAuthClientRegistry,
    private val accountRepository: AccountRepository,
    private val refreshTokenRepository: RefreshTokenRepository,
    private val tokenGenerator: OpaqueTokenGenerator,
    private val tokenDigest: TokenDigest,
    private val accessTokenIssuer: AccessTokenIssuer,
    private val timeProvider: TimeProvider,
    private val tokenLifetimeProvider: TokenLifetimeProvider,
) {
    @Transactional(dontRollbackOn = [OAuthTokenException::class])
    fun execute(clientId: String, rawRefreshToken: String, requestedScope: String?): TokenSetResult {
        if (clientId.isBlank() || rawRefreshToken.isBlank()) {
            throw OAuthTokenException("invalid_request", "client_id and refresh_token are required")
        }
        val client = clientRegistry.find(clientId) ?: throw OAuthTokenException("invalid_client", "Unknown OAuth client")
        val current = refreshTokenRepository.findByTokenHashForUpdate(tokenDigest.digest(rawRefreshToken))
            ?: throw OAuthTokenException("invalid_grant", "Invalid refresh token")
        val now = timeProvider.now()
        if (current.wasReused()) {
            refreshTokenRepository.revokeActiveFamily(current.familyId, now)
            throw OAuthTokenException("invalid_grant", "Refresh token was already used or revoked")
        }
        if (current.isExpired(now) || current.clientId != clientId) {
            throw OAuthTokenException("invalid_grant", "Invalid refresh token")
        }
        val account = accountRepository.findById(current.accountId)
        if (account == null || !account.canAuthenticate()) {
            throw OAuthTokenException("invalid_grant", "Account is not active")
        }
        val scopes = requestedScopes(requestedScope, current)
        if (!client.allowedScopes.containsAll(scopes.values)) {
            throw OAuthTokenException("invalid_scope", "Requested scope is not allowed")
        }
        refreshTokenRepository.save(current.rotate(now))
        val replacement = tokenGenerator.generate()
        refreshTokenRepository.save(
            RefreshToken(
                id = UUID.randomUUID(),
                accountId = current.accountId,
                clientId = current.clientId,
                familyId = current.familyId,
                tokenHash = tokenDigest.digest(replacement),
                scopes = scopes,
                createdAt = now,
                expiresAt = now.plusSeconds(tokenLifetimeProvider.refreshTokenLifetimeSeconds()),
            ),
        )
        val accessToken = accessTokenIssuer.issue(current.accountId, current.clientId, scopes, now)
        return TokenSetResult(accessToken.value, accessToken.expiresIn, replacement, scopes)
    }

    private fun requestedScopes(requestedScope: String?, current: RefreshToken): OAuthScopes {
        if (requestedScope == null) {
            return current.scopes
        }
        val requested = try {
            OAuthScopes.parse(requestedScope)
        } catch (_: DomainValidationException) {
            throw OAuthTokenException("invalid_scope", "Invalid scope")
        }
        if (!current.scopes.containsAll(requested)) {
            throw OAuthTokenException("invalid_scope", "Cannot expand refresh-token scope")
        }
        return requested
    }
}
