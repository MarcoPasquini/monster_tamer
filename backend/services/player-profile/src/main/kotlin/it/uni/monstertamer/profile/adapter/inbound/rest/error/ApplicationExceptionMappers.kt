package it.uni.monstertamer.profile.adapter.inbound.rest.error

import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.exc.MismatchedInputException
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException
import it.uni.monstertamer.profile.application.exception.FriendshipNotFoundException
import it.uni.monstertamer.profile.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.profile.application.exception.InvalidPlayerSubjectException
import it.uni.monstertamer.profile.application.exception.OwnershipViolationException
import it.uni.monstertamer.profile.application.exception.PlayerProfileNotFoundException
import it.uni.monstertamer.profile.application.exception.ProfileVersionConflictException
import it.uni.monstertamer.profile.application.exception.UpstreamPermanentRejectionException
import it.uni.monstertamer.profile.application.exception.UpstreamScopeInsufficientException
import it.uni.monstertamer.profile.application.exception.UpstreamServiceUnavailableException
import it.uni.monstertamer.profile.domain.exception.DomainConflictException
import it.uni.monstertamer.profile.domain.exception.DomainRuleException
import it.uni.monstertamer.profile.domain.exception.DomainValidationException
import jakarta.annotation.Priority
import jakarta.validation.ConstraintViolationException
import jakarta.ws.rs.BadRequestException
import jakarta.ws.rs.ForbiddenException
import jakarta.ws.rs.NotAuthorizedException
import jakarta.ws.rs.NotFoundException
import jakarta.ws.rs.Priorities
import jakarta.ws.rs.WebApplicationException
import jakarta.ws.rs.core.Context
import jakarta.ws.rs.core.Response
import jakarta.ws.rs.core.UriInfo
import jakarta.ws.rs.ext.ExceptionMapper
import jakarta.ws.rs.ext.Provider
import org.jboss.logging.Logger

@Provider
class DomainValidationExceptionMapper : ExceptionMapper<DomainValidationException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: DomainValidationException): Response = ProblemResponses.response(
        Response.Status.BAD_REQUEST,
        "VALIDATION_FAILED",
        "Request validation failed",
        exception.message,
        uriInfo.path,
        exception.field?.let { mapOf(it to exception.message) },
    )
}

@Provider
class DomainRuleExceptionMapper : ExceptionMapper<DomainRuleException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: DomainRuleException): Response = ProblemResponses.response(
        HTTP_UNPROCESSABLE_ENTITY,
        exception.code,
        "Business rule violation",
        exception.message,
        uriInfo.path,
    )

    companion object {
        private const val HTTP_UNPROCESSABLE_ENTITY = 422
    }
}

@Provider
class DomainConflictExceptionMapper : ExceptionMapper<DomainConflictException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: DomainConflictException): Response = ProblemResponses.response(
        Response.Status.CONFLICT,
        exception.code,
        "State conflict",
        exception.message,
        uriInfo.path,
    )
}

@Provider
class ConstraintViolationExceptionMapper : ExceptionMapper<ConstraintViolationException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: ConstraintViolationException): Response {
        val fields = exception.constraintViolations.associate {
            it.propertyPath.toString().substringAfterLast('.') to it.message
        }
        return ProblemResponses.response(
            Response.Status.BAD_REQUEST,
            "VALIDATION_FAILED",
            "Request validation failed",
            "One or more request parameters are invalid",
            uriInfo.path,
            fields,
        )
    }
}

@Provider
@Priority(Priorities.USER - 100)
class UnrecognizedPropertyExceptionMapper : ExceptionMapper<UnrecognizedPropertyException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: UnrecognizedPropertyException): Response = ProblemResponses.response(
        Response.Status.BAD_REQUEST,
        "MALFORMED_REQUEST",
        "Malformed request",
        "The request body contains an unsupported field",
        uriInfo.path,
    )
}

@Provider
@Priority(Priorities.USER - 100)
class MismatchedInputExceptionMapper : ExceptionMapper<MismatchedInputException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: MismatchedInputException): Response = ProblemResponses.response(
        Response.Status.BAD_REQUEST,
        "MALFORMED_REQUEST",
        "Malformed request",
        "The request body has invalid field types",
        uriInfo.path,
    )
}

