package it.uni.monstertamer.economy.adapter.inbound.rest.error

import it.uni.monstertamer.economy.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.economy.application.exception.HealPurchaseRejectedException
import it.uni.monstertamer.economy.application.exception.HealPurchaseRetryableException
import it.uni.monstertamer.economy.application.exception.InvalidHealRequestException
import it.uni.monstertamer.economy.application.exception.InvalidIdempotencyKeyException
import it.uni.monstertamer.economy.application.exception.InvalidPlayerSubjectException
import it.uni.monstertamer.economy.application.exception.InvalidPotionTierException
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
            "MONSTER_NOT_FOUND", "OWNERSHIP_VIOLATION" -> PurchaseProblem(
                Response.Status.NOT_FOUND.statusCode,
                "Monster not found",
                "The requested monster is not available in the player's collection",
                "MONSTER_NOT_FOUND",
            )
            "MONSTER_KNOCKED_DOWN", "MONSTER_ALREADY_FULL_HP" -> PurchaseProblem(
                422,
                "Monster cannot be healed",
                "The monster is not currently eligible for a healing purchase",
                exception.code,
            )
            "COLLECTION_SERVICE_UNAVAILABLE" -> PurchaseProblem(
                Response.Status.SERVICE_UNAVAILABLE.statusCode,
                "Collection unavailable",
                "The healing purchase was reversed because Collection rejected the request",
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

    private data class PurchaseProblem(
        val statusCode: Int,
        val title: String,
        val detail: String,
        val code: String,
    )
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
