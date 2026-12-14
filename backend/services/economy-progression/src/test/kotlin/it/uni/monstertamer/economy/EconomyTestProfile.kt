package it.uni.monstertamer.economy

import io.quarkus.test.junit.QuarkusTestProfile
import it.uni.monstertamer.serviceauth.testing.KeycloakTestTokens

open class EconomyTestProfile : QuarkusTestProfile {
    override fun getConfigOverrides(): Map<String, String> = KeycloakTestTokens.oidcConfigOverrides(
        additionalAudiences = listOf("economy-progression-internal"),
    ) + mapOf(
        "economy.game-timezone" to "UTC",
        "economy.healing.rules-version" to "test-v1",
        "economy.healing.base.price-coins" to "100",
        "economy.healing.base.heal-amount-hp" to "25",
        "economy.healing.pro.price-coins" to "200",
        "economy.healing.pro.heal-amount-hp" to "50",
        "economy.healing.ultra.price-coins" to "375",
        "economy.healing.ultra.heal-amount-hp" to "100",
        "economy.upgrade.rules-version" to "test-upgrade-v1",
        "economy.upgrade.base-price-coins" to "500",
        "economy.upgrade.price-increment-coins" to "150",
        "quarkus.rest-client.collection-team.url" to "http://localhost:9999",
        "quarkus.oidc-client.auth-server-url" to "http://localhost:9998",
        "quarkus.oidc-client.credentials.secret" to "test-only-economy-client-secret",
    )
}
