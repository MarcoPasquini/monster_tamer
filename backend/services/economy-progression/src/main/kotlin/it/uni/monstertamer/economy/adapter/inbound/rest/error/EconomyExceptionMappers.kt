package it.uni.monstertamer.economy.adapter.inbound.rest.error

import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.exc.MismatchedInputException
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException
import it.uni.monstertamer.economy.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.economy.application.exception.HealPurchaseRejectedException
import it.uni.monstertamer.economy.application.exception.HealPurchaseRetryableException
import it.uni.monstertamer.economy.application.exception.InvalidEncounterIdException
import it.uni.monstertamer.economy.application.exception.InvalidHealRequestException
import it.uni.monstertamer.economy.application.exception.InvalidIdempotencyKeyException
import it.uni.monstertamer.economy.application.exception.InvalidPlayerSubjectException
import it.uni.monstertamer.economy.application.exception.InvalidPotionTierException
import it.uni.monstertamer.economy.application.exception.InvalidUpgradeRequestException
import it.uni.monstertamer.economy.application.exception.InvalidWalletInitializationRequestException
import it.uni.monstertamer.economy.application.exception.SettlementNotFoundException
import it.uni.monstertamer.economy.application.exception.SettlementOwnershipViolationException
import it.uni.monstertamer.economy.application.exception.UpgradePurchaseInProgressException
import it.uni.monstertamer.economy.application.exception.UpgradePurchaseRejectedException
import it.uni.monstertamer.economy.application.exception.UpgradePurchaseRetryableException
import it.uni.monstertamer.economy.application.exception.UpgradeQuoteConflictException
import it.uni.monstertamer.economy.application.exception.UpgradeQuoteUnavailableException
import it.uni.monstertamer.serviceauth.InsufficientScopeException
import jakarta.annotation.Priority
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

private data class PurchaseProblem(
    val statusCode: Int,
    val title: String,
    val detail: String,
    val code: String,
)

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
class InvalidWalletInitializationRequestExceptionMapper :
    ExceptionMapper<InvalidWalletInitializationRequestException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: InvalidWalletInitializationRequestException): Response =
        ProblemResponses.response(
            status = Response.Status.BAD_REQUEST,
            code = "INVALID_WALLET_INITIALIZATION",
            title = "Invalid wallet initialization request",
            detail = "playerId must be a canonical UUID",
            path = uriInfo.path,
            fieldErrors = mapOf(exception.field to exception.message.orEmpty()),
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

@Provider
class InvalidPotionTierExceptionMapper : ExceptionMapper<InvalidPotionTierException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: InvalidPotionTierException): Response = ProblemResponses.response(
        status = Response.Status.BAD_REQUEST,
        code = "INVALID_POTION_TIER",
        title = "Invalid potion tier",
        detail = "potionTier must be BASE, PRO, or ULTRA",
        path = uriInfo.path,
        fieldErrors = mapOf("potionTier" to exception.message.orEmpty()),
    )
}

@Provider
class InvalidHealRequestExceptionMapper : ExceptionMapper<InvalidHealRequestException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: InvalidHealRequestException): Response = ProblemResponses.response(
        status = Response.Status.BAD_REQUEST,
        code = "INVALID_HEAL_PURCHASE",
        title = "Invalid healing purchase",
        detail = "ownedMonsterId must be a canonical UUID",
        path = uriInfo.path,
        fieldErrors = mapOf(exception.field to exception.message.orEmpty()),
    )
}

@Provider
class HealPurchaseRejectedExceptionMapper : ExceptionMapper<HealPurchaseRejectedException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: HealPurchaseRejectedException): Response {
        val problem = when (exception.code) {
            "INSUFFICIENT_FUNDS" -> PurchaseProblem(
                422,
                "Insufficient coins",
                "The wallet balance is lower than the potion price",
                exception.code,
            )
            "MONSTER_NOT_FOUND" -> PurchaseProblem(
                Response.Status.NOT_FOUND.statusCode,
                "Monster not found",
                "The requested monster does not exist",
                "MONSTER_NOT_FOUND",
            )
            "OWNERSHIP_VIOLATION" -> PurchaseProblem(
                Response.Status.FORBIDDEN.statusCode,
                "Access denied",
                "The requested monster does not belong to the authenticated player",
                "OWNERSHIP_VIOLATION",
            )
            "MONSTER_KNOCKED_DOWN", "MONSTER_ALREADY_FULL_HP" -> PurchaseProblem(
                422,
                "Monster cannot be healed",
                "The monster is not currently eligible for a healing purchase",
                exception.code,
            )
            else -> PurchaseProblem(
                422,
                "Healing purchase rejected",
                "Collection rejected the healing purchase",
                "HEAL_PURCHASE_REJECTED",
            )
        }
        return ProblemResponses.response(
            statusCode = problem.statusCode,
            code = problem.code,
            title = problem.title,
            detail = problem.detail,
            path = uriInfo.path,
        )
    }
}

