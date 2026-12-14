package it.uni.monstertamer.catalog

import io.quarkus.test.junit.QuarkusTestProfile
import it.uni.monstertamer.serviceauth.testing.KeycloakTestTokens

class CatalogTestProfile : QuarkusTestProfile {
    override fun getConfigOverrides(): Map<String, String> {
        val testPort = System.getProperty("quarkus.http.test-port", "8081")
        return KeycloakTestTokens.oidcConfigOverrides(
            additionalAudiences = listOf("monster-catalog-internal"),
        ) + mapOf(
            "catalog.assets.base-url" to "http://localhost:$testPort/api/v1/catalog/assets",
        )
    }
}
