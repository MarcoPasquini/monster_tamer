package it.uni.monstertamer.economy.adapter.inbound.rest

import io.quarkus.security.Authenticated
import it.uni.monstertamer.economy.adapter.inbound.rest.dto.ClaimDailyBonusResponse
import it.uni.monstertamer.economy.adapter.inbound.rest.dto.DailyBonusStatusResponse
import it.uni.monstertamer.economy.adapter.inbound.rest.dto.EncounterSettlementStatusResponse
import it.uni.monstertamer.economy.adapter.inbound.rest.dto.HealPurchaseRequest
import it.uni.monstertamer.economy.adapter.inbound.rest.dto.HealPurchaseResponse
import it.uni.monstertamer.economy.adapter.inbound.rest.dto.LevelUpgradePurchaseRequest
import it.uni.monstertamer.economy.adapter.inbound.rest.dto.LevelUpgradePurchaseResponse
import it.uni.monstertamer.economy.adapter.inbound.rest.dto.LevelUpgradeQuoteResponse
import it.uni.monstertamer.economy.adapter.inbound.rest.dto.PotionOptionResponse
import it.uni.monstertamer.economy.adapter.inbound.rest.dto.WalletResponse
import it.uni.monstertamer.economy.adapter.inbound.rest.error.ProblemDetails
import it.uni.monstertamer.economy.adapter.inbound.rest.error.ProblemResponses.PROBLEM_JSON
import it.uni.monstertamer.economy.adapter.inbound.rest.mapper.EconomyRestMapper
import it.uni.monstertamer.economy.application.exception.InvalidPlayerSubjectException
import it.uni.monstertamer.economy.application.usecase.ClaimDailyBonusUseCase
import it.uni.monstertamer.economy.application.usecase.GetDailyBonusStatusUseCase
import it.uni.monstertamer.economy.application.usecase.GetEncounterSettlementStatusUseCase
import it.uni.monstertamer.economy.application.usecase.GetLevelUpgradeQuoteUseCase
import it.uni.monstertamer.economy.application.usecase.GetPotionOptionsUseCase
import it.uni.monstertamer.economy.application.usecase.GetWalletUseCase
import it.uni.monstertamer.economy.application.usecase.HealOwnedMonsterUseCase
import it.uni.monstertamer.economy.application.usecase.PurchaseLevelUpgradeUseCase
import it.uni.monstertamer.serviceauth.AuthConstants
import it.uni.monstertamer.serviceauth.JwtClaims
import it.uni.monstertamer.serviceauth.RequireGameAccess
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.POST
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.core.MediaType
import org.eclipse.microprofile.jwt.JsonWebToken
import org.eclipse.microprofile.openapi.annotations.Operation
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType
import org.eclipse.microprofile.openapi.annotations.media.Content
import org.eclipse.microprofile.openapi.annotations.media.Schema
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement
import org.eclipse.microprofile.openapi.annotations.tags.Tag
import java.util.UUID

