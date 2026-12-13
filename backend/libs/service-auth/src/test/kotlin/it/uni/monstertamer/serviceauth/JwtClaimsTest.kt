package it.uni.monstertamer.serviceauth

import io.smallrye.config.PropertiesConfigSource
import io.smallrye.config.SmallRyeConfigBuilder
import org.eclipse.microprofile.jwt.JsonWebToken
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

class JwtClaimsTest {
    @Test
    fun `extracts player id username scopes and client id from verified claims`() {
        val playerId = UUID.randomUUID()
        val token = FakeJsonWebToken(
            subjectValue = playerId.toString(),
            claims = mapOf(
                "scope" to "openid  game:read   game:write ",
                "client_id" to "monster-tamer-web",
                "preferred_username" to "  misty_water  ",
            ),
        )

        val player = JwtClaims.requirePlayer(token)
        assertEquals(playerId, player.playerId)
        assertEquals("misty_water", player.username)
        assertEquals(setOf("openid", "game:read", "game:write"), player.scopes)
        assertEquals("monster-tamer-web", JwtClaims.clientId(token))
    }

    @Test
    fun `handles missing optional claims cleanly`() {
        val playerId = UUID.randomUUID()
        val token = FakeJsonWebToken(subjectValue = playerId.toString())

        val player = JwtClaims.requirePlayer(token)
        assertEquals(playerId, player.playerId)
        assertNull(player.username)
        assertTrue(player.scopes.isEmpty())
        assertNull(JwtClaims.clientId(token))
    }

    @Test
    fun `rejects missing blank and non-uuid subject claims`() {
        assertThrows(InvalidPlayerSubjectException::class.java) {
            JwtClaims.requirePlayerId(FakeJsonWebToken(subjectValue = null))
        }
        assertThrows(InvalidPlayerSubjectException::class.java) {
            JwtClaims.requirePlayerId(FakeJsonWebToken(subjectValue = "   "))
        }
        assertThrows(InvalidPlayerSubjectException::class.java) {
            JwtClaims.requirePlayerId(FakeJsonWebToken(subjectValue = "not-a-uuid"))
        }
    }

    @Test
    fun `oidc client config interceptor matches default and named client properties cleanly`() {
        val interceptor = KeycloakOidcClientConfigInterceptor()
        assertEquals(
            "quarkus.oidc-client" to "token-path",
            interceptor.splitClientProperty("quarkus.oidc-client.token-path"),
        )
        assertEquals(
            "quarkus.oidc-client" to "credentials.secret",
            interceptor.splitClientProperty("quarkus.oidc-client.credentials.secret"),
        )
        assertEquals(
            "quarkus.oidc-client.economy-progression" to "auth-server-url",
            interceptor.splitClientProperty("quarkus.oidc-client.economy-progression.auth-server-url"),
        )
        assertEquals(
            "quarkus.oidc-client.economy-progression" to "credentials.secret",
            interceptor.splitClientProperty("quarkus.oidc-client.economy-progression.credentials.secret"),
        )
        assertNull(interceptor.splitClientProperty("quarkus.oidc-client.scopes"))
        assertEquals(
            "quarkus.oidc-client",
            interceptor.extractClientPrefixForClientId("quarkus.oidc-client.client-id"),
        )
        assertEquals(
            "quarkus.oidc-client.economy-progression",
            interceptor.extractClientPrefixForClientId("quarkus.oidc-client.economy-progression.client-id"),
        )
        assertNull(interceptor.extractClientPrefixForClientId("quarkus.oidc-client.token-path"))
    }

    @Test
    fun `smallrye config expands expressions and honors profile overrides for configured oidc clients only`() {
        val configWithClients = SmallRyeConfigBuilder()
            .addDefaultInterceptors()
            .withProfile("prod")
            .withSources(
                PropertiesConfigSource(
                    mapOf(
                        "KEYCLOAK_AUTH_SERVER_URL" to "https://keycloak:8443/realms/monster-tamer",
                        "KEYCLOAK_SERVICE_CLIENT_SECRET" to "super-secret-value",
                        "quarkus.oidc-client.client-id" to "player-profile",
                        "quarkus.oidc-client.economy-progression.client-id" to "player-profile",
                        "%prod.quarkus.oidc-client.connection-timeout" to "PT5S",
                    ),
                    "test-source",
                    250,
                ),
            )
            .withInterceptorFactories(KeycloakOidcClientConfigInterceptorFactory())
            .build()

        assertEquals(
            "https://keycloak:8443/realms/monster-tamer",
            configWithClients.getValue("quarkus.oidc-client.auth-server-url", String::class.java),
        )
        assertEquals(
            "super-secret-value",
            configWithClients.getValue("quarkus.oidc-client.credentials.secret", String::class.java),
        )
        assertEquals(
            "/protocol/openid-connect/token",
            configWithClients.getValue("quarkus.oidc-client.token-path", String::class.java),
        )
        assertEquals(
            "PT5S",
            configWithClients.getValue("quarkus.oidc-client.connection-timeout", String::class.java),
        )
        assertEquals(
            "https://keycloak:8443/realms/monster-tamer",
            configWithClients.getValue("quarkus.oidc-client.economy-progression.auth-server-url", String::class.java),
        )
        assertEquals(
            "super-secret-value",
            configWithClients.getValue("quarkus.oidc-client.economy-progression.credentials.secret", String::class.java),
        )
        assertFalse(
            configWithClients.getOptionalValue("quarkus.oidc-client.unconfigured.auth-server-url", String::class.java).isPresent,
        )

        val configWithoutClients = SmallRyeConfigBuilder()
            .addDefaultInterceptors()
            .withProfile("test")
            .withSources(
                PropertiesConfigSource(
                    mapOf("KEYCLOAK_AUTH_SERVER_URL" to "https://keycloak:8443/realms/monster-tamer"),
                    "empty-source",
                    250,
                ),
            )
            .withInterceptorFactories(KeycloakOidcClientConfigInterceptorFactory())
            .build()

        assertFalse(
            configWithoutClients.getOptionalValue("quarkus.oidc-client.auth-server-url", String::class.java).isPresent,
        )
        assertFalse(
            configWithoutClients.getOptionalValue("quarkus.oidc-client.token-path", String::class.java).isPresent,
        )
    }

    private class FakeJsonWebToken(
        private val subjectValue: String?,
        private val groupsValue: Set<String> = emptySet(),
        private val claims: Map<String, Any> = emptyMap(),
    ) : JsonWebToken {
        override fun getName(): String? = subjectValue
        override fun getSubject(): String? = subjectValue
        override fun getGroups(): Set<String> = groupsValue
        override fun getClaimNames(): Set<String> = claims.keys

        @Suppress("UNCHECKED_CAST")
        override fun <T : Any?> getClaim(claimName: String?): T? = claims[claimName] as T?
    }
}
