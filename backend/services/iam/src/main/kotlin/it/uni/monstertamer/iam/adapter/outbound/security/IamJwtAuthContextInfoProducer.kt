package it.uni.monstertamer.iam.adapter.outbound.security

import io.smallrye.jwt.algorithm.SignatureAlgorithm
import io.smallrye.jwt.auth.principal.JWTAuthContextInfo
import it.uni.monstertamer.iam.config.SecurityConfiguration
import jakarta.annotation.Priority
import jakarta.enterprise.context.ApplicationScoped
import jakarta.enterprise.inject.Alternative
import jakarta.enterprise.inject.Produces

@ApplicationScoped
class IamJwtAuthContextInfoProducer(
    private val keyManager: RsaKeyManager,
    private val securityConfiguration: SecurityConfiguration,
) {
    @Produces
    @Alternative
    @Priority(1)
    @ApplicationScoped
    fun jwtAuthContextInfo(): JWTAuthContextInfo = JWTAuthContextInfo(
        keyManager.publicKey(),
        securityConfiguration.issuer(),
    ).apply {
        expectedAudience = setOf(securityConfiguration.internalAudience())
        signatureAlgorithm = setOf(SignatureAlgorithm.RS256)
    }
}