@Provider
@Priority(Priorities.USER - 100)
class JsonProcessingExceptionMapper : ExceptionMapper<JsonProcessingException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: JsonProcessingException): Response = ProblemResponses.response(
        Response.Status.BAD_REQUEST,
        "MALFORMED_REQUEST",
        "Malformed request",
        "The request body is not valid JSON or contains unsupported fields",
        uriInfo.path,
    )
}

@Provider
class InvalidPlayerSubjectExceptionMapper : ExceptionMapper<InvalidPlayerSubjectException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: InvalidPlayerSubjectException): Response {
        val response = ProblemResponses.response(
            Response.Status.UNAUTHORIZED,
            "UNAUTHORIZED",
            "Authentication required",
            exception.message.orEmpty(),
            uriInfo.path,
        )
        return Response.fromResponse(response)
            .header("WWW-Authenticate", "Bearer")
            .build()
    }
}

@Provider
class OwnershipViolationExceptionMapper : ExceptionMapper<OwnershipViolationException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: OwnershipViolationException): Response = ProblemResponses.response(
        Response.Status.FORBIDDEN,
        "OWNERSHIP_VIOLATION",
        "Access denied",
        exception.message ?: "You do not have permission to access or modify this resource",
        uriInfo.path,
    )
}

@Provider
class PlayerProfileNotFoundExceptionMapper : ExceptionMapper<PlayerProfileNotFoundException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: PlayerProfileNotFoundException): Response = ProblemResponses.response(
        Response.Status.NOT_FOUND,
        "PLAYER_NOT_FOUND",
        "Player not found",
        exception.message.orEmpty(),
        uriInfo.path,
    )
}

@Provider
class FriendshipNotFoundExceptionMapper : ExceptionMapper<FriendshipNotFoundException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: FriendshipNotFoundException): Response = ProblemResponses.response(
        Response.Status.NOT_FOUND,
        "FRIENDSHIP_NOT_FOUND",
        "Friendship not found",
        exception.message.orEmpty(),
        uriInfo.path,
    )
}

@Provider
class IdempotencyKeyReusedExceptionMapper : ExceptionMapper<IdempotencyKeyReusedException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: IdempotencyKeyReusedException): Response = ProblemResponses.response(
        Response.Status.CONFLICT,
        "IDEMPOTENCY_KEY_REUSED",
        "Idempotency key conflict",
        exception.message.orEmpty(),
        uriInfo.path,
    )
}

@Provider
class ProfileVersionConflictExceptionMapper : ExceptionMapper<ProfileVersionConflictException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: ProfileVersionConflictException): Response = ProblemResponses.response(
        Response.Status.CONFLICT,
        "PROFILE_VERSION_CONFLICT",
        "Profile version conflict",
        exception.message.orEmpty(),
        uriInfo.path,
    )
}

@Provider
class UpstreamServiceUnavailableExceptionMapper : ExceptionMapper<UpstreamServiceUnavailableException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: UpstreamServiceUnavailableException): Response {
        LOGGER.warnf(
            "Upstream service unavailable during request %s: %s",
            uriInfo.path,
            exception.message,
        )
        return ProblemResponses.response(
            Response.Status.SERVICE_UNAVAILABLE,
            exception.code,
            "Upstream service unavailable",
            exception.message,
            uriInfo.path,
        )
    }

    companion object {
        private val LOGGER = Logger.getLogger(UpstreamServiceUnavailableExceptionMapper::class.java)
    }
}

@Provider
class UpstreamScopeInsufficientExceptionMapper : ExceptionMapper<UpstreamScopeInsufficientException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: UpstreamScopeInsufficientException): Response {
        val response = ProblemResponses.response(
            Response.Status.FORBIDDEN,
            "INSUFFICIENT_SCOPE",
            "Insufficient token scope",
            exception.message,
            uriInfo.path,
        )
        return Response.fromResponse(response)
            .header("WWW-Authenticate", "Bearer error=\"insufficient_scope\", scope=\"${exception.requiredScope}\"")
            .build()
    }
}

@Provider
class UpstreamPermanentRejectionExceptionMapper : ExceptionMapper<UpstreamPermanentRejectionException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: UpstreamPermanentRejectionException): Response = ProblemResponses.response(
        exception.statusCode,
        exception.code,
        "Initialization rejected",
        exception.message,
        uriInfo.path,
    )
}

