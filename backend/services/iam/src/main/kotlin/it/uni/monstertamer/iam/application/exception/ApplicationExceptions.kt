package it.uni.monstertamer.iam.application.exception

class UsernameAlreadyExistsException : RuntimeException("Username is already registered")

class AccountNotFoundException : RuntimeException("Account not found")

class InvalidCredentialsException : RuntimeException("Invalid username or password")

class OAuthAuthorizationException(
    val error: String,
    val description: String,
    val redirectUri: String? = null,
    val state: String? = null,
) : RuntimeException(description)

class OAuthTokenException(
    val error: String,
    val description: String,
    val authenticationRequired: Boolean = false,
) : RuntimeException(description)
