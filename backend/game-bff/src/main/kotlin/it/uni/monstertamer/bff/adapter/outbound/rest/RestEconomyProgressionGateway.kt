package it.uni.monstertamer.bff.adapter.outbound.rest

import io.smallrye.mutiny.Uni
import it.uni.monstertamer.bff.adapter.outbound.rest.client.EconomyProgressionRestClient
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamDailyBonusStatusDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamLevelUpgradeQuoteDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamPotionOptionDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamSettlementLostMonsterDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamSettlementMonsterDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamSettlementStatusDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamWalletDto
import it.uni.monstertamer.bff.application.port.outbound.EconomyProgressionGateway
import it.uni.monstertamer.bff.application.port.outbound.UpstreamResult
import it.uni.monstertamer.bff.application.result.DailyBonusSnapshot
import it.uni.monstertamer.bff.application.result.LevelUpgradeQuoteSnapshot
import it.uni.monstertamer.bff.application.result.PotionOptionSnapshot
import it.uni.monstertamer.bff.application.result.SettlementConsequencesSnapshot
import it.uni.monstertamer.bff.application.result.SettlementLostMonsterSnapshot
import it.uni.monstertamer.bff.application.result.SettlementMonsterSnapshot
import it.uni.monstertamer.bff.application.result.SettlementRewardSnapshot
import it.uni.monstertamer.bff.application.result.SettlementStatusSnapshot
import it.uni.monstertamer.bff.application.result.WalletSnapshot
import it.uni.monstertamer.bff.domain.policy.UpstreamService
import jakarta.enterprise.context.ApplicationScoped
import org.eclipse.microprofile.rest.client.inject.RestClient
import java.util.UUID

