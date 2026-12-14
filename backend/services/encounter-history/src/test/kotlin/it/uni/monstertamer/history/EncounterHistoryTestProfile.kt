package it.uni.monstertamer.history

import io.quarkus.test.junit.QuarkusTestProfile
import it.uni.monstertamer.serviceauth.testing.KeycloakTestTokens

open class EncounterHistoryTestProfile : QuarkusTestProfile {
    override fun getConfigOverrides(): Map<String, String> = KeycloakTestTokens.oidcConfigOverrides() + mapOf(
        "history.rabbitmq.consumer-enabled" to "false",
        "history.rabbitmq.password" to "test-only-password",
    )
}