@Provider
class HealPurchaseRetryableExceptionMapper : ExceptionMapper<HealPurchaseRetryableException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: HealPurchaseRetryableException): Response = ProblemResponses.response(
        status = Response.Status.SERVICE_UNAVAILABLE,
        code = "PURCHASE_OUTCOME_PENDING",
        title = "Healing purchase is still processing",
        detail = "Retry the same request with the same Idempotency-Key to resume safely",
        path = uriInfo.path,
    )
}

@Provider
class InvalidUpgradeRequestExceptionMapper : ExceptionMapper<InvalidUpgradeRequestException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: InvalidUpgradeRequestException): Response = ProblemResponses.response(
        status = Response.Status.BAD_REQUEST,
        code = "INVALID_UPGRADE_PURCHASE",
        title = "Invalid level-up request",
        detail = "The supplied upgrade request fields must be valid",
        path = uriInfo.path,
        fieldErrors = mapOf(exception.field to exception.message.orEmpty()),
    )
}

@Provider
class UpgradeQuoteConflictExceptionMapper : ExceptionMapper<UpgradeQuoteConflictException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: UpgradeQuoteConflictException): Response = ProblemResponses.response(
        status = Response.Status.CONFLICT,
        code = exception.code,
        title = "Level-up quote is stale",
        detail = "Request a fresh quote before purchasing this level-up",
        path = uriInfo.path,
    )
}

@Provider
class UpgradePurchaseInProgressExceptionMapper : ExceptionMapper<UpgradePurchaseInProgressException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: UpgradePurchaseInProgressException): Response = ProblemResponses.response(
        status = Response.Status.CONFLICT,
        code = "UPGRADE_IN_PROGRESS",
        title = "A level-up purchase is in progress",
        detail = "Retry the same purchase with its original Idempotency-Key",
        path = uriInfo.path,
    )
}

@Provider
class UpgradePurchaseRejectedExceptionMapper : ExceptionMapper<UpgradePurchaseRejectedException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: UpgradePurchaseRejectedException): Response {
        val problem = when (exception.code) {
            "INSUFFICIENT_FUNDS" -> PurchaseProblem(
                422,
                "Insufficient coins",
                "The wallet balance is lower than the level-up price",
                exception.code,
            )
            "MONSTER_NOT_FOUND" -> PurchaseProblem(
                Response.Status.NOT_FOUND.statusCode,
                "Monster not found",
                "The requested monster does not exist",
                "MONSTER_NOT_FOUND",
            )
            "OWNERSHIP_VIOLATION" -> PurchaseProblem(
                Response.Status.FORBIDDEN.statusCode,
                "Access denied",
                "The requested monster does not belong to the authenticated player",
                "OWNERSHIP_VIOLATION",
            )
            "MONSTER_LEVEL_CONFLICT" -> PurchaseProblem(
                Response.Status.CONFLICT.statusCode,
                "Monster level changed",
                "The monster's level changed before the upgrade could be applied",
                exception.code,
            )
            "MONSTER_KNOCKED_DOWN", "MAX_LEVEL_REACHED", "MONSTER_MAX_LEVEL", "MONSTER_NOT_ELIGIBLE" -> PurchaseProblem(
                422,
                "Monster cannot be upgraded",
                "Collection rejected the level-up for this monster",
                exception.code,
            )
            else -> PurchaseProblem(
                422,
                "Level-up purchase rejected",
                "Collection rejected the level-up purchase",
                "UPGRADE_PURCHASE_REJECTED",
            )
        }
        return ProblemResponses.response(
            statusCode = problem.statusCode,
            code = problem.code,
            title = problem.title,
            detail = problem.detail,
            path = uriInfo.path,
        )
    }
}

@Provider
class UpgradePurchaseRetryableExceptionMapper : ExceptionMapper<UpgradePurchaseRetryableException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: UpgradePurchaseRetryableException): Response = ProblemResponses.response(
        status = Response.Status.SERVICE_UNAVAILABLE,
        code = "UPGRADE_PURCHASE_OUTCOME_PENDING",
        title = "Level-up purchase is still processing",
        detail = "Retry the same request with the same Idempotency-Key to resume safely",
        path = uriInfo.path,
    )
}

@Provider
class UpgradeQuoteUnavailableExceptionMapper : ExceptionMapper<UpgradeQuoteUnavailableException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: UpgradeQuoteUnavailableException): Response = ProblemResponses.response(
        status = Response.Status.SERVICE_UNAVAILABLE,
        code = "UPGRADE_QUOTE_UNAVAILABLE",
        title = "Level-up quote unavailable",
        detail = "Collection could not provide the current monster level and eligibility",
        path = uriInfo.path,
    )
}

