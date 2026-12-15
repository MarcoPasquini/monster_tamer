package it.uni.monstertamer.bff

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.core.WireMockConfiguration
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager

class WireMockUpstreamResource : QuarkusTestResourceLifecycleManager {
    private var server: WireMockServer? = null

    override fun start(): Map<String, String> {
        val wireMock = WireMockServer(WireMockConfiguration.wireMockConfig().dynamicPort())
        wireMock.start()
        server = wireMock
        instance = wireMock
        val baseUrl = wireMock.baseUrl()
        return mapOf(
            "quarkus.rest-client.player-profile.url" to baseUrl,
            "quarkus.rest-client.monster-catalog.url" to baseUrl,
            "quarkus.rest-client.collection-team.url" to baseUrl,
            "quarkus.rest-client.economy-progression.url" to baseUrl,
            "quarkus.rest-client.encounter.url" to baseUrl,
            "quarkus.rest-client.encounter-history.url" to baseUrl,
            "quarkus.rest-client.player-profile.read-timeout" to "1500",
            "quarkus.rest-client.monster-catalog.read-timeout" to "1500",
            "quarkus.rest-client.collection-team.read-timeout" to "1500",
            "quarkus.rest-client.economy-progression.read-timeout" to "1500",
            "quarkus.rest-client.encounter.read-timeout" to "1500",
            "quarkus.rest-client.encounter-history.read-timeout" to "1500",
            "bff.upstream.call-timeout" to "PT0.6S",
            "bff.upstream.overall-budget" to "PT2S",
            "bff.upstream.safe-get-max-retries" to "0",
        )
    }

    override fun stop() {
        server?.stop()
        server = null
        instance = null
    }

    companion object {
        @Volatile
        var instance: WireMockServer? = null
            private set
    }
}