@Provider
class NotAuthorizedExceptionMapper : ExceptionMapper<NotAuthorizedException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: NotAuthorizedException): Response {
        val response = ProblemResponses.response(
            Response.Status.UNAUTHORIZED,
            "UNAUTHORIZED",
            "Authentication required",
            "A valid bearer access token is required",
            uriInfo.path,
        )
        return Response.fromResponse(response)
            .header("WWW-Authenticate", "Bearer")
            .build()
    }
}

@Provider
class InsufficientScopeExceptionMapper : ExceptionMapper<InsufficientScopeException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: InsufficientScopeException): Response {
        val response = ProblemResponses.response(
            Response.Status.FORBIDDEN,
            "INSUFFICIENT_SCOPE",
            "Insufficient token scope",
            "The ${exception.requiredScope} scope is required",
            uriInfo.path,
        )
        return Response.fromResponse(response)
            .header("WWW-Authenticate", "Bearer error=\"insufficient_scope\", scope=\"${exception.requiredScope}\"")
            .build()
    }
}

@Provider
class ForbiddenExceptionMapper : ExceptionMapper<ForbiddenException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: ForbiddenException): Response = ProblemResponses.response(
        Response.Status.FORBIDDEN,
        "FORBIDDEN",
        "Access denied",
        exception.message ?: "Access to the requested resource is forbidden",
        uriInfo.path,
    )
}

@Provider
class BadRequestExceptionMapper : ExceptionMapper<BadRequestException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: BadRequestException): Response = ProblemResponses.response(
        Response.Status.BAD_REQUEST,
        "MALFORMED_REQUEST",
        "Malformed request",
        "The request parameters are invalid",
        uriInfo.path,
    )
}

@Provider
class NotFoundExceptionMapper : ExceptionMapper<NotFoundException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: NotFoundException): Response = ProblemResponses.response(
        Response.Status.NOT_FOUND,
        "RESOURCE_NOT_FOUND",
        "Resource not found",
        "The requested API resource does not exist",
        uriInfo.path,
    )
}

@Provider
class WebApplicationExceptionMapper : ExceptionMapper<WebApplicationException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: WebApplicationException): Response {
        val statusCode = exception.response?.status ?: HTTP_INTERNAL_ERROR
        return when (statusCode) {
            HTTP_BAD_REQUEST -> ProblemResponses.response(
                HTTP_BAD_REQUEST,
                "MALFORMED_REQUEST",
                "Malformed request",
                "The request parameters are invalid",
                uriInfo.path,
            )
            HTTP_NOT_FOUND -> ProblemResponses.response(
                HTTP_NOT_FOUND,
                "RESOURCE_NOT_FOUND",
                "Resource not found",
                "The requested API resource does not exist",
                uriInfo.path,
            )
            HTTP_METHOD_NOT_ALLOWED -> ProblemResponses.response(
                HTTP_METHOD_NOT_ALLOWED,
                "METHOD_NOT_ALLOWED",
                "Method not allowed",
                "The HTTP method is not supported for this endpoint",
                uriInfo.path,
            )
            HTTP_UNSUPPORTED_MEDIA_TYPE -> ProblemResponses.response(
                HTTP_UNSUPPORTED_MEDIA_TYPE,
                "UNSUPPORTED_MEDIA_TYPE",
                "Unsupported media type",
                "The request Content-Type is not supported",
                uriInfo.path,
            )
            else -> ProblemResponses.response(
                statusCode,
                "HTTP_$statusCode",
                "Request error",
                "The request could not be completed",
                uriInfo.path,
            )
        }
    }

    companion object {
        private const val HTTP_BAD_REQUEST = 400
        private const val HTTP_NOT_FOUND = 404
        private const val HTTP_METHOD_NOT_ALLOWED = 405
        private const val HTTP_UNSUPPORTED_MEDIA_TYPE = 415
        private const val HTTP_INTERNAL_ERROR = 500
    }
}

@Provider
class UnexpectedExceptionMapper : ExceptionMapper<Throwable> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: Throwable): Response {
        LOGGER.errorf(exception, "Unhandled error processing player profile request %s", uriInfo.path)
        return ProblemResponses.response(
            Response.Status.INTERNAL_SERVER_ERROR,
            "INTERNAL_ERROR",
            "Internal server error",
            "The request could not be completed",
            uriInfo.path,
        )
    }

    companion object {
        private val LOGGER = Logger.getLogger(UnexpectedExceptionMapper::class.java)
    }
}
