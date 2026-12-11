package it.uni.monstertamer.encounter

import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Instant
import java.util.Base64
import java.util.UUID

object TestJwtTokens {
    const val PUBLIC_KEY_PROPERTY = "encounter.test.public-key"
    const val PRIVATE_KEY_PROPERTY = "encounter.test.private-key"

    fun ensureTestKeys() {
        synchronized(System::class.java) {
            if (System.getProperty(PUBLIC_KEY_PROPERTY) == null || System.getProperty(PRIVATE_KEY_PROPERTY) == null) {
                val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(3072) }.generateKeyPair()
                System.setProperty(PUBLIC_KEY_PROPERTY, Base64.getEncoder().encodeToString(keyPair.public.encoded))
                System.setProperty(PRIVATE_KEY_PROPERTY, toPem("PRIVATE KEY", keyPair.private.encoded))
            }
        }
    }

    fun signedToken(
        playerId: UUID = UUID.randomUUID(),
        scope: String = "game:read game:write",
        issuer: String = "https://keycloak.test/realms/monster-tamer",
        audience: String = "monster-tamer-api",
        expiresAt: Instant = Instant.now().plusSeconds(600),
        subjectOverride: String? = null,
    ): String {
        ensureTestKeys()
        val now = Instant.now().minusSeconds(5)
        val sub = subjectOverride ?: playerId.toString()
        val header = base64Url("""{"alg":"RS256","typ":"at+jwt","kid":"test-key"}""")
        val payload = base64Url(
            """{"iss":"$issuer","sub":"$sub","aud":["$audience"],"client_id":"monster-tamer-web","scope":"$scope","iat":${now.epochSecond},"nbf":${now.epochSecond},"exp":${expiresAt.epochSecond},"jti":"${UUID.randomUUID()}"}""",
        )
        val encodedKey = System.getProperty(PRIVATE_KEY_PROPERTY)
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace("\\s".toRegex(), "")
        val privateKey = KeyFactory.getInstance("RSA")
            .generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(encodedKey)))
        val signingInput = "$header.$payload"
        val signature = Signature.getInstance("SHA256withRSA").apply {
            initSign(privateKey)
            update(signingInput.toByteArray(StandardCharsets.US_ASCII))
        }.sign()
        return "$signingInput.${Base64.getUrlEncoder().withoutPadding().encodeToString(signature)}"
    }

    fun tamperedToken(playerId: UUID = UUID.randomUUID()): String {
        val valid = signedToken(playerId)
        val parts = valid.split('.')
        val forgedPayload = base64Url(
            """{"iss":"https://keycloak.test/realms/monster-tamer","sub":"${UUID.randomUUID()}","aud":["monster-tamer-api"],"scope":"game:read game:write","exp":${Instant.now().plusSeconds(600).epochSecond}}""",
        )
        return "${parts[0]}.$forgedPayload.${parts[2]}"
    }

    fun algNoneToken(playerId: UUID = UUID.randomUUID()): String {
        val now = Instant.now()
        val header = base64Url("""{"alg":"none","typ":"at+jwt"}""")
        val payload = base64Url(
            """{"iss":"https://keycloak.test/realms/monster-tamer","sub":"$playerId","aud":["monster-tamer-api"],"scope":"game:read game:write","iat":${now.epochSecond},"exp":${now.plusSeconds(600).epochSecond}}""",
        )
        return "$header.$payload."
    }

    private fun toPem(type: String, encoded: ByteArray): String =
        "-----BEGIN $type-----\n" +
            Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(encoded) +
            "\n-----END $type-----"

    private fun base64Url(json: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(json.toByteArray(StandardCharsets.UTF_8))
}
