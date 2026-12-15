package it.uni.monstertamer.bff.adapter.inbound.rest.error

import it.uni.monstertamer.serviceauth.AuthConstants
import it.uni.monstertamer.serviceauth.InsufficientScopeException
import jakarta.ws.rs.BadRequestException
import jakarta.ws.rs.ForbiddenException
import jakarta.ws.rs.NotAllowedException
import jakarta.ws.rs.NotAuthorizedException
import jakarta.ws.rs.NotFoundException
import jakarta.ws.rs.core.Context
import jakarta.ws.rs.core.Response
import jakarta.ws.rs.core.UriInfo
import jakarta.ws.rs.ext.ExceptionMapper
import jakarta.ws.rs.ext.Provider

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
