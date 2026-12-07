package it.uni.monstertamer.iam.application.usecase

import it.uni.monstertamer.iam.application.exception.OAuthAuthorizationException
import it.uni.monstertamer.iam.application.port.outbound.AccountRepository
import it.uni.monstertamer.iam.application.port.outbound.AuthenticationSessionRepository
import it.uni.monstertamer.iam.application.port.outbound.AuthorizationCodeRepository
import it.uni.monstertamer.iam.application.port.outbound.OAuthClient
import it.uni.monstertamer.iam.application.port.outbound.OAuthClientRegistry
import it.uni.monstertamer.iam.application.port.outbound.OpaqueTokenGenerator
import it.uni.monstertamer.iam.application.port.outbound.TimeProvider
import it.uni.monstertamer.iam.application.port.outbound.TokenDigest
import it.uni.monstertamer.iam.application.port.outbound.TokenLifetimeProvider
import it.uni.monstertamer.iam.application.result.AuthorizationResult
import it.uni.monstertamer.iam.domain.exception.DomainValidationException
import it.uni.monstertamer.iam.domain.model.AuthorizationCode
import it.uni.monstertamer.iam.domain.model.OAuthScopes
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.util.UUID

@ApplicationScoped
class AuthorizeAccountUseCase(
    private val clientRegistry: OAuthClientRegistry,
    private val accountRepository: AccountRepository,
    private val sessionRepository: AuthenticationSessionRepository,
    private val codeRepository: AuthorizationCodeRepository,
    private val tokenGenerator: OpaqueTokenGenerator,
    private val tokenDigest: TokenDigest,
    private val timeProvider: TimeProvider,
    private val tokenLifetimeProvider: TokenLifetimeProvider,
) {
    @Transactional
    fun execute(
        responseType: String?,
        clientId: String?,
        redirectUri: String?,
        state: String?,
        scope: String?,
        codeChallenge: String?,
        codeChallengeMethod: String?,
        sessionToken: String?,
    ): AuthorizationResult {
        val client = clientId?.let(clientRegistry::find)
            ?: throw OAuthAuthorizationException("unauthorized_client", "Unknown OAuth client")
        if (redirectUri == null || redirectUri !in client.redirectUris) {
            throw OAuthAuthorizationException("invalid_request", "Invalid redirect_uri")
        }
        if (responseType != "code") {
            throw authorizationError("unsupported_response_type", "Only response_type=code is supported", client, redirectUri, state)
        }
        if (state.isNullOrBlank() || state.length > 512) {
            throw authorizationError("invalid_request", "A valid state value is required", client, redirectUri, state)
        }
        if (codeChallengeMethod != "S256" || codeChallenge == null || !CODE_CHALLENGE.matches(codeChallenge)) {
            throw authorizationError("invalid_request", "PKCE with S256 is required", client, redirectUri, state)
        }
        val scopes = try {
            OAuthScopes.parse(scope.orEmpty())
        } catch (_: DomainValidationException) {
            throw authorizationError("invalid_scope", "Invalid scope", client, redirectUri, state)
        }
        if (!client.allowedScopes.containsAll(scopes.values)) {
            throw authorizationError("invalid_scope", "Requested scope is not allowed", client, redirectUri, state)
        }
        if (sessionToken.isNullOrBlank()) {
            throw authorizationError(
                "login_required",
                "A valid IAM session is required",
                client,
                redirectUri,
                state,
            )
        }
        val session = sessionRepository.findByTokenHash(tokenDigest.digest(sessionToken))
        val now = timeProvider.now()
        if (session == null || !session.isActive(now)) {
            throw authorizationError(
                "login_required",
                "A valid IAM session is required",
                client,
                redirectUri,
                state,
            )
        }
        val account = accountRepository.findById(session.accountId)
        if (account == null || !account.canAuthenticate()) {
            throw authorizationError(
                "login_required",
                "A valid IAM session is required",
                client,
                redirectUri,
                state,
            )
        }
        val rawCode = tokenGenerator.generate()
        codeRepository.save(
            AuthorizationCode(
                id = UUID.randomUUID(),
                accountId = account.id,
                clientId = client.clientId,
                redirectUri = redirectUri,
                scopes = scopes,
                codeChallenge = codeChallenge,
                codeHash = tokenDigest.digest(rawCode),
                createdAt = now,
                expiresAt = now.plusSeconds(tokenLifetimeProvider.authorizationCodeLifetimeSeconds()),
            ),
        )
        return AuthorizationResult(rawCode, redirectUri, state)
    }

    private fun authorizationError(
        error: String,
        description: String,
        client: OAuthClient,
        redirectUri: String,
        state: String?,
    ) = OAuthAuthorizationException(error, description, redirectUri, state)

    companion object {
        private val CODE_CHALLENGE = Regex("[A-Za-z0-9_-]{43}")
    }
}
