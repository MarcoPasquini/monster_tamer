package it.uni.monstertamer.serviceauth.testing

import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Instant
import java.util.Base64
import java.util.UUID

/**
 * Reusable RS256 test keypair and Keycloak-shaped JWT builder shared via the `service-auth`
 * test-jar across backend module tests and packaged integration tests.
 */
object KeycloakTestTokens {
    const val DEFAULT_ISSUER = "https://keycloak.test/realms/monster-tamer"
    const val DEFAULT_USER_AUDIENCE = "monster-tamer-api"
    const val DEFAULT_USER_CLIENT_ID = "monster-tamer-web"
    const val PUBLIC_KEY_PROPERTY = "monstertamer.auth.test.public-key"
    const val PRIVATE_KEY_PROPERTY = "monstertamer.auth.test.private-key"

    fun ensureTestKeys() {
        synchronized(KeycloakTestTokens::class.java) {
            if (System.getProperty(PUBLIC_KEY_PROPERTY) == null || System.getProperty(PRIVATE_KEY_PROPERTY) == null) {
                val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(3072) }.generateKeyPair()
                System.setProperty(PUBLIC_KEY_PROPERTY, Base64.getEncoder().encodeToString(keyPair.public.encoded))
                System.setProperty(PRIVATE_KEY_PROPERTY, toPem("PRIVATE KEY", keyPair.private.encoded))
            }
        }
    }

    fun publicKeyBase64(): String {
        ensureTestKeys()
        return System.getProperty(PUBLIC_KEY_PROPERTY)
    }

    fun oidcConfigOverrides(
        additionalAudiences: List<String> = emptyList(),
        issuer: String = DEFAULT_ISSUER,
        userAudience: String = DEFAULT_USER_AUDIENCE,
    ): Map<String, String> {
        val audiences = (listOf(userAudience) + additionalAudiences).distinct().joinToString(",")
        return mapOf(
            "quarkus.keycloak.devservices.enabled" to "false",
            "quarkus.oidc.devservices.enabled" to "false",
            "quarkus.oidc.discovery-enabled" to "false",
            "quarkus.oidc.public-key" to publicKeyBase64(),
            "quarkus.oidc.token.issuer" to issuer,
            "quarkus.oidc.token.audience" to audiences,
            "monstertamer.auth.user-audience" to userAudience,
        )
    }

    fun userToken(
        playerId: UUID = UUID.randomUUID(),
        subject: String? = playerId.toString(),
        username: String? = subject?.let { "tamer-${it.take(8)}" },
        scope: String = "game:read game:write",
        issuer: String = DEFAULT_ISSUER,
        audience: String = DEFAULT_USER_AUDIENCE,
        clientId: String = DEFAULT_USER_CLIENT_ID,
        expiresAt: Instant = Instant.now().plusSeconds(300),
        issuedAt: Instant = Instant.now().minusSeconds(5),
    ): String {
        val extraClaims = buildList {
            if (username != null) {
                add(""""preferred_username":"${escapeJson(username)}"""")
            }
        }
        return signJwt(
            issuer = issuer,
            subject = subject,
            audiences = listOf(audience),
            clientId = clientId,
            scope = scope,
            issuedAt = issuedAt,
            expiresAt = expiresAt,
            extraClaims = extraClaims,
        )
    }

    fun serviceToken(
        clientId: String,
        audience: String,
        scope: String,
        subject: String = UUID.randomUUID().toString(),
        issuer: String = DEFAULT_ISSUER,
        expiresAt: Instant = Instant.now().plusSeconds(300),
        issuedAt: Instant = Instant.now().minusSeconds(5),
    ): String = signJwt(
        issuer = issuer,
        subject = subject,
        audiences = listOf(audience),
        clientId = clientId,
        scope = scope,
        issuedAt = issuedAt,
        expiresAt = expiresAt,
    )

    fun tamperedToken(
        playerId: UUID = UUID.randomUUID(),
        issuer: String = DEFAULT_ISSUER,
        audience: String = DEFAULT_USER_AUDIENCE,
        scope: String = "game:read game:write",
    ): String {
        val valid = userToken(playerId = playerId, issuer = issuer, audience = audience, scope = scope)
        val parts = valid.split('.')
        val now = Instant.now()
        val forgedPayload = base64Url(
            """{"iss":"${escapeJson(issuer)}","sub":"${UUID.randomUUID()}","aud":["${escapeJson(audience)}"],"client_id":"$DEFAULT_USER_CLIENT_ID","scope":"${escapeJson(scope)}","iat":${now.epochSecond},"nbf":${now.epochSecond},"exp":${now.plusSeconds(300).epochSecond},"jti":"${UUID.randomUUID()}"}""",
        )
        return "${parts[0]}.$forgedPayload.${parts[2]}"
    }

    fun algNoneToken(
        playerId: UUID = UUID.randomUUID(),
        issuer: String = DEFAULT_ISSUER,
        audience: String = DEFAULT_USER_AUDIENCE,
        scope: String = "game:read game:write",
    ): String {
        val now = Instant.now()
        val header = base64Url("""{"alg":"none","typ":"JWT"}""")
        val payload = base64Url(
            """{"iss":"${escapeJson(issuer)}","sub":"$playerId","aud":["${escapeJson(audience)}"],"client_id":"$DEFAULT_USER_CLIENT_ID","scope":"${escapeJson(scope)}","iat":${now.epochSecond},"nbf":${now.epochSecond},"exp":${now.plusSeconds(300).epochSecond},"jti":"${UUID.randomUUID()}"}""",
        )
        return "$header.$payload."
    }

    private fun signJwt(
        issuer: String,
        subject: String?,
        audiences: List<String>,
        clientId: String,
        scope: String,
        issuedAt: Instant,
        expiresAt: Instant,
        extraClaims: List<String> = emptyList(),
    ): String {
        ensureTestKeys()
        val header = base64Url("""{"alg":"RS256","typ":"JWT","kid":"test-key"}""")
        val audiencesJson = audiences.joinToString(",") { "\"${escapeJson(it)}\"" }
        val baseClaims = mutableListOf(
            """"iss":"${escapeJson(issuer)}"""",
        )
        if (subject != null) {
            baseClaims.add(""""sub":"${escapeJson(subject)}"""")
        }
        baseClaims.addAll(
            listOf(
                """"aud":[$audiencesJson]""",
                """"client_id":"${escapeJson(clientId)}"""",
                """"scope":"${escapeJson(scope)}"""",
                """"iat":${issuedAt.epochSecond}""",
                """"nbf":${issuedAt.epochSecond}""",
                """"exp":${expiresAt.epochSecond}""",
                """"jti":"${UUID.randomUUID()}"""",
            ),
        )
        baseClaims.addAll(extraClaims)
        val payload = base64Url("{${baseClaims.joinToString(",")}}")
        val signingInput = "$header.$payload"
        val signature = Signature.getInstance("SHA256withRSA").apply {
            initSign(privateKey())
            update(signingInput.toByteArray(StandardCharsets.US_ASCII))
        }.sign()
        return "$signingInput.${Base64.getUrlEncoder().withoutPadding().encodeToString(signature)}"
    }

    private fun privateKey(): PrivateKey {
        val encoded = System.getProperty(PRIVATE_KEY_PROPERTY)
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace("\\s".toRegex(), "")
        return KeyFactory.getInstance("RSA")
            .generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(encoded)))
    }

    private fun toPem(type: String, encoded: ByteArray): String = "-----BEGIN $type-----\n" +
        Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(encoded) +
        "\n-----END $type-----"

    private fun base64Url(value: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(StandardCharsets.UTF_8))

    private fun escapeJson(value: String): String = value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
}
