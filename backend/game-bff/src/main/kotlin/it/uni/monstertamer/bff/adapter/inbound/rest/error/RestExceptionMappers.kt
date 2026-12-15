package it.uni.monstertamer.bff.adapter.inbound.rest.error

import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.exc.MismatchedInputException
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException
import it.uni.monstertamer.bff.application.exception.UpstreamAuthenticationException
import it.uni.monstertamer.bff.application.exception.UpstreamAuthorizationException
import it.uni.monstertamer.bff.application.exception.UpstreamBadGatewayException
import it.uni.monstertamer.bff.application.exception.UpstreamServiceUnavailableException
import it.uni.monstertamer.bff.application.exception.UpstreamTimeoutException
import it.uni.monstertamer.bff.domain.exception.BffValidationException
import it.uni.monstertamer.serviceauth.AuthConstants
import it.uni.monstertamer.serviceauth.InsufficientScopeException
import it.uni.monstertamer.serviceauth.InvalidPlayerSubjectException
import jakarta.annotation.Priority
import jakarta.ws.rs.BadRequestException
import jakarta.ws.rs.ForbiddenException
import jakarta.ws.rs.NotAllowedException
import jakarta.ws.rs.NotAuthorizedException
import jakarta.ws.rs.NotFoundException
import jakarta.ws.rs.Priorities
import jakarta.ws.rs.core.Context
import jakarta.ws.rs.core.Response
import jakarta.ws.rs.core.UriInfo
import jakarta.ws.rs.ext.ExceptionMapper
import jakarta.ws.rs.ext.Provider
import org.jboss.logging.Logger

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
class NotAllowedExceptionMapper : ExceptionMapper<NotAllowedException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: NotAllowedException): Response {
        val response = ProblemResponses.response(
            Response.Status.METHOD_NOT_ALLOWED,
            "METHOD_NOT_ALLOWED",
            "Method not allowed",
            "The HTTP method is not supported for this endpoint",
            uriInfo.path,
        )
        val allowHeader = exception.response?.getHeaderString("Allow")
        return if (!allowHeader.isNullOrBlank()) {
            Response.fromResponse(response)
                .header("Allow", allowHeader)
                .build()
        } else {
            response
        }
    }
}

@Provider
class BffValidationExceptionMapper : ExceptionMapper<BffValidationException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: BffValidationException): Response = ProblemResponses.response(
        Response.Status.BAD_REQUEST,
        "VALIDATION_FAILED",
        "Request validation failed",
        exception.message,
        uriInfo.path,
        fieldErrors = mapOf(exception.field to exception.message),
    )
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
        "The request body is not valid JSON",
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
            .header("WWW-Authenticate", AuthConstants.BEARER_REALM_CHALLENGE)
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
            .header("WWW-Authenticate", AuthConstants.BEARER_REALM_CHALLENGE)
            .build()
    }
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
class UpstreamAuthenticationExceptionMapper : ExceptionMapper<UpstreamAuthenticationException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: UpstreamAuthenticationException): Response {
        val response = ProblemResponses.response(
            Response.Status.UNAUTHORIZED,
            exception.code,
            "Authentication required",
            exception.detail,
            uriInfo.path,
            correlationId = exception.correlationId,
        )
        val challenge = exception.wwwAuthenticate?.takeIf(String::isNotBlank)
            ?: AuthConstants.BEARER_REALM_CHALLENGE
        return Response.fromResponse(response)
            .header("WWW-Authenticate", challenge)
            .build()
    }
}

@Provider
class UpstreamAuthorizationExceptionMapper : ExceptionMapper<UpstreamAuthorizationException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: UpstreamAuthorizationException): Response {
        val response = ProblemResponses.response(
            Response.Status.FORBIDDEN,
            exception.code,
            "Access denied",
            exception.detail,
            uriInfo.path,
            correlationId = exception.correlationId,
        )
        return if (!exception.wwwAuthenticate.isNullOrBlank()) {
            Response.fromResponse(response)
                .header("WWW-Authenticate", exception.wwwAuthenticate)
                .build()
        } else {
            response
        }
    }
}

@Provider
class UpstreamBadGatewayExceptionMapper : ExceptionMapper<UpstreamBadGatewayException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: UpstreamBadGatewayException): Response = ProblemResponses.response(
        Response.Status.BAD_GATEWAY,
        exception.code,
        "Bad gateway",
        exception.detail,
        uriInfo.path,
        correlationId = exception.correlationId,
    )
}

@Provider
class UpstreamServiceUnavailableExceptionMapper : ExceptionMapper<UpstreamServiceUnavailableException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: UpstreamServiceUnavailableException): Response = ProblemResponses.response(
        Response.Status.SERVICE_UNAVAILABLE,
        exception.code,
        "Service unavailable",
        exception.detail,
        uriInfo.path,
        correlationId = exception.correlationId,
    )
}

@Provider
class UpstreamTimeoutExceptionMapper : ExceptionMapper<UpstreamTimeoutException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: UpstreamTimeoutException): Response = ProblemResponses.response(
        Response.Status.GATEWAY_TIMEOUT,
        exception.code,
        "Gateway timeout",
        exception.detail,
        uriInfo.path,
        correlationId = exception.correlationId,
    )
}

@Provider
class UnexpectedExceptionMapper : ExceptionMapper<Throwable> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: Throwable): Response {
        LOGGER.errorf(exception, "Unhandled error processing game-bff request %s", uriInfo.path)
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
