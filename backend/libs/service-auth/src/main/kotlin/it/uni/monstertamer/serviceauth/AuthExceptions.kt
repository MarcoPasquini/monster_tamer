package it.uni.monstertamer.serviceauth

import jakarta.ws.rs.ForbiddenException
import jakarta.ws.rs.NotAuthorizedException

class InsufficientScopeException(
    val requiredScope: String,
) : ForbiddenException("The $requiredScope scope is required")

class InvalidPlayerSubjectException(
    cause: Throwable? = null,
) : NotAuthorizedException(
    "The authenticated player subject claim is missing or not a valid UUID",
    cause,
    AuthConstants.BEARER_REALM_CHALLENGE,
)
