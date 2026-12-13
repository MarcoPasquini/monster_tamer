package it.uni.monstertamer.profile.application.exception

import java.util.UUID

class InvalidPlayerSubjectException(cause: Throwable? = null) :
    RuntimeException("The access token subject must be a valid player UUID", cause)

class OwnershipViolationException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

class PlayerProfileNotFoundException(playerId: UUID) :
    RuntimeException("Player profile '$playerId' was not found")

class FriendshipNotFoundException(message: String) : RuntimeException(message)

class IdempotencyKeyReusedException(message: String) : RuntimeException(message)

class ProfileVersionConflictException(expectedVersion: Long, actualVersion: Long) :
    RuntimeException("Profile version mismatch: expected $expectedVersion, actual $actualVersion")

class UpstreamServiceUnavailableException(
    val code: String,
    override val message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

class UpstreamPermanentRejectionException(
    val statusCode: Int,
    val code: String,
    override val message: String,
) : RuntimeException(message)
