package it.uni.monstertamer.encounter.adapter.inbound.rest.error

import tools.jackson.core.JacksonException
import tools.jackson.databind.exc.MismatchedInputException
import tools.jackson.databind.exc.UnrecognizedPropertyException
import jakarta.annotation.Priority
import jakarta.ws.rs.Priorities
import it.uni.monstertamer.encounter.application.exception.ActiveEncounterExistsException
import it.uni.monstertamer.encounter.application.exception.CatalogUnavailableException
import it.uni.monstertamer.encounter.application.exception.CommandIdReusedException
import it.uni.monstertamer.encounter.application.exception.EncounterNotFoundException
import it.uni.monstertamer.encounter.application.exception.EncounterSettlementPendingException
import it.uni.monstertamer.encounter.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.encounter.application.exception.MissingIdempotencyKeyException
import it.uni.monstertamer.encounter.application.exception.OptionSetNotFoundException
import it.uni.monstertamer.encounter.application.exception.OwnershipViolationException
import it.uni.monstertamer.encounter.application.exception.PreviewSpeciesUnavailableException
import it.uni.monstertamer.encounter.application.exception.TeamChangedSincePreviewException
import it.uni.monstertamer.encounter.application.exception.TeamServiceUnavailableException
import it.uni.monstertamer.encounter.domain.exception.DomainRuleException
import it.uni.monstertamer.encounter.domain.exception.DomainValidationException
import it.uni.monstertamer.encounter.domain.exception.EncounterNotActiveException
import it.uni.monstertamer.encounter.domain.exception.EncounterVersionConflictException
import it.uni.monstertamer.serviceauth.InsufficientScopeException
import jakarta.validation.ConstraintViolationException
import jakarta.ws.rs.BadRequestException
import jakarta.ws.rs.ForbiddenException
import jakarta.ws.rs.NotAuthorizedException
import jakarta.ws.rs.NotFoundException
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
        mapOf(exception.field to exception.message),
    )
}

@Provider
class MissingIdempotencyKeyExceptionMapper : ExceptionMapper<MissingIdempotencyKeyException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: MissingIdempotencyKeyException): Response = ProblemResponses.response(
        Response.Status.BAD_REQUEST,
        "MISSING_IDEMPOTENCY_KEY",
        "Missing Idempotency-Key header",
        exception.message.orEmpty(),
        uriInfo.path,
        mapOf("Idempotency-Key" to exception.message.orEmpty()),
    )
}

@Provider
class DomainRuleExceptionMapper : ExceptionMapper<DomainRuleException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: DomainRuleException): Response =
        if (exception.code == "OPTION_SET_ALREADY_USED") {
            ProblemResponses.response(
                Response.Status.CONFLICT,
                exception.code,
                exception.title,
                exception.message,
                uriInfo.path,
            )
        } else {
            ProblemResponses.response(
                HTTP_UNPROCESSABLE_ENTITY,
                exception.code,
                exception.title,
                exception.message,
                uriInfo.path,
            )
        }

    companion object {
        private const val HTTP_UNPROCESSABLE_ENTITY = 422
    }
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
        "Unknown or disallowed field '${exception.propertyName}' in request body",
        uriInfo.path,
        mapOf(exception.propertyName to "Unknown or disallowed field"),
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
        "The request body has invalid field types or structure",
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
class OwnershipViolationExceptionMapper : ExceptionMapper<OwnershipViolationException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: OwnershipViolationException): Response = ProblemResponses.response(
        Response.Status.FORBIDDEN,
        "OWNERSHIP_VIOLATION",
        "Access denied",
        "You do not have permission to access or modify this encounter resource",
        uriInfo.path,
    )
}

@Provider
class OptionSetNotFoundExceptionMapper : ExceptionMapper<OptionSetNotFoundException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: OptionSetNotFoundException): Response = ProblemResponses.response(
        Response.Status.NOT_FOUND,
        "OPTION_SET_NOT_FOUND",
        "Encounter option not found",
        exception.message.orEmpty(),
        uriInfo.path,
    )
}

