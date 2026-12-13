package it.uni.monstertamer.iam.application.result

import it.uni.monstertamer.iam.domain.model.OAuthScopes
import java.time.Instant
import java.util.UUID

data class AccountResult(
    val id: UUID,
    val username: String,
)

data class AccountSearchResult(
    val accounts: List<AccountResult>,
    val totalCount: Long,
)

data class LoginResult(
    val sessionToken: String,
    val expiresAt: Instant,
    val maxAgeSeconds: Long,
)

data class AuthorizationResult(
    val code: String,
    val redirectUri: String,
    val state: String,
)

data class IssuedAccessToken(
    val value: String,
    val expiresIn: Long,
)

data class TokenSetResult(
    val accessToken: String,
    val expiresIn: Long,
    val refreshToken: String?,
    val scopes: OAuthScopes,
)

data class PublicJsonWebKey(
    val keyId: String,
    val modulus: String,
    val exponent: String,
)

data class AuthorizationServerMetadataResult(
    val issuer: String,
    val authorizationEndpoint: String,
    val tokenEndpoint: String,
    val jwksUri: String,
    val scopes: Set<String>,
)