@ApplicationScoped
class RestEconomyProgressionGateway(
    @RestClient private val client: EconomyProgressionRestClient,
    private val errorSupport: UpstreamErrorSupport,
) : EconomyProgressionGateway {
    override fun getWallet(correlationId: String): Uni<UpstreamResult<WalletSnapshot>> =
        errorSupport.execute(
            service = UpstreamService.ECONOMY_PROGRESSION,
            operation = "getWallet",
            dtoClass = DownstreamWalletDto::class.java,
            allowRetry = true,
            correlationId = correlationId,
            mapper = { dto -> WalletSnapshot(balanceCoins = dto.balanceCoins) },
            supplier = { client.getWallet(correlationId) },
        )

    override fun getDailyBonusStatus(correlationId: String): Uni<UpstreamResult<DailyBonusSnapshot>> =
        errorSupport.execute(
            service = UpstreamService.ECONOMY_PROGRESSION,
            operation = "getDailyBonusStatus",
            dtoClass = DownstreamDailyBonusStatusDto::class.java,
            allowRetry = true,
            correlationId = correlationId,
            mapper = { dto ->
                DailyBonusSnapshot(
                    gameDate = dto.gameDate,
                    walletBalanceCoins = dto.walletBalanceCoins,
                    claimedToday = dto.claimedToday,
                    streakDaysIfClaimedToday = dto.streakDaysIfClaimedToday,
                    todayRewardCoins = dto.todayRewardCoins,
                    nextGameDate = dto.nextGameDate,
                    nextDayRewardCoins = dto.nextDayRewardCoins,
                    claimedDatesThisMonth = dto.claimedDatesThisMonth,
                )
            },
            supplier = { client.getDailyBonusStatus(correlationId) },
        )

    override fun getPotionOptions(correlationId: String): Uni<UpstreamResult<List<PotionOptionSnapshot>>> =
        errorSupport.execute(
            service = UpstreamService.ECONOMY_PROGRESSION,
            operation = "getPotionOptions",
            dtoClass = Array<DownstreamPotionOptionDto>::class.java,
            allowRetry = true,
            correlationId = correlationId,
            mapper = { dto ->
                dto.map { option ->
                    PotionOptionSnapshot(
                        tier = option.tier,
                        priceCoins = option.priceCoins,
                        healAmountHp = option.healAmountHp,
                    )
                }
            },
            supplier = { client.getPotionOptions(correlationId) },
        )

    override fun getLevelUpgradeQuote(
        ownedMonsterId: UUID,
        correlationId: String,
    ): Uni<UpstreamResult<LevelUpgradeQuoteSnapshot>> =
        errorSupport.execute(
            service = UpstreamService.ECONOMY_PROGRESSION,
            operation = "getLevelUpgradeQuote",
            dtoClass = DownstreamLevelUpgradeQuoteDto::class.java,
            allowRetry = true,
            correlationId = correlationId,
            mapper = { dto ->
                LevelUpgradeQuoteSnapshot(
                    ownedMonsterId = UUID.fromString(dto.ownedMonsterId),
                    currentLevel = dto.currentLevel,
                    priceCoins = dto.priceCoins,
                    successfulUpgradeCount = dto.successfulUpgradeCount,
                    pricingRuleVersion = dto.pricingRuleVersion,
                )
            },
            supplier = { client.getLevelUpgradeQuote(ownedMonsterId.toString(), correlationId) },
        )

    override fun getEncounterSettlementStatus(
        encounterId: UUID,
        correlationId: String,
    ): Uni<UpstreamResult<SettlementStatusSnapshot>> =
        errorSupport.execute(
            service = UpstreamService.ECONOMY_PROGRESSION,
            operation = "getEncounterSettlementStatus",
            dtoClass = DownstreamSettlementStatusDto::class.java,
            allowRetry = true,
            correlationId = correlationId,
            mapper = { dto ->
                SettlementStatusSnapshot(
                    encounterId = UUID.fromString(dto.encounterId),
                    settlementId = UUID.fromString(dto.settlementId),
                    status = dto.status,
                    outcome = dto.outcome,
                    completedAt = dto.completedAt,
                    settledAt = dto.settledAt,
                    rewards = dto.rewards?.let { r ->
                        SettlementRewardSnapshot(
                            baseCoins = r.baseCoins,
                            duplicateBonusCoins = r.duplicateBonusCoins,
                            totalCoins = r.totalCoins,
                            walletTransactionId = r.walletTransactionId?.let(UUID::fromString),
                        )
                    },
                    consequences = dto.consequences?.let { c ->
                        SettlementConsequencesSnapshot(
                            acquisitionOutcome = c.acquisitionOutcome,
                            acquiredMonster = c.acquiredMonster?.let(::toSettlementMonster),
                            upgradedMonster = c.upgradedMonster?.let(::toSettlementMonster),
                            duplicateSpeciesId = c.duplicateSpeciesId?.let(UUID::fromString),
                            lostMonsterIds = c.lostMonsterIds.map(UUID::fromString),
                            lostMonsters = c.lostMonsters.map(::toLostMonster),
                            knockedDownMonsters = c.knockedDownMonsters.map(::toSettlementMonster),
                        )
                    },
                )
            },
            supplier = { client.getEncounterSettlementStatus(encounterId.toString(), correlationId) },
        )

    private fun toSettlementMonster(dto: DownstreamSettlementMonsterDto): SettlementMonsterSnapshot =
        SettlementMonsterSnapshot(
            ownedMonsterId = UUID.fromString(dto.ownedMonsterId),
            speciesId = UUID.fromString(dto.speciesId),
            speciesCode = dto.speciesCode,
            speciesName = dto.speciesName,
            elementType = dto.elementType,
            imageUrl = dto.imageUrl,
            level = dto.level,
            previousLevel = dto.previousLevel,
            currentHp = dto.currentHp,
            maxHp = dto.maxHp,
            attack = dto.attack,
            speed = dto.speed,
            status = dto.status,
        )

    private fun toLostMonster(dto: DownstreamSettlementLostMonsterDto): SettlementLostMonsterSnapshot =
        SettlementLostMonsterSnapshot(
            ownedMonsterId = UUID.fromString(dto.ownedMonsterId),
            speciesId = UUID.fromString(dto.speciesId),
            speciesCode = dto.speciesCode,
            speciesName = dto.speciesName,
            elementType = dto.elementType,
            imageUrl = dto.imageUrl,
            level = dto.level,
        )
}
