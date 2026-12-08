package it.uni.monstertamer.iam.adapter.outbound.security

import io.smallrye.jwt.algorithm.SignatureAlgorithm
import io.smallrye.jwt.build.Jwt
import it.uni.monstertamer.iam.application.port.outbound.AccessTokenIssuer
import it.uni.monstertamer.iam.application.port.outbound.ServiceAccessTokenIssuer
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
) : AccessTokenIssuer, ServiceAccessTokenIssuer {
    override fun issue(accountId: UUID, clientId: String, scopes: OAuthScopes, issuedAt: Instant): IssuedAccessToken =
        issue(accountId.toString(), clientId, configuration.audience(), scopes, issuedAt, configuration.accessTokenTtl().seconds)

    override fun issue(
        clientId: String,
        audience: String,
        scopes: OAuthScopes,
        issuedAt: Instant,
    ): IssuedAccessToken =
        issue(clientId, clientId, audience, scopes, issuedAt, configuration.serviceAccessTokenTtl().seconds)

    private fun issue(
        subject: String,
        clientId: String,
        audience: String,
        scopes: OAuthScopes,
        issuedAt: Instant,
        lifetimeSeconds: Long,
    ): IssuedAccessToken {
        val expiresAt = issuedAt.plusSeconds(lifetimeSeconds)
        val token = Jwt.issuer(configuration.issuer())
            .subject(subject)
            .audience(setOf(audience))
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
        return IssuedAccessToken(token, lifetimeSeconds)
    }
}
