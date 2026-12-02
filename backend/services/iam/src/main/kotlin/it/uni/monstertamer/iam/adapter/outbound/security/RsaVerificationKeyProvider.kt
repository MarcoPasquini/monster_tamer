package it.uni.monstertamer.iam.adapter.outbound.security

import it.uni.monstertamer.iam.application.port.outbound.VerificationKeyProvider
import it.uni.monstertamer.iam.application.result.PublicJsonWebKey
import jakarta.enterprise.context.ApplicationScoped
import java.security.interfaces.RSAPublicKey
import java.util.Base64

@ApplicationScoped
class RsaVerificationKeyProvider(
    private val keyManager: RsaKeyManager,
) : VerificationKeyProvider {
    override fun currentKey(): PublicJsonWebKey {
        val publicKey = keyManager.publicKey() as RSAPublicKey
        return PublicJsonWebKey(
            keyId = keyManager.keyId(),
            modulus = unsigned(publicKey.modulus.toByteArray()),
            exponent = unsigned(publicKey.publicExponent.toByteArray()),
        )
    }

    private fun unsigned(bytes: ByteArray): String {
        val value = if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value)
    }
}
