package it.uni.monstertamer.bff

import io.quarkus.test.junit.QuarkusTestProfile
import java.security.KeyPairGenerator
import java.util.Base64

class BffTestProfile : QuarkusTestProfile {
    override fun getConfigOverrides(): Map<String, String> {
        synchronized(System::class.java) {
            if (System.getProperty("bff.test.public-key") == null) {
                System.setProperty("bff.test.public-key", publicKeyPem)
                System.setProperty("bff.test.private-key", privateKeyPem)
            }
        }
        return mapOf(
            "quarkus.keycloak.devservices.enabled" to "false",
            "quarkus.oidc.public-key" to System.getProperty("bff.test.public-key"),
        )
    }

    companion object {
        private val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(3072) }.generateKeyPair()
        private val publicKeyPem = Base64.getEncoder().encodeToString(keyPair.public.encoded)
        private val privateKeyPem = pem("PRIVATE KEY", keyPair.private.encoded)

        private fun pem(type: String, encoded: ByteArray): String = "-----BEGIN $type-----\n" +
            Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(encoded) +
            "\n-----END $type-----"
    }
}
