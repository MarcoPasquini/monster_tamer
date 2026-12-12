package it.uni.monstertamer.serviceauth

import io.quarkus.test.junit.QuarkusTestProfile
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Instant
import java.util.Base64
import java.util.UUID

class ServiceAuthTestProfile : QuarkusTestProfile {
    override fun getConfigOverrides(): Map<String, String> {
        synchronized(System::class.java) {
            if (System.getProperty("service-auth.test.public-key") == null) {
                System.setProperty("service-auth.test.public-key", publicKeyPem)
                System.setProperty("service-auth.test.private-key", privateKeyPem)
            }
        }
        return mapOf(
            "quarkus.keycloak.devservices.enabled" to "false",
            "quarkus.log.category.\"io.quarkus.oidc.runtime.OidcProvider\".level" to "OFF",
            "quarkus.oidc.public-key" to System.getProperty("service-auth.test.public-key"),
            "quarkus.oidc.token.issuer" to "https://keycloak.test/realms/monster-tamer",
            "quarkus.oidc.token.audience" to "monster-tamer-api,collection-team-internal,other-internal",
            "quarkus.oidc-client.auth-server-url" to "http://localhost:8081",
            "quarkus.oidc-client.discovery-enabled" to "false",
            "quarkus.oidc-client.token-path" to "/test/oauth/token",
            "quarkus.oidc-client.client-id" to "economy-progression",
            "quarkus.oidc-client.credentials.secret" to ServiceAuthTestTokens.CLIENT_SECRET,
            "quarkus.oidc-client.scopes" to "encounter-consequences:apply",
            "quarkus.oidc-client.early-tokens-acquisition" to "false",
            "quarkus.rest-client.test-internal.url" to "http://localhost:8081",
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

object ServiceAuthTestTokens {
    const val CLIENT_SECRET = "test-only-service-client-secret"

    fun token(
        subject: String = UUID.randomUUID().toString(),
        clientId: String = "economy-progression",
        audience: String = "collection-team-internal",
        scope: String = "encounter-consequences:apply",
        expiresAt: Instant = Instant.now().plusSeconds(300),
    ): String {
        val now = Instant.now()
        val header = base64("""{"alg":"RS256","typ":"at+jwt","kid":"test-key"}""")
        val payload = base64(
            """{"iss":"https://keycloak.test/realms/monster-tamer","sub":"$subject","aud":["$audience"],"client_id":"$clientId","scope":"$scope","iat":${now.epochSecond},"nbf":${now.epochSecond},"exp":${expiresAt.epochSecond},"jti":"${UUID.randomUUID()}"}""",
        )
        val input = "$header.$payload"
        val signature = Signature.getInstance("SHA256withRSA").apply {
            initSign(testPrivateKey())
            update(input.toByteArray(Charsets.US_ASCII))
        }.sign()
        return "$input.${Base64.getUrlEncoder().withoutPadding().encodeToString(signature)}"
    }

    private fun testPrivateKey() = System.getProperty("service-auth.test.private-key")
        .replace("-----BEGIN PRIVATE KEY-----", "")
        .replace("-----END PRIVATE KEY-----", "")
        .replace("\\s".toRegex(), "")
        .let { encoded ->
            KeyFactory.getInstance("RSA").generatePrivate(
                PKCS8EncodedKeySpec(Base64.getDecoder().decode(encoded)),
            )
        }

    private fun base64(value: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(Charsets.UTF_8))
}