@Path("/api/v1/economy")
@Authenticated
@RequireGameAccess
@Produces(MediaType.APPLICATION_JSON)
@Tag(
    name = "Economy & Progression",
    description = "Player coin wallet, daily bonus claims, potion healing purchases, paid level upgrades, and encounter settlement polling",
)
@SecurityRequirement(name = "bearerAuth")
class EconomyResource(
    private val jsonWebToken: JsonWebToken,
    private val getWallet: GetWalletUseCase,
    private val getDailyBonusStatus: GetDailyBonusStatusUseCase,
    private val claimDailyBonus: ClaimDailyBonusUseCase,
    private val getPotionOptions: GetPotionOptionsUseCase,
    private val healOwnedMonster: HealOwnedMonsterUseCase,
    private val quoteLevelUpgrade: GetLevelUpgradeQuoteUseCase,
    private val purchaseUpgrade: PurchaseLevelUpgradeUseCase,
    private val getEncounterSettlementStatus: GetEncounterSettlementStatusUseCase,
) {
    @GET
    @Path("/wallet")
    @Operation(
        summary = "Get the authenticated player's coin balance",
        description = "Returns the current authoritative coin balance of the authenticated player's wallet.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Current wallet balance",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = WalletResponse::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope or disallowed audience",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun getWallet(): WalletResponse = EconomyRestMapper.toResponse(
        getWallet.execute(playerId()),
    )

    @GET
    @Path("/daily-bonus")
    @Operation(
        summary = "Get today's claim state and daily-bonus calendar data",
        description = "Returns whether today's bonus has been claimed in the configured game timezone, streak reward preview, and monthly claimed dates (US-06).",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Daily bonus status and monthly calendar",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = DailyBonusStatusResponse::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope or disallowed audience",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun getDailyBonusStatus(): DailyBonusStatusResponse = EconomyRestMapper.toResponse(
        getDailyBonusStatus.execute(playerId()),
    )

    @POST
    @Path("/daily-bonus/claim")
    @Operation(
        summary = "Claim today's daily coin bonus",
        description = "Explicitly claims today's daily coin bonus (US-06). Same-day retries with the same Idempotency-Key replay identically; a new same-day key when already claimed returns alreadyClaimed=true without extra coins; cross-day key reuse returns 409 IDEMPOTENCY_KEY_REUSED.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Daily bonus claimed (or idempotently replayed)",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = ClaimDailyBonusResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Missing or invalid Idempotency-Key (INVALID_IDEMPOTENCY_KEY)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope or disallowed audience",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "409",
                description = "Idempotency-Key reused from a different game date (IDEMPOTENCY_KEY_REUSED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun claimDailyBonus(
        @Parameter(
            name = "Idempotency-Key",
            description = "Required idempotency key for claiming today's bonus",
            required = true,
            schema = Schema(type = SchemaType.STRING, nullable = false),
        )
        @HeaderParam("Idempotency-Key") idempotencyKey: String?,
    ): ClaimDailyBonusResponse = EconomyRestMapper.toResponse(
        claimDailyBonus.execute(playerId(), idempotencyKey),
    )

    @GET
    @Path("/potions")
    @Operation(
        summary = "Get configured potion prices and healing amounts",
        description = "Returns the available healing potion tiers (BASE, PRO, ULTRA), coin prices, and HP restored.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Configured healing potion catalog",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON,
                        schema = Schema(type = SchemaType.ARRAY, implementation = PotionOptionResponse::class),
                    ),
                ],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope or disallowed audience",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun getPotionOptions(): List<PotionOptionResponse> =
        EconomyRestMapper.toResponse(getPotionOptions.execute())

    @POST
    @Path("/purchases/heal")
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(
        summary = "Purchase a potion and apply its healing to an owned monster",
        description = "Purchases a potion (US-14) to restore HP or revive a knocked-down monster, debiting coins and orchestrating Collection & Team with durable forward recovery.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Potion purchased and healing applied (or replayed idempotently)",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = HealPurchaseResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Invalid request body, Idempotency-Key, ownedMonsterId, or potionTier",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope, disallowed audience, or OWNERSHIP_VIOLATION",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "Owned monster not found (MONSTER_NOT_FOUND)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "409",
                description = "Idempotency-Key reused with different request parameters (IDEMPOTENCY_KEY_REUSED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "422",
                description = "Business rule rejection (INSUFFICIENT_FUNDS, MONSTER_ALREADY_FULL_HP, HEAL_PURCHASE_REJECTED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "503",
                description = "Team/Collection service unavailable or purchase outcome still pending recovery (TEAM_SERVICE_UNAVAILABLE, PURCHASE_OUTCOME_PENDING)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun healOwnedMonster(
        @Parameter(
            name = "Idempotency-Key",
            description = "Required idempotency key for healing potion purchase",
            required = true,
            schema = Schema(type = SchemaType.STRING, nullable = false),
        )
        @HeaderParam("Idempotency-Key") idempotencyKey: String?,
        request: HealPurchaseRequest?,
    ): HealPurchaseResponse = EconomyRestMapper.toResponse(
        healOwnedMonster.execute(
            playerId = playerId(),
            ownedMonsterId = request?.ownedMonsterId,
            rawPotionTier = request?.potionTier,
            idempotencyKey = idempotencyKey,
        ),
    )

    @GET
    @Path("/upgrades/quote")
    @Operation(
        summary = "Get the authenticated player's next level-up price for an owned monster",
        description = "Calculates the coin cost of the next paid level-up from the player's cumulative successful paid upgrade count (US-15).",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Current level-up price quote",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = LevelUpgradeQuoteResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Missing or malformed ownedMonsterId (INVALID_UPGRADE_PURCHASE)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope, disallowed audience, or OWNERSHIP_VIOLATION",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "Owned monster not found (MONSTER_NOT_FOUND)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "422",
                description = "Monster ineligible for upgrade (MONSTER_KNOCKED_DOWN, MAX_LEVEL_REACHED, MONSTER_MAX_LEVEL, MONSTER_NOT_ELIGIBLE)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "503",
                description = "Collection & Team quote lookup unavailable (UPGRADE_QUOTE_UNAVAILABLE, TEAM_SERVICE_UNAVAILABLE)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun getLevelUpgradeQuote(
        @Parameter(
            description = "UUID of the owned monster to quote",
            required = true,
            schema = Schema(type = SchemaType.STRING, format = "uuid", nullable = false),
        )
        @QueryParam("ownedMonsterId") ownedMonsterId: String?,
    ): LevelUpgradeQuoteResponse = EconomyRestMapper.toResponse(
        quoteLevelUpgrade.execute(playerId(), ownedMonsterId),
    )

    @POST
    @Path("/purchases/upgrade")
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(
        summary = "Purchase one level-up for an owned monster",
        description = "Purchases a paid level-up (US-15) using the progressive quote, debiting coins and orchestrating Collection & Team with durable forward recovery.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Level-up purchased and applied (or replayed idempotently)",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = LevelUpgradePurchaseResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Invalid request body, Idempotency-Key, or upgrade parameters",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope, disallowed audience, or OWNERSHIP_VIOLATION",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "Owned monster not found (MONSTER_NOT_FOUND)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "409",
                description = "Stale quote, concurrent upgrade in progress, monster level conflict, or Idempotency-Key reused",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "422",
                description = "Business rule rejection (INSUFFICIENT_FUNDS, MONSTER_KNOCKED_DOWN, MAX_LEVEL_REACHED, MONSTER_MAX_LEVEL, MONSTER_NOT_ELIGIBLE)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "503",
                description = "Collection unavailable or upgrade outcome still pending recovery (TEAM_SERVICE_UNAVAILABLE, UPGRADE_PURCHASE_OUTCOME_PENDING)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun purchaseLevelUpgrade(
        @Parameter(
            name = "Idempotency-Key",
            description = "Required idempotency key for level-up purchase",
            required = true,
            schema = Schema(type = SchemaType.STRING, nullable = false),
        )
        @HeaderParam("Idempotency-Key") idempotencyKey: String?,
        request: LevelUpgradePurchaseRequest?,
    ): LevelUpgradePurchaseResponse = EconomyRestMapper.toResponse(
        purchaseUpgrade.execute(
            playerId = playerId(),
            rawOwnedMonsterId = request?.ownedMonsterId,
            expectedSuccessfulUpgradeCount = request?.expectedSuccessfulUpgradeCount,
            idempotencyKey = idempotencyKey,
        ),
    )

    @GET
    @Path("/settlements/{encounterId}")
    @RequireGameAccess(AuthConstants.SCOPE_GAME_READ)
    @Operation(
        summary = "Get the settlement status, rewards, and Collection consequences for a completed encounter",
        description = "Polls authoritative encounter settlement state, coin rewards, walletTransactionId, and applied Collection consequences (US-24).",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Authoritative encounter settlement status",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = EncounterSettlementStatusResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Malformed encounterId UUID (VALIDATION_FAILED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope, disallowed audience, or OWNERSHIP_VIOLATION",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "Encounter settlement not found (SETTLEMENT_NOT_FOUND)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun getEncounterSettlementStatus(
        @Parameter(
            description = "Completed encounter UUID",
            required = true,
            schema = Schema(type = SchemaType.STRING, format = "uuid", nullable = false),
        )
        @PathParam("encounterId") encounterId: String?,
    ): EncounterSettlementStatusResponse = EconomyRestMapper.toResponse(
        getEncounterSettlementStatus.execute(playerId(), encounterId),
    )

    private fun playerId(): UUID = try {
        JwtClaims.requirePlayerId(jsonWebToken)
    } catch (exception: it.uni.monstertamer.serviceauth.InvalidPlayerSubjectException) {
        throw InvalidPlayerSubjectException(exception)
    }
}
