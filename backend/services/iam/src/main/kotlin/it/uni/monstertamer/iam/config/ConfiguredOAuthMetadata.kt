package it.uni.monstertamer.iam.config

import it.uni.monstertamer.iam.application.port.outbound.AuthorizationServerMetadataProvider
import it.uni.monstertamer.iam.application.port.outbound.TokenLifetimeProvider
import it.uni.monstertamer.iam.application.result.AuthorizationServerMetadataResult
import it.uni.monstertamer.iam.domain.model.OAuthScopes
import jakarta.enterprise.context.ApplicationScoped

@ApplicationScoped
class ConfiguredOAuthMetadata(
    private val securityConfiguration: SecurityConfiguration,
    private val oauthConfiguration: OAuthConfiguration,
    private val serviceClientsConfiguration: ServiceClientsConfiguration,
) : AuthorizationServerMetadataProvider, TokenLifetimeProvider {
    override fun metadata(): AuthorizationServerMetadataResult {
        val issuer = securityConfiguration.issuer().removeSuffix("/")
        return AuthorizationServerMetadataResult(
            issuer = issuer,
            authorizationEndpoint = "$issuer/oauth2/authorize",
            tokenEndpoint = "$issuer/oauth2/token",
            jwksUri = "$issuer/.well-known/jwks.json",
            scopes = oauthConfiguration.scopes() + serviceClientsConfiguration.clients().values.flatMap { it.scopes() },
        )
    }

    override fun authenticationSessionLifetimeSeconds(): Long = securityConfiguration.authenticationSessionTtl().seconds

    override fun authorizationCodeLifetimeSeconds(): Long = securityConfiguration.authorizationCodeTtl().seconds

    override fun refreshTokenLifetimeSeconds(): Long = securityConfiguration.refreshTokenTtl().seconds

    override fun supportedScopes(): OAuthScopes = OAuthScopes.parse(oauthConfiguration.scopes().joinToString(" "))
}
