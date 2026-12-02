package it.uni.monstertamer.iam.adapter.outbound.security

import it.uni.monstertamer.iam.config.SecurityConfiguration
import jakarta.annotation.PostConstruct
import jakarta.enterprise.context.ApplicationScoped
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.interfaces.RSAPrivateCrtKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.RSAPublicKeySpec
import java.util.Base64

@ApplicationScoped
class RsaKeyManager(
    private val configuration: SecurityConfiguration,
) {
    private lateinit var signingKey: PrivateKey
    private lateinit var verificationKey: PublicKey
    private lateinit var currentKeyId: String

    fun privateKey(): PrivateKey = signingKey

    fun publicKey(): PublicKey = verificationKey

    fun keyId(): String = currentKeyId

    @PostConstruct
    fun initialize() {
        val configuredLocation = configuration.signingKeyLocation().filter { it.isNotBlank() }
        val loadedPrivateKey = if (configuredLocation.isPresent) {
            loadPrivateKey(configuredLocation.get())
        } else if (configuration.allowEphemeralKeys()) {
            generateKeyPair()
        } else {
            throw IllegalStateException("iam.security.signing-key-location is required")
        }
        signingKey = loadedPrivateKey
        verificationKey = derivePublicKey(loadedPrivateKey)
        currentKeyId = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(MessageDigest.getInstance("SHA-256").digest(verificationKey.encoded))
            .take(22)
    }

    private fun loadPrivateKey(location: String): PrivateKey {
        val pem = Files.readString(Path.of(location))
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace("\\s".toRegex(), "")
        return KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem)))
    }

    private fun generateKeyPair(): PrivateKey {
        val generator = KeyPairGenerator.getInstance("RSA")
        generator.initialize(3072)
        return generator.generateKeyPair().private
    }

    private fun derivePublicKey(privateKey: PrivateKey): PublicKey {
        val rsa = privateKey as RSAPrivateCrtKey
        return KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(rsa.modulus, rsa.publicExponent))
    }
}
