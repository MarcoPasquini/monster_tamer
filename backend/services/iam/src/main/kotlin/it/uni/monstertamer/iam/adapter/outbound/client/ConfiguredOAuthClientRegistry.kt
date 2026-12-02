package it.uni.monstertamer.iam.adapter.outbound.client

import it.uni.monstertamer.iam.application.port.outbound.OAuthClient
import it.uni.monstertamer.iam.application.port.outbound.OAuthClientRegistry
import it.uni.monstertamer.iam.config.OAuthConfiguration
import jakarta.enterprise.context.ApplicationScoped

@ApplicationScoped
class ConfiguredOAuthClientRegistry(
    private val configuration: OAuthConfiguration,
) : OAuthClientRegistry {
    override fun find(clientId: String): OAuthClient? {
        if (clientId != configuration.clientId()) {
            return null
        }
        return OAuthClient(clientId, configuration.redirectUris(), configuration.scopes())
    }
}
