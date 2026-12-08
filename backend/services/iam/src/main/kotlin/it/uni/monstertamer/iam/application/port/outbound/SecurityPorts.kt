package it.uni.monstertamer.iam.application.port.outbound

import it.uni.monstertamer.iam.application.result.IssuedAccessToken
import it.uni.monstertamer.iam.application.result.PublicJsonWebKey
import it.uni.monstertamer.iam.domain.model.OAuthScopes
import java.time.Instant
import java.util.UUID

interface PasswordHasher {
    fun hash(password: String): String

    fun matches(password: String, hash: String): Boolean

    fun dummyMatches(password: String)
}

interface OpaqueTokenGenerator {
    fun generate(): String
}

interface TokenDigest {
    fun digest(token: String): String
}

interface CodeChallengeVerifier {
    fun matches(verifier: String, challenge: String): Boolean
}

interface TimeProvider {
    fun now(): Instant
}

interface AccessTokenIssuer {
    fun issue(accountId: UUID, clientId: String, scopes: OAuthScopes, issuedAt: Instant): IssuedAccessToken
}

interface ServiceAccessTokenIssuer {
    fun issue(clientId: String, audience: String, scopes: OAuthScopes, issuedAt: Instant): IssuedAccessToken
}

interface VerificationKeyProvider {
    fun currentKey(): PublicJsonWebKey
}