@Provider
class InvalidEncounterIdExceptionMapper : ExceptionMapper<InvalidEncounterIdException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: InvalidEncounterIdException): Response = ProblemResponses.response(
        status = Response.Status.BAD_REQUEST,
        code = "VALIDATION_FAILED",
        title = "Validation failed",
        detail = "encounterId must be a canonical UUID",
        path = uriInfo.path,
        fieldErrors = mapOf(exception.field to exception.message.orEmpty()),
    )
}

@Provider
class SettlementNotFoundExceptionMapper : ExceptionMapper<SettlementNotFoundException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: SettlementNotFoundException): Response = ProblemResponses.response(
        status = Response.Status.NOT_FOUND,
        code = "SETTLEMENT_NOT_FOUND",
        title = "Encounter settlement not found",
        detail = "No settlement record exists for the requested encounter",
        path = uriInfo.path,
    )
}

@Provider
class SettlementOwnershipViolationExceptionMapper : ExceptionMapper<SettlementOwnershipViolationException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: SettlementOwnershipViolationException): Response = ProblemResponses.response(
        status = Response.Status.FORBIDDEN,
        code = "OWNERSHIP_VIOLATION",
        title = "Access denied",
        detail = "The requested encounter settlement does not belong to the authenticated player",
        path = uriInfo.path,
    )
}

@Provider
@Priority(Priorities.USER - 100)
class UnrecognizedPropertyExceptionMapper : ExceptionMapper<UnrecognizedPropertyException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: UnrecognizedPropertyException): Response = ProblemResponses.response(
        status = Response.Status.BAD_REQUEST,
        code = "MALFORMED_REQUEST",
        title = "Malformed JSON request",
        detail = "The request body contains an unsupported field",
        path = uriInfo.path,
    )
}

@Provider
@Priority(Priorities.USER - 100)
class MismatchedInputExceptionMapper : ExceptionMapper<MismatchedInputException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: MismatchedInputException): Response = ProblemResponses.response(
        status = Response.Status.BAD_REQUEST,
        code = "MALFORMED_REQUEST",
        title = "Malformed JSON request",
        detail = "The request body has invalid field types",
        path = uriInfo.path,
    )
}

@Provider
@Priority(Priorities.USER - 100)
class JsonProcessingExceptionMapper : ExceptionMapper<JsonProcessingException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: JsonProcessingException): Response = ProblemResponses.response(
        status = Response.Status.BAD_REQUEST,
        code = "MALFORMED_REQUEST",
        title = "Malformed JSON request",
        detail = "The request body could not be parsed as valid JSON",
        path = uriInfo.path,
    )
}

@Provider
class BadRequestExceptionMapper : ExceptionMapper<BadRequestException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: BadRequestException): Response = ProblemResponses.response(
        status = Response.Status.BAD_REQUEST,
        code = "MALFORMED_REQUEST",
        title = "Malformed request",
        detail = "The request parameters or body are invalid",
        path = uriInfo.path,
    )
}

@Provider
class NotAuthorizedExceptionMapper : ExceptionMapper<NotAuthorizedException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: NotAuthorizedException): Response = ProblemResponses.response(
        status = Response.Status.UNAUTHORIZED,
        code = "UNAUTHORIZED",
        title = "Authentication required",
        detail = "A valid bearer access token is required",
        path = uriInfo.path,
    )
}

@Provider
class NotFoundExceptionMapper : ExceptionMapper<NotFoundException> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: NotFoundException): Response = ProblemResponses.response(
        status = Response.Status.NOT_FOUND,
        code = "RESOURCE_NOT_FOUND",
        title = "Resource not found",
        detail = "The requested API resource does not exist",
        path = uriInfo.path,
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
                statusCode = 400,
                code = "MALFORMED_REQUEST",
                title = "Malformed request",
                detail = "The request body or parameters are invalid",
                path = uriInfo.path,
            )
            404 -> ProblemResponses.response(
                statusCode = 404,
                code = "RESOURCE_NOT_FOUND",
                title = "Resource not found",
                detail = "The requested API resource does not exist",
                path = uriInfo.path,
            )
            405 -> ProblemResponses.response(
                statusCode = 405,
                code = "METHOD_NOT_ALLOWED",
                title = "Method not allowed",
                detail = "The HTTP method is not supported for this endpoint",
                path = uriInfo.path,
            )
            415 -> ProblemResponses.response(
                statusCode = 415,
                code = "UNSUPPORTED_MEDIA_TYPE",
                title = "Unsupported media type",
                detail = "The request Content-Type is not supported",
                path = uriInfo.path,
            )
            else -> ProblemResponses.response(
                statusCode = statusCode,
                code = "HTTP_$statusCode",
                title = "Request error",
                detail = "The request could not be completed",
                path = uriInfo.path,
            )
        }
    }
}
