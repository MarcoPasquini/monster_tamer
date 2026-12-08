package it.uni.monstertamer.iam.adapter.outbound.client

import it.uni.monstertamer.iam.application.port.outbound.ServiceClient
import it.uni.monstertamer.iam.application.port.outbound.ServiceClientRegistry
import it.uni.monstertamer.iam.config.ServiceClientsConfiguration
import jakarta.enterprise.context.ApplicationScoped

@ApplicationScoped
class ConfiguredServiceClientRegistry(
    private val configuration: ServiceClientsConfiguration,
) : ServiceClientRegistry {
    override fun find(clientId: String): ServiceClient? {
        val client = configuration.clients()[clientId] ?: return null
        require(client.audience().isNotBlank()) { "Service client $clientId must have an audience" }
        require(client.scopes().isNotEmpty()) { "Service client $clientId must have at least one scope" }
        return ServiceClient(clientId, client.secretHash(), client.audience(), client.scopes())
    }
}
