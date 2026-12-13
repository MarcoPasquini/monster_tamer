package it.uni.monstertamer.iam.adapter.inbound.rest.dto

import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.annotation.JsonProperty
import jakarta.validation.constraints.NotBlank

class RegisterAccountRequest {
    @NotBlank
    var username: String? = null

    @NotBlank
    var password: String? = null
}

class LoginRequest {
    @NotBlank
    var username: String? = null

    @NotBlank
    var password: String? = null
}

class LogoutRequest {
    @JsonProperty("refresh_token")
    var refreshToken: String? = null
}

data class AccountResponse(
    val id: String,
    val username: String,
)

data class AccountSearchResponse(
    val accounts: List<AccountResponse>,
    val totalCount: Long,
)

class BatchAccountLookupRequest {
    var accountIds: List<String>? = null
}

data class BatchAccountLookupResponse(
    val accounts: List<AccountResponse>,
)

@JsonInclude(JsonInclude.Include.NON_NULL)
data class TokenResponse(
    @JsonProperty("access_token") val accessToken: String,
    @JsonProperty("token_type") val tokenType: String = "Bearer",
    @JsonProperty("expires_in") val expiresIn: Long,
    @JsonProperty("refresh_token") val refreshToken: String?,
    val scope: String,
)

data class OAuthErrorResponse(
    val error: String,
    @JsonProperty("error_description") val errorDescription: String,
)

data class JsonWebKeyResponse(
    val kty: String = "RSA",
    val use: String = "sig",
    val alg: String = "RS256",
    val kid: String,
    val n: String,
    val e: String,
)

data class JsonWebKeySetResponse(
    val keys: List<JsonWebKeyResponse>,
)

data class AuthorizationServerMetadataResponse(
    val issuer: String,
    @JsonProperty("authorization_endpoint") val authorizationEndpoint: String,
    @JsonProperty("token_endpoint") val tokenEndpoint: String,
    @JsonProperty("jwks_uri") val jwksUri: String,
    @JsonProperty("response_types_supported") val responseTypesSupported: List<String> = listOf("code"),
    @JsonProperty("grant_types_supported") val grantTypesSupported: List<String> = listOf(
        "authorization_code",
        "refresh_token",
        "client_credentials",
    ),
    @JsonProperty("token_endpoint_auth_methods_supported") val tokenEndpointAuthMethodsSupported: List<String> = listOf(
        "none",
        "client_secret_basic",
    ),
    @JsonProperty("code_challenge_methods_supported") val codeChallengeMethodsSupported: List<String> = listOf("S256"),
    @JsonProperty("scopes_supported") val scopesSupported: Set<String>,
)
