package it.uni.monstertamer.catalog

import io.quarkus.test.junit.QuarkusTestProfile
import java.security.KeyPairGenerator
import java.util.Base64

class CatalogTestProfile : QuarkusTestProfile {
    override fun getConfigOverrides(): Map<String, String> {
        ensureTestKeys()
        val testPort = System.getProperty("quarkus.http.test-port", "8081")
        return mapOf(
            "quarkus.keycloak.devservices.enabled" to "false",
            "quarkus.oidc.public-key" to System.getProperty(PUBLIC_KEY_PROPERTY),
            "quarkus.oidc.token.issuer" to "https://keycloak.test/realms/monster-tamer",
            "quarkus.oidc.token.audience" to "monster-tamer-api,monster-catalog-internal",
            "catalog.assets.base-url" to "http://localhost:$testPort/api/v1/catalog/assets",
        )
    }

    companion object {
        const val PUBLIC_KEY_PROPERTY = "catalog.test.public-key"
        const val PRIVATE_KEY_PROPERTY = "catalog.test.private-key"

        fun ensureTestKeys() {
            synchronized(System::class.java) {
                if (System.getProperty(PUBLIC_KEY_PROPERTY) == null || System.getProperty(PRIVATE_KEY_PROPERTY) == null) {
                    val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(3072) }.generateKeyPair()
                    System.setProperty(PUBLIC_KEY_PROPERTY, Base64.getEncoder().encodeToString(keyPair.public.encoded))
                    System.setProperty(PRIVATE_KEY_PROPERTY, pem("PRIVATE KEY", keyPair.private.encoded))
                }
            }
        }

        private fun pem(type: String, encoded: ByteArray): String = "-----BEGIN $type-----\n" +
            Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(encoded) +
            "\n-----END $type-----"
    }
}
