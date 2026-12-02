package it.uni.monstertamer.bff.adapter.inbound.rest.error

import jakarta.ws.rs.BadRequestException
import jakarta.ws.rs.ForbiddenException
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
class ForbiddenExceptionMapper : ExceptionMapper<ForbiddenException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: ForbiddenException): Response {
        val response = ProblemResponses.response(
            Response.Status.FORBIDDEN,
            "INSUFFICIENT_SCOPE",
            "Insufficient token scope",
            "The game:read scope is required",
            uriInfo.path,
        )
        return Response.fromResponse(response)
            .header("WWW-Authenticate", "Bearer error=\"insufficient_scope\", scope=\"game:read\"")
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
