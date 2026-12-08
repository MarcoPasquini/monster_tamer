package it.uni.monstertamer.iam.application.usecase

import it.uni.monstertamer.iam.application.exception.OAuthTokenException
import it.uni.monstertamer.iam.application.port.outbound.PasswordHasher
import it.uni.monstertamer.iam.application.port.outbound.ServiceAccessTokenIssuer
import it.uni.monstertamer.iam.application.port.outbound.ServiceClientRegistry
import it.uni.monstertamer.iam.application.port.outbound.TimeProvider
import it.uni.monstertamer.iam.application.result.TokenSetResult
import it.uni.monstertamer.iam.domain.exception.DomainValidationException
import it.uni.monstertamer.iam.domain.model.OAuthScopes
import jakarta.enterprise.context.ApplicationScoped

@ApplicationScoped
class IssueServiceTokenUseCase(
    private val clientRegistry: ServiceClientRegistry,
    private val passwordHasher: PasswordHasher,
    private val accessTokenIssuer: ServiceAccessTokenIssuer,
    private val timeProvider: TimeProvider,
) {
    fun execute(clientId: String?, clientSecret: String?, requestedScope: String?): TokenSetResult {
        if (clientId.isNullOrBlank() || clientSecret.isNullOrBlank()) {
            throw invalidClient()
        }
        val client = clientRegistry.find(clientId)
        if (client == null) {
            passwordHasher.dummyMatches(clientSecret)
            throw invalidClient()
        }
        if (!passwordHasher.matches(clientSecret, client.secretHash)) {
            throw invalidClient()
        }
        val scopes = requestedScopes(requestedScope, client.allowedScopes)
        if (!client.allowedScopes.containsAll(scopes.values)) {
            throw OAuthTokenException("invalid_scope", "Requested scope is not allowed")
        }
        val token = accessTokenIssuer.issue(client.clientId, client.audience, scopes, timeProvider.now())
        return TokenSetResult(token.value, token.expiresIn, null, scopes)
    }

    private fun requestedScopes(requestedScope: String?, allowedScopes: Set<String>): OAuthScopes {
        if (requestedScope == null) {
            return OAuthScopes.parse(allowedScopes.joinToString(" "))
        }
        return try {
            OAuthScopes.parse(requestedScope)
        } catch (_: DomainValidationException) {
            throw OAuthTokenException("invalid_scope", "Invalid scope")
        }
    }

    private fun invalidClient() = OAuthTokenException(
        "invalid_client",
        "Client authentication failed",
        authenticationRequired = true,
    )
}