@Provider
class EncounterNotFoundExceptionMapper : ExceptionMapper<EncounterNotFoundException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: EncounterNotFoundException): Response = ProblemResponses.response(
        Response.Status.NOT_FOUND,
        "ENCOUNTER_NOT_FOUND",
        "Encounter not found",
        exception.message.orEmpty(),
        uriInfo.path,
    )
}

@Provider
class ActiveEncounterExistsExceptionMapper : ExceptionMapper<ActiveEncounterExistsException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: ActiveEncounterExistsException): Response = ProblemResponses.response(
        Response.Status.CONFLICT,
        "ACTIVE_ENCOUNTER_EXISTS",
        "An active encounter is already in progress",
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
class PreviewSpeciesUnavailableExceptionMapper : ExceptionMapper<PreviewSpeciesUnavailableException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: PreviewSpeciesUnavailableException): Response = ProblemResponses.response(
        Response.Status.CONFLICT,
        "PREVIEW_SPECIES_UNAVAILABLE",
        "Previewed species no longer available",
        exception.message.orEmpty(),
        uriInfo.path,
    )
}

@Provider
class TeamChangedSincePreviewExceptionMapper : ExceptionMapper<TeamChangedSincePreviewException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: TeamChangedSincePreviewException): Response = ProblemResponses.response(
        Response.Status.CONFLICT,
        "TEAM_CHANGED_SINCE_PREVIEW",
        "Team changed since option preview",
        exception.message.orEmpty(),
        uriInfo.path,
    )
}

@Provider
class EncounterVersionConflictExceptionMapper : ExceptionMapper<EncounterVersionConflictException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: EncounterVersionConflictException): Response = ProblemResponses.response(
        Response.Status.CONFLICT,
        "ENCOUNTER_VERSION_CONFLICT",
        "Stale encounter version",
        exception.message.orEmpty(),
        uriInfo.path,
    )
}

@Provider
class EncounterNotActiveExceptionMapper : ExceptionMapper<EncounterNotActiveException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: EncounterNotActiveException): Response = ProblemResponses.response(
        Response.Status.CONFLICT,
        "ENCOUNTER_NOT_ACTIVE",
        "Encounter is no longer active",
        exception.message,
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
        "Idempotency-Key reused with different request",
        exception.message.orEmpty(),
        uriInfo.path,
    )
}

@Provider
class CommandIdReusedExceptionMapper : ExceptionMapper<CommandIdReusedException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: CommandIdReusedException): Response = ProblemResponses.response(
        Response.Status.CONFLICT,
        "COMMAND_ID_REUSED",
        "commandId reused with different action",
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
            "Monster reference data is temporarily unavailable",
            uriInfo.path,
        )
    }

    companion object {
        private val LOGGER = Logger.getLogger(CatalogUnavailableExceptionMapper::class.java)
    }
}

@Provider
class TeamServiceUnavailableExceptionMapper : ExceptionMapper<TeamServiceUnavailableException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: TeamServiceUnavailableException): Response {
        LOGGER.warnf("Collection & Team unavailable during request %s: %s", uriInfo.path, exception.message)
        return ProblemResponses.response(
            Response.Status.SERVICE_UNAVAILABLE,
            "TEAM_SERVICE_UNAVAILABLE",
            "Collection & Team service unavailable",
            "Team validation service is temporarily unavailable",
            uriInfo.path,
        )
    }

    companion object {
        private val LOGGER = Logger.getLogger(TeamServiceUnavailableExceptionMapper::class.java)
    }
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
        val statusCode = exception.response?.status ?: HTTP_INTERNAL_ERROR
        return when (statusCode) {
            HTTP_BAD_REQUEST -> ProblemResponses.response(
                HTTP_BAD_REQUEST,
                "MALFORMED_REQUEST",
                "Malformed request",
                "The request body or parameters are invalid",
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
        LOGGER.errorf(exception, "Unhandled error processing encounter request %s", uriInfo.path)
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
