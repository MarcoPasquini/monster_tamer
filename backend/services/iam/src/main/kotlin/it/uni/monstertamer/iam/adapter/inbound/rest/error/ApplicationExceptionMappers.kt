package it.uni.monstertamer.iam.adapter.inbound.rest.error

import it.uni.monstertamer.iam.application.exception.AuthenticationRequiredException
import it.uni.monstertamer.iam.application.exception.InvalidCredentialsException
import it.uni.monstertamer.iam.application.exception.UsernameAlreadyExistsException
import it.uni.monstertamer.iam.domain.exception.DomainValidationException
import jakarta.validation.ConstraintViolationException
import jakarta.ws.rs.BadRequestException
import jakarta.ws.rs.NotFoundException
import jakarta.ws.rs.core.Context
import jakarta.ws.rs.core.Response
import jakarta.ws.rs.core.UriInfo
import jakarta.ws.rs.ext.ExceptionMapper
import jakarta.ws.rs.ext.Provider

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
            "One or more request fields are invalid",
            uriInfo.path,
            fields,
        )
    }
}

@Provider
class UsernameAlreadyExistsExceptionMapper : ExceptionMapper<UsernameAlreadyExistsException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: UsernameAlreadyExistsException): Response = ProblemResponses.response(
        Response.Status.CONFLICT,
        "USERNAME_ALREADY_EXISTS",
        "Username is not available",
        exception.message.orEmpty(),
        uriInfo.path,
    )
}

@Provider
class InvalidCredentialsExceptionMapper : ExceptionMapper<InvalidCredentialsException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: InvalidCredentialsException): Response = ProblemResponses.response(
        Response.Status.UNAUTHORIZED,
        "INVALID_CREDENTIALS",
        "Authentication failed",
        "Invalid username or password",
        uriInfo.path,
    )
}

@Provider
class AuthenticationRequiredExceptionMapper : ExceptionMapper<AuthenticationRequiredException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: AuthenticationRequiredException): Response = ProblemResponses.response(
        Response.Status.UNAUTHORIZED,
        "AUTHENTICATION_REQUIRED",
        "Authentication required",
        exception.message.orEmpty(),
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
        "The request body or parameters are invalid",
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

    override fun toResponse(exception: Throwable): Response = ProblemResponses.response(
        Response.Status.INTERNAL_SERVER_ERROR,
        "INTERNAL_ERROR",
        "Internal server error",
        "The request could not be completed",
        uriInfo.path,
    )
}
