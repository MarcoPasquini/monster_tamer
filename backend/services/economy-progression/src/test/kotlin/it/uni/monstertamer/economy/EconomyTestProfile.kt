package it.uni.monstertamer.economy

import io.quarkus.test.junit.QuarkusTestProfile
import java.security.KeyPairGenerator
import java.util.Base64

open class EconomyTestProfile : QuarkusTestProfile {
    override fun getConfigOverrides(): Map<String, String> {
        ensureTestKeys()
        return mapOf(
            "mp.jwt.verify.publickey" to System.getProperty(PUBLIC_KEY_PROPERTY),
            "mp.jwt.verify.issuer" to "https://iam.test",
            "mp.jwt.verify.audiences" to "monster-tamer-api,economy-progression-internal",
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

    companion object {
        const val PUBLIC_KEY_PROPERTY = "economy.test.public-key"
        const val PRIVATE_KEY_PROPERTY = "economy.test.private-key"

        fun ensureTestKeys() {
            synchronized(System::class.java) {
                if (System.getProperty(PUBLIC_KEY_PROPERTY) == null || System.getProperty(PRIVATE_KEY_PROPERTY) == null) {
                    val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(3072) }.generateKeyPair()
                    System.setProperty(PUBLIC_KEY_PROPERTY, pem("PUBLIC KEY", keyPair.public.encoded))
                    System.setProperty(PRIVATE_KEY_PROPERTY, pem("PRIVATE KEY", keyPair.private.encoded))
                }
            }
        }

        private fun pem(type: String, encoded: ByteArray): String = "-----BEGIN $type-----\n" +
            Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(encoded) +
            "\n-----END $type-----"
    }
}
