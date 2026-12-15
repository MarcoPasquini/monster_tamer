package it.uni.monstertamer.bff

import io.quarkus.test.junit.QuarkusTestProfile
import it.uni.monstertamer.serviceauth.testing.KeycloakTestTokens

class BffTestProfile : QuarkusTestProfile {
    override fun getConfigOverrides(): Map<String, String> = KeycloakTestTokens.oidcConfigOverrides()

    override fun testResources(): List<QuarkusTestProfile.TestResourceEntry> = listOf(
        QuarkusTestProfile.TestResourceEntry(WireMockUpstreamResource::class.java),
    )
}
