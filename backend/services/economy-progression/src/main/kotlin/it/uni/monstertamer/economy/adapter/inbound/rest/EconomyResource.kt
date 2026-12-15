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
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.MediaType
import org.eclipse.microprofile.openapi.annotations.Operation
import org.eclipse.microprofile.openapi.annotations.enums.SecuritySchemeType
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement
import org.eclipse.microprofile.openapi.annotations.security.SecurityScheme
import org.eclipse.microprofile.openapi.annotations.tags.Tag
import org.eclipse.microprofile.jwt.JsonWebToken
import java.util.UUID

@Path("/api/v1/economy")
@Authenticated
@RequireGameAccess
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Economy & Progression")
@SecurityRequirement(name = "bearerAuth")
@SecurityScheme(
    securitySchemeName = "bearerAuth",
    type = SecuritySchemeType.HTTP,
    scheme = "bearer",
    bearerFormat = "JWT",
)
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
    @Operation(summary = "Get the authenticated player's coin balance")
    fun getWallet(): WalletResponse = EconomyRestMapper.toResponse(
        getWallet.execute(playerId()),
    )

    @GET
    @Path("/daily-bonus")
    @Operation(summary = "Get today's claim state and daily-bonus calendar data")
    fun getDailyBonusStatus(): DailyBonusStatusResponse = EconomyRestMapper.toResponse(
        getDailyBonusStatus.execute(playerId()),
    )

    @POST
    @Path("/daily-bonus/claim")
    @Operation(summary = "Claim today's daily coin bonus")
    fun claimDailyBonus(
        @HeaderParam("Idempotency-Key") idempotencyKey: String?,
    ): ClaimDailyBonusResponse = EconomyRestMapper.toResponse(
        claimDailyBonus.execute(playerId(), idempotencyKey),
    )

    @GET
    @Path("/potions")
    @Operation(summary = "Get configured potion prices and healing amounts")
    fun getPotionOptions(): List<PotionOptionResponse> =
        EconomyRestMapper.toResponse(getPotionOptions.execute())

    @POST
    @Path("/purchases/heal")
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(summary = "Purchase a potion and apply its healing to an owned monster")
    fun healOwnedMonster(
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
    @Operation(summary = "Get the authenticated player's next level-up price for an owned monster")
    fun getLevelUpgradeQuote(
        @QueryParam("ownedMonsterId") ownedMonsterId: String?,
    ): LevelUpgradeQuoteResponse = EconomyRestMapper.toResponse(
        quoteLevelUpgrade.execute(playerId(), ownedMonsterId),
    )

    @POST
    @Path("/purchases/upgrade")
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(summary = "Purchase one level-up for an owned monster")
    fun purchaseLevelUpgrade(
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
    @Operation(summary = "Get the settlement status, rewards, and Collection consequences for a completed encounter")
    fun getEncounterSettlementStatus(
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
