package it.uni.monstertamer.iam.adapter.outbound.security

import io.smallrye.jwt.algorithm.SignatureAlgorithm
import io.smallrye.jwt.build.Jwt
import it.uni.monstertamer.iam.application.port.outbound.AccessTokenIssuer
import it.uni.monstertamer.iam.application.result.IssuedAccessToken
import it.uni.monstertamer.iam.config.SecurityConfiguration
import it.uni.monstertamer.iam.domain.model.OAuthScopes
import jakarta.enterprise.context.ApplicationScoped
import java.time.Instant
import java.util.UUID

@ApplicationScoped
class SmallRyeAccessTokenIssuer(
    private val keyManager: RsaKeyManager,
    private val configuration: SecurityConfiguration,
) : AccessTokenIssuer {
    override fun issue(accountId: UUID, clientId: String, scopes: OAuthScopes, issuedAt: Instant): IssuedAccessToken {
        val expiresAt = issuedAt.plus(configuration.accessTokenTtl())
        val token = Jwt.issuer(configuration.issuer())
            .subject(accountId.toString())
            .audience(setOf(configuration.audience()))
            .claim("client_id", clientId)
            .claim("scope", scopes.asString())
            .claim("jti", UUID.randomUUID().toString())
            .issuedAt(issuedAt.epochSecond)
            .claim("nbf", issuedAt.epochSecond)
            .expiresAt(expiresAt.epochSecond)
            .jws()
            .header("typ", "at+jwt")
            .keyId(keyManager.keyId())
            .algorithm(SignatureAlgorithm.RS256)
            .sign(keyManager.privateKey())
        return IssuedAccessToken(token, configuration.accessTokenTtl().seconds)
    }
}
