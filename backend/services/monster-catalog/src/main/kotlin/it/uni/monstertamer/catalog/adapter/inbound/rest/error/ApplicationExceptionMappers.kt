package it.uni.monstertamer.catalog.adapter.inbound.rest.error

import it.uni.monstertamer.catalog.application.exception.AbilityNotFoundException
import it.uni.monstertamer.catalog.application.exception.SpeciesNotFoundException
import it.uni.monstertamer.catalog.domain.exception.DomainValidationException
import it.uni.monstertamer.serviceauth.InsufficientScopeException
import jakarta.validation.ConstraintViolationException
import jakarta.ws.rs.BadRequestException
import jakarta.ws.rs.ForbiddenException
import jakarta.ws.rs.NotAuthorizedException
import jakarta.ws.rs.NotFoundException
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
        exception.message.orEmpty(),
        uriInfo.path,
        exception.field?.let { mapOf(it to exception.message.orEmpty()) },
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
class SpeciesNotFoundExceptionMapper : ExceptionMapper<SpeciesNotFoundException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: SpeciesNotFoundException): Response = ProblemResponses.response(
        Response.Status.NOT_FOUND,
        "SPECIES_NOT_FOUND",
        "Species not found",
        exception.message.orEmpty(),
        uriInfo.path,
    )
}

@Provider
class AbilityNotFoundExceptionMapper : ExceptionMapper<AbilityNotFoundException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: AbilityNotFoundException): Response = ProblemResponses.response(
        Response.Status.NOT_FOUND,
        "ABILITY_NOT_FOUND",
        "Ability not found",
        exception.message.orEmpty(),
        uriInfo.path,
    )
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
            "AUTHENTICATION_REQUIRED",
            "Authentication required",
            "A valid access token is required",
            uriInfo.path,
        )
        return Response.fromResponse(response)
            .header("WWW-Authenticate", "Bearer realm=\"monster-tamer\"")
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
class UnexpectedExceptionMapper : ExceptionMapper<Throwable> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: Throwable): Response {
        LOGGER.errorf(exception, "Unhandled error processing catalog request %s", uriInfo.path)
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
