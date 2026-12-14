package it.uni.monstertamer.serviceauth

import io.quarkus.test.junit.QuarkusTestProfile
import it.uni.monstertamer.serviceauth.testing.KeycloakTestTokens

class ServiceAuthTestProfile : QuarkusTestProfile {
    override fun getConfigOverrides(): Map<String, String> = KeycloakTestTokens.oidcConfigOverrides(
        additionalAudiences = listOf("collection-team-internal", "other-internal"),
    ) + mapOf(
        "quarkus.oidc-client.auth-server-url" to "http://localhost:8081",
        "quarkus.oidc-client.token-path" to "/test/oauth/token",
        "quarkus.oidc-client.client-id" to "economy-progression",
        "quarkus.oidc-client.credentials.secret" to CLIENT_SECRET,
        "quarkus.oidc-client.scopes" to "collection:read collection:write",
        "quarkus.rest-client.test-internal.url" to "http://localhost:8081",
    )

    companion object {
        const val CLIENT_SECRET = "test-only-service-client-secret"
    }
}
