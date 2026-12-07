package it.uni.monstertamer.economy.adapter.inbound.rest.error

import it.uni.monstertamer.economy.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.economy.application.exception.InvalidIdempotencyKeyException
import it.uni.monstertamer.economy.application.exception.InvalidPlayerSubjectException
import jakarta.ws.rs.ForbiddenException
import jakarta.ws.rs.core.Context
import jakarta.ws.rs.core.Response
import jakarta.ws.rs.core.UriInfo
import jakarta.ws.rs.ext.ExceptionMapper
import jakarta.ws.rs.ext.Provider

@Provider
class InvalidIdempotencyKeyExceptionMapper : ExceptionMapper<InvalidIdempotencyKeyException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: InvalidIdempotencyKeyException): Response = ProblemResponses.response(
        status = Response.Status.BAD_REQUEST,
        code = "INVALID_IDEMPOTENCY_KEY",
        title = "Invalid idempotency key",
        detail = "Provide an Idempotency-Key containing 1 to 128 ASCII letters, digits, or . _ ~ - characters",
        path = uriInfo.path,
        fieldErrors = mapOf("Idempotency-Key" to exception.message.orEmpty()),
    )
}

@Provider
class IdempotencyKeyReusedExceptionMapper : ExceptionMapper<IdempotencyKeyReusedException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: IdempotencyKeyReusedException): Response = ProblemResponses.response(
        status = Response.Status.CONFLICT,
        code = "IDEMPOTENCY_KEY_REUSED",
        title = "Idempotency key reused",
        detail = exception.message.orEmpty(),
        path = uriInfo.path,
    )
}

@Provider
class InsufficientScopeExceptionMapper : ExceptionMapper<InsufficientScopeException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: InsufficientScopeException): Response {
        val response = ProblemResponses.response(
            status = Response.Status.FORBIDDEN,
            code = "INSUFFICIENT_SCOPE",
            title = "Insufficient token scope",
            detail = "The ${exception.requiredScope} scope is required",
            path = uriInfo.path,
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
        status = Response.Status.FORBIDDEN,
        code = "FORBIDDEN",
        title = "Forbidden",
        detail = "The request is not permitted",
        path = uriInfo.path,
    )
}

@Provider
class InvalidPlayerSubjectExceptionMapper : ExceptionMapper<InvalidPlayerSubjectException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: InvalidPlayerSubjectException): Response = ProblemResponses.response(
        status = Response.Status.UNAUTHORIZED,
        code = "INVALID_PLAYER_SUBJECT",
        title = "Invalid authentication subject",
        detail = "The authenticated player identity is invalid",
        path = uriInfo.path,
    )
}
