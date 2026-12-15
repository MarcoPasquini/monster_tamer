package it.uni.monstertamer.collection.adapter.inbound.rest.error

import tools.jackson.core.JacksonException
import tools.jackson.databind.exc.MismatchedInputException
import tools.jackson.databind.exc.UnrecognizedPropertyException
import it.uni.monstertamer.collection.application.exception.AuthenticationRequiredException
import it.uni.monstertamer.collection.application.exception.CatalogUnavailableException
import it.uni.monstertamer.collection.application.exception.EncounterSettlementPendingException
import it.uni.monstertamer.collection.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.collection.application.exception.MonsterLevelConflictException
import it.uni.monstertamer.collection.application.exception.MonsterNotFoundException
import it.uni.monstertamer.collection.application.exception.OwnershipViolationException
import it.uni.monstertamer.collection.application.exception.StarterAlreadyGrantedException
import it.uni.monstertamer.collection.application.exception.TeamVersionConflictException
import it.uni.monstertamer.collection.application.exception.UnknownSpeciesException
import it.uni.monstertamer.collection.domain.exception.DomainRuleException
import it.uni.monstertamer.collection.domain.exception.DomainValidationException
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
        exception.message.orEmpty(),
        uriInfo.path,
        exception.field?.let { mapOf(it to exception.message.orEmpty()) },
    )
}

@Provider
class DomainRuleExceptionMapper : ExceptionMapper<DomainRuleException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: DomainRuleException): Response = ProblemResponses.response(
        422,
        exception.code,
        exception.title,
        exception.message.orEmpty(),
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
class JacksonExceptionMapper : ExceptionMapper<JacksonException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: JacksonException): Response = ProblemResponses.response(
        Response.Status.BAD_REQUEST,
        "MALFORMED_REQUEST",
        "Malformed request",
        "The request body is not valid JSON or has invalid field types",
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
class OwnershipViolationExceptionMapper : ExceptionMapper<OwnershipViolationException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: OwnershipViolationException): Response = ProblemResponses.response(
        Response.Status.FORBIDDEN,
        "OWNERSHIP_VIOLATION",
        "Access denied",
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
class MonsterNotFoundExceptionMapper : ExceptionMapper<MonsterNotFoundException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: MonsterNotFoundException): Response = ProblemResponses.response(
        Response.Status.NOT_FOUND,
        "MONSTER_NOT_FOUND",
        "Monster not found",
        exception.message.orEmpty(),
        uriInfo.path,
    )
}

@Provider
class UnknownSpeciesExceptionMapper : ExceptionMapper<UnknownSpeciesException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: UnknownSpeciesException): Response = ProblemResponses.response(
        422,
        "UNKNOWN_SPECIES",
        "Unknown monster species",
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
        "Idempotency conflict",
        exception.message.orEmpty(),
        uriInfo.path,
    )
}

@Provider
class StarterAlreadyGrantedExceptionMapper : ExceptionMapper<StarterAlreadyGrantedException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: StarterAlreadyGrantedException): Response = ProblemResponses.response(
        Response.Status.CONFLICT,
        "STARTER_ALREADY_GRANTED",
        "Starter collection already initialized",
        exception.message.orEmpty(),
        uriInfo.path,
    )
}

@Provider
class TeamVersionConflictExceptionMapper : ExceptionMapper<TeamVersionConflictException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: TeamVersionConflictException): Response = ProblemResponses.response(
        Response.Status.CONFLICT,
        "TEAM_VERSION_CONFLICT",
        "Team version conflict",
        exception.message.orEmpty(),
        uriInfo.path,
    )
}

@Provider
class EncounterSettlementPendingExceptionMapper : ExceptionMapper<EncounterSettlementPendingException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: EncounterSettlementPendingException): Response = ProblemResponses.response(
        Response.Status.CONFLICT,
        "ENCOUNTER_SETTLEMENT_PENDING",
        "Previous encounter settlement is still in progress",
        exception.message.orEmpty(),
        uriInfo.path,
    )
}

@Provider
class MonsterLevelConflictExceptionMapper : ExceptionMapper<MonsterLevelConflictException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: MonsterLevelConflictException): Response = ProblemResponses.response(
        Response.Status.CONFLICT,
        "MONSTER_LEVEL_CONFLICT",
        "Monster level changed",
        exception.message.orEmpty(),
        uriInfo.path,
    )
}

@Provider
class CatalogUnavailableExceptionMapper : ExceptionMapper<CatalogUnavailableException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: CatalogUnavailableException): Response {
        LOGGER.warnf("Monster Catalog unavailable during request %s: %s", uriInfo.path, exception.message)
        return ProblemResponses.response(
            Response.Status.SERVICE_UNAVAILABLE,
            "CATALOG_UNAVAILABLE",
            "Monster Catalog unavailable",
            "Monster species reference data is temporarily unavailable",
            uriInfo.path,
        )
    }

    companion object {
        private val LOGGER = Logger.getLogger(CatalogUnavailableExceptionMapper::class.java)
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
        "The request parameters or body are invalid",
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
        val statusCode = exception.response?.status ?: 500
        return when (statusCode) {
            400 -> ProblemResponses.response(
                400,
                "MALFORMED_REQUEST",
                "Malformed request",
                "The request body or parameters are invalid",
                uriInfo.path,
            )
            404 -> ProblemResponses.response(
                404,
                "RESOURCE_NOT_FOUND",
                "Resource not found",
                "The requested API resource does not exist",
                uriInfo.path,
            )
            405 -> ProblemResponses.response(
                405,
                "METHOD_NOT_ALLOWED",
                "Method not allowed",
                "The HTTP method is not supported for this endpoint",
                uriInfo.path,
            )
            415 -> ProblemResponses.response(
                415,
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
}

@Provider
class UnexpectedExceptionMapper : ExceptionMapper<Throwable> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: Throwable): Response {
        LOGGER.errorf(exception, "Unhandled error processing collection request %s", uriInfo.path)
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
