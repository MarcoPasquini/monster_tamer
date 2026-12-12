package it.uni.monstertamer.history

import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Instant
import java.util.Base64
import java.util.UUID

object TestJwtTokens {
    const val PUBLIC_KEY_PROPERTY = "history.test.public-key"
    const val PRIVATE_KEY_PROPERTY = "history.test.private-key"

    fun ensureTestKeys() {
        synchronized(System::class.java) {
            if (System.getProperty(PUBLIC_KEY_PROPERTY) == null || System.getProperty(PRIVATE_KEY_PROPERTY) == null) {
                val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(3072) }.generateKeyPair()
                System.setProperty(PUBLIC_KEY_PROPERTY, pem("PUBLIC KEY", keyPair.public.encoded))
                System.setProperty(PRIVATE_KEY_PROPERTY, pem("PRIVATE KEY", keyPair.private.encoded))
            }
        }
    }

    fun signedToken(
        playerId: UUID = UUID.randomUUID(),
        subjectOverride: String? = null,
        omitSubject: Boolean = false,
        issuer: String = "https://iam.test",
        audience: String = "monster-tamer-api",
        expiresAt: Instant = Instant.now().plusSeconds(300),
        scope: String = "game:read game:write",
        clientId: String = "monster-tamer-web",
    ): String {
        ensureTestKeys()
        val now = Instant.now()
        val header = base64("""{"alg":"RS256","typ":"at+jwt"}""")
        val subClaim = if (omitSubject) "" else """"sub":"${subjectOverride ?: playerId}","""
        val payload = base64(
            """{"iss":"$issuer",$subClaim"aud":["$audience"],"client_id":"$clientId","scope":"$scope","iat":${now.epochSecond},"nbf":${now.epochSecond},"exp":${expiresAt.epochSecond},"jti":"${UUID.randomUUID()}"}""",
        )
        val input = "$header.$payload"
        val signature = Signature.getInstance("SHA256withRSA").apply {
            initSign(privateKey())
            update(input.toByteArray(Charsets.US_ASCII))
        }.sign()
        return "$input.${Base64.getUrlEncoder().withoutPadding().encodeToString(signature)}"
    }

    fun algNoneToken(playerId: UUID = UUID.randomUUID()): String {
        val now = Instant.now()
        val header = base64("""{"alg":"none","typ":"at+jwt"}""")
        val payload = base64(
            """{"iss":"https://iam.test","sub":"$playerId","aud":["monster-tamer-api"],"scope":"game:read","iat":${now.epochSecond},"exp":${now.plusSeconds(300).epochSecond}}""",
        )
        return "$header.$payload."
    }

    fun tamperedToken(playerId: UUID = UUID.randomUUID()): String {
        val token = signedToken(playerId)
        val parts = token.split('.')
        val forgedPayload = base64(
            """{"iss":"https://iam.test","sub":"${UUID.randomUUID()}","aud":["monster-tamer-api"],"scope":"game:read","iat":${Instant.now().epochSecond},"exp":${Instant.now().plusSeconds(300).epochSecond}}""",
        )
        return "${parts[0]}.$forgedPayload.${parts[2]}"
    }

    private fun privateKey(): PrivateKey {
        val encoded = System.getProperty(PRIVATE_KEY_PROPERTY)
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace("\\s".toRegex(), "")
        return KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(encoded)))
    }

    private fun base64(value: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(Charsets.UTF_8))

    private fun pem(type: String, encoded: ByteArray): String = "-----BEGIN $type-----\n" +
        Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(encoded) +
        "\n-----END $type-----"
}
