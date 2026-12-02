package it.uni.monstertamer.iam.adapter.outbound.security

import it.uni.monstertamer.iam.application.port.outbound.CodeChallengeVerifier
import it.uni.monstertamer.iam.application.port.outbound.OpaqueTokenGenerator
import it.uni.monstertamer.iam.application.port.outbound.TimeProvider
import it.uni.monstertamer.iam.application.port.outbound.TokenDigest
import jakarta.enterprise.context.ApplicationScoped
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64

@ApplicationScoped
class SecureOpaqueTokenGenerator : OpaqueTokenGenerator {
    private val secureRandom = SecureRandom()

    override fun generate(): String {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}

@ApplicationScoped
class Sha256TokenDigest : TokenDigest {
    override fun digest(token: String): String =
        MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}

@ApplicationScoped
class S256CodeChallengeVerifier : CodeChallengeVerifier {
    override fun matches(verifier: String, challenge: String): Boolean {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        val computed = Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
        return MessageDigest.isEqual(computed.toByteArray(Charsets.US_ASCII), challenge.toByteArray(Charsets.US_ASCII))
    }
}

@ApplicationScoped
class SystemTimeProvider : TimeProvider {
    override fun now(): Instant = Instant.now()
}
