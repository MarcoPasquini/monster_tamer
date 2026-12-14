package it.uni.monstertamer.history.adapter.inbound.rest.error

import com.fasterxml.jackson.core.JsonProcessingException
import it.uni.monstertamer.history.application.exception.HistoryEntryNotFoundException
import it.uni.monstertamer.history.application.exception.OwnershipViolationException
import it.uni.monstertamer.history.domain.exception.DomainValidationException
import it.uni.monstertamer.serviceauth.InsufficientScopeException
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
class JsonProcessingExceptionMapper : ExceptionMapper<JsonProcessingException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: JsonProcessingException): Response = ProblemResponses.response(
        Response.Status.BAD_REQUEST,
        "MALFORMED_REQUEST",
        "Malformed request",
        "The request body is not valid JSON or has invalid field types",
        uriInfo.path,
    )
}

@Provider
class OwnershipViolationExceptionMapper : ExceptionMapper<OwnershipViolationException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: OwnershipViolationException): Response = ProblemResponses.response(
        Response.Status.FORBIDDEN,
        "OWNERSHIP_VIOLATION",
        "Access denied",
        "You do not have permission to access this encounter history entry",
        uriInfo.path,
    )
}

@Provider
class HistoryEntryNotFoundExceptionMapper : ExceptionMapper<HistoryEntryNotFoundException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: HistoryEntryNotFoundException): Response = ProblemResponses.response(
        Response.Status.NOT_FOUND,
        "HISTORY_ENTRY_NOT_FOUND",
        "Encounter history entry not found",
        exception.message.orEmpty(),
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
        LOGGER.errorf(exception, "Unhandled error processing encounter history request %s", uriInfo.path)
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
