package it.uni.monstertamer.profile

import java.security.KeyFactory
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Instant
import java.util.Base64
import java.util.UUID

object TestJwtTokens {
    fun sign(
        subject: String? = UUID.randomUUID().toString(),
        issuer: String = "https://iam.test",
        audience: String = "monster-tamer-api",
        expiresAt: Instant = Instant.now().plusSeconds(300),
        scope: String = "game:read game:write",
        clientId: String = "monster-tamer-web",
    ): String {
        PlayerProfileTestProfile.ensureTestKeys()
        val now = Instant.now()
        val header = base64("""{"alg":"RS256","typ":"at+jwt"}""")
        val subClaim = if (subject != null) """"sub":"$subject",""" else ""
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

    fun signService(
        clientId: String = "player-profile",
        scope: String = "collection:write",
        audience: String = "collection-team-internal",
        issuer: String = "https://iam.test",
        expiresAt: Instant = Instant.now().plusSeconds(300),
    ): String = sign(
        subject = clientId,
        issuer = issuer,
        audience = audience,
        expiresAt = expiresAt,
        scope = scope,
        clientId = clientId,
    )

    fun tamper(token: String): String {
        val parts = token.split('.')
        return "${base64("""{"alg":"RS256","typ":"JWT"}""")}.${parts[1]}.${parts[2]}"
    }

    private fun privateKey(): PrivateKey {
        val encoded = System.getProperty(PlayerProfileTestProfile.PRIVATE_KEY_PROPERTY)
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace("\\s".toRegex(), "")
        return KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(encoded)))
    }

    private fun base64(value: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(Charsets.UTF_8))
}
