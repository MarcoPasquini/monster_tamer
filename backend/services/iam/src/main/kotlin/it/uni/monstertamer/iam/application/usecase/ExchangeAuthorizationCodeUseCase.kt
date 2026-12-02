package it.uni.monstertamer.iam.application.usecase

import it.uni.monstertamer.iam.application.exception.OAuthTokenException
import it.uni.monstertamer.iam.application.port.outbound.AccessTokenIssuer
import it.uni.monstertamer.iam.application.port.outbound.AccountRepository
import it.uni.monstertamer.iam.application.port.outbound.AuthorizationCodeRepository
import it.uni.monstertamer.iam.application.port.outbound.CodeChallengeVerifier
import it.uni.monstertamer.iam.application.port.outbound.OAuthClientRegistry
import it.uni.monstertamer.iam.application.port.outbound.OpaqueTokenGenerator
import it.uni.monstertamer.iam.application.port.outbound.RefreshTokenRepository
import it.uni.monstertamer.iam.application.port.outbound.TimeProvider
import it.uni.monstertamer.iam.application.port.outbound.TokenDigest
import it.uni.monstertamer.iam.application.port.outbound.TokenLifetimeProvider
import it.uni.monstertamer.iam.application.result.TokenSetResult
import it.uni.monstertamer.iam.domain.model.AuthorizationCode
import it.uni.monstertamer.iam.domain.model.RefreshToken
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.time.Instant
import java.util.UUID

@ApplicationScoped
class ExchangeAuthorizationCodeUseCase(
    private val clientRegistry: OAuthClientRegistry,
    private val accountRepository: AccountRepository,
    private val codeRepository: AuthorizationCodeRepository,
    private val refreshTokenRepository: RefreshTokenRepository,
    private val tokenGenerator: OpaqueTokenGenerator,
    private val tokenDigest: TokenDigest,
    private val codeChallengeVerifier: CodeChallengeVerifier,
    private val accessTokenIssuer: AccessTokenIssuer,
    private val timeProvider: TimeProvider,
    private val tokenLifetimeProvider: TokenLifetimeProvider,
) {
    @Transactional(dontRollbackOn = [OAuthTokenException::class])
    fun execute(clientId: String, codeValue: String, redirectUri: String, verifier: String): TokenSetResult {
        if (clientId.isBlank() || codeValue.isBlank() || redirectUri.isBlank() || verifier.isBlank()) {
            throw OAuthTokenException("invalid_request", "client_id, code, redirect_uri, and code_verifier are required")
        }
        if (!CODE_VERIFIER.matches(verifier)) {
            throw OAuthTokenException("invalid_grant", "Invalid authorization code or PKCE verifier")
        }
        clientRegistry.find(clientId) ?: throw OAuthTokenException("invalid_client", "Unknown OAuth client")
        val code = codeRepository.findByCodeHashForUpdate(tokenDigest.digest(codeValue))
            ?: throw OAuthTokenException("invalid_grant", "Invalid authorization code")
        val now = timeProvider.now()
        if (code.consumedAt != null) {
            code.refreshTokenFamilyId?.let { refreshTokenRepository.revokeActiveFamily(it, now) }
            throw OAuthTokenException("invalid_grant", "Authorization code was already used")
        }
        validateAndConsume(code, clientId, redirectUri, verifier, now)
        val account = accountRepository.findById(code.accountId)
        if (account == null || !account.canAuthenticate()) {
            codeRepository.save(code.consume(now, null))
            throw OAuthTokenException("invalid_grant", "Account is not active")
        }
        val familyId = UUID.randomUUID()
        codeRepository.save(code.consume(now, familyId))
        val rawRefreshToken = tokenGenerator.generate()
        refreshTokenRepository.save(
            RefreshToken(
                id = UUID.randomUUID(),
                accountId = account.id,
                clientId = clientId,
                familyId = familyId,
                tokenHash = tokenDigest.digest(rawRefreshToken),
                scopes = code.scopes,
                createdAt = now,
                expiresAt = now.plusSeconds(tokenLifetimeProvider.refreshTokenLifetimeSeconds()),
            ),
        )
        val accessToken = accessTokenIssuer.issue(account.id, clientId, code.scopes, now)
        return TokenSetResult(accessToken.value, accessToken.expiresIn, rawRefreshToken, code.scopes)
    }

    private fun validateAndConsume(
        code: AuthorizationCode,
        clientId: String,
        redirectUri: String,
        verifier: String,
        now: Instant,
    ) {
        val valid = code.clientId == clientId &&
            code.redirectUri == redirectUri &&
            code.expiresAt.isAfter(now) &&
            codeChallengeVerifier.matches(verifier, code.codeChallenge)
        if (!valid) {
            codeRepository.save(code.consume(now, null))
            throw OAuthTokenException("invalid_grant", "Invalid authorization code or PKCE verifier")
        }
    }

    companion object {
        private val CODE_VERIFIER = Regex("[A-Za-z0-9._~-]{43,128}")
    }
}
