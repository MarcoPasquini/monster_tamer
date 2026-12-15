package it.uni.monstertamer.bff.application.usecase

import io.smallrye.mutiny.Uni
import it.uni.monstertamer.bff.application.exception.UpstreamBadGatewayException
import it.uni.monstertamer.bff.application.exception.UpstreamGatewayException
import it.uni.monstertamer.bff.application.port.outbound.BffBudgetSettings
import it.uni.monstertamer.bff.application.port.outbound.EconomyProgressionGateway
import it.uni.monstertamer.bff.application.port.outbound.UpstreamResult
import it.uni.monstertamer.bff.application.port.outbound.toException
import it.uni.monstertamer.bff.application.result.DegradedServiceNotice
import it.uni.monstertamer.bff.application.result.EnrichedOwnedMonsterResult
import it.uni.monstertamer.bff.application.result.LevelUpgradeQuoteSnapshot
import it.uni.monstertamer.bff.application.result.OwnedMonsterSnapshot
import it.uni.monstertamer.bff.application.result.ScreenWarning
import it.uni.monstertamer.bff.application.result.UpgradeQuoteViewResult
import it.uni.monstertamer.bff.domain.policy.ScreenAggregationPolicy
import it.uni.monstertamer.bff.domain.policy.SectionStatus
import it.uni.monstertamer.bff.domain.policy.UpstreamFailureKind
import it.uni.monstertamer.bff.domain.policy.UpstreamService
import jakarta.enterprise.context.ApplicationScoped
import java.util.UUID

internal data class EnrichedRosterOutcome(
    val monsters: List<EnrichedOwnedMonsterResult>,
    val quoteStatus: SectionStatus,
    val degradedNotice: DegradedServiceNotice?,
    val warning: ScreenWarning?,
)

@ApplicationScoped
class UpgradeQuoteCoordinator(
    private val economyProgressionGateway: EconomyProgressionGateway,
    private val budgetSettings: BffBudgetSettings,
) {
    internal fun enrichRoster(
        monsters: List<OwnedMonsterSnapshot>,
        coins: Long?,
        correlationId: String,
    ): Uni<EnrichedRosterOutcome> {
        val eligibleCandidates = monsters.filter { it.status != STATUS_KNOCKED_DOWN }
        if (eligibleCandidates.isEmpty()) {
            val enriched = monsters.map { monster ->
                toEnrichedMonster(monster, knockedDownQuote())
            }
            return Uni.createFrom().item(
                EnrichedRosterOutcome(
                    monsters = enriched,
                    quoteStatus = SectionStatus.AVAILABLE,
                    degradedNotice = null,
                    warning = null,
                ),
            )
        }

        val quoteUnis: List<Uni<Pair<UUID, UpstreamResult<LevelUpgradeQuoteSnapshot>>>> =
            eligibleCandidates.map { monster ->
                economyProgressionGateway.getLevelUpgradeQuote(monster.id, correlationId)
                    .map { result -> monster.id to result }
            }

        return Uni.join().all(quoteUnis)
            .usingConcurrencyOf(budgetSettings.upgradeQuoteConcurrency().coerceAtLeast(1))
            .andCollectFailures()
            .map { pairs ->
                val resultByMonsterId = pairs.toMap()
                firstAuthFailure(pairs.map { it.second }, correlationId)?.let { throw it }

                var failedCount = 0
                var lastFailure: UpstreamResult.Failed? = null
                val enriched = monsters.map { monster ->
                    if (monster.status == STATUS_KNOCKED_DOWN) {
                        toEnrichedMonster(monster, knockedDownQuote())
                    } else {
                        when (val quoteResult = resultByMonsterId[monster.id]) {
                            is UpstreamResult.Success -> {
                                val quote = quoteResult.value
                                toEnrichedMonster(
                                    monster,
                                    UpgradeQuoteViewResult(
                                        eligible = true,
                                        priceCoins = quote.priceCoins,
                                        successfulUpgradeCount = quote.successfulUpgradeCount,
                                        pricingRuleVersion = quote.pricingRuleVersion,
                                        affordable = ScreenAggregationPolicy.isAffordable(coins, quote.priceCoins),
                                        ineligibilityReason = null,
                                    ),
                                )
                            }
                            is UpstreamResult.DomainRejected -> toEnrichedMonster(
                                monster,
                                UpgradeQuoteViewResult(
                                    eligible = false,
                                    priceCoins = null,
                                    successfulUpgradeCount = null,
                                    pricingRuleVersion = null,
                                    affordable = null,
                                    ineligibilityReason = quoteResult.code,
                                ),
                            )
                            is UpstreamResult.NotFound -> toEnrichedMonster(
                                monster,
                                UpgradeQuoteViewResult(
                                    eligible = false,
                                    priceCoins = null,
                                    successfulUpgradeCount = null,
                                    pricingRuleVersion = null,
                                    affordable = null,
                                    ineligibilityReason = quoteResult.code,
                                ),
                            )
                            is UpstreamResult.Failed -> {
                                failedCount++
                                lastFailure = quoteResult
                                toEnrichedMonster(monster, null)
                            }
                            null -> {
                                failedCount++
                                toEnrichedMonster(monster, null)
                            }
                        }
                    }
                }

                if (failedCount == 0) {
                    EnrichedRosterOutcome(
                        monsters = enriched,
                        quoteStatus = SectionStatus.AVAILABLE,
                        degradedNotice = null,
                        warning = null,
                    )
                } else {
                    val status = if (failedCount == eligibleCandidates.size) {
                        SectionStatus.UNAVAILABLE
                    } else {
                        SectionStatus.PARTIAL
                    }
                    val failureCode = lastFailure?.code ?: "UPSTREAM_UNAVAILABLE"
                    EnrichedRosterOutcome(
                        monsters = enriched,
                        quoteStatus = status,
                        degradedNotice = DegradedServiceNotice(
                            service = UpstreamService.ECONOMY_PROGRESSION,
                            section = "upgradeQuotes",
                            status = status,
                            code = failureCode,
                            message = "One or more level-upgrade quotes are temporarily unavailable",
                        ),
                        warning = ScreenWarning(
                            code = "UPGRADE_QUOTES_UNAVAILABLE",
                            section = "upgradeQuotes",
                            message = "Level-upgrade price quotes could not be loaded for all monsters",
                        ),
                    )
                }
            }
    }

    private fun toEnrichedMonster(
        monster: OwnedMonsterSnapshot,
        quote: UpgradeQuoteViewResult?,
    ): EnrichedOwnedMonsterResult = EnrichedOwnedMonsterResult(
        id = monster.id,
        speciesId = monster.speciesId,
        speciesCode = monster.speciesCode,
        speciesName = monster.speciesName,
        elementType = monster.elementType,
        imageUrl = monster.imageUrl,
        level = monster.level,
        currentHp = monster.currentHp,
        maxHp = monster.maxHp,
        attack = monster.attack,
        speed = monster.speed,
        status = monster.status,
        inTeam = monster.inTeam,
        teamSlotPosition = monster.teamSlotPosition,
        abilities = monster.abilities,
        acquiredAt = monster.acquiredAt,
        updatedAt = monster.updatedAt,
        nextUpgradeQuote = quote,
    )

    private fun knockedDownQuote(): UpgradeQuoteViewResult = UpgradeQuoteViewResult(
        eligible = false,
        priceCoins = null,
        successfulUpgradeCount = null,
        pricingRuleVersion = null,
        affordable = null,
        ineligibilityReason = "MONSTER_KNOCKED_DOWN",
    )

    companion object {
        private const val STATUS_KNOCKED_DOWN = "KNOCKED_DOWN"
    }
}

internal fun firstAuthFailure(
    results: List<UpstreamResult<*>?>,
    correlationId: String,
): UpstreamGatewayException? {
    for (result in results) {
        if (result is UpstreamResult.Failed &&
            (result.kind == UpstreamFailureKind.UNAUTHORIZED || result.kind == UpstreamFailureKind.FORBIDDEN)
        ) {
            return result.toException(correlationId)
        }
    }
    return null
}

internal fun <T> requireSuccess(
    result: UpstreamResult<T>,
    service: UpstreamService,
    correlationId: String,
): T = when (result) {
    is UpstreamResult.Success -> result.value
    is UpstreamResult.Failed -> throw result.toException(correlationId)
    is UpstreamResult.NotFound -> throw UpstreamBadGatewayException(
        service = service,
        code = "UPSTREAM_BAD_GATEWAY",
        detail = "${service.displayName} returned unexpected 404 (${result.code})",
        correlationId = correlationId,
    )
    is UpstreamResult.DomainRejected -> throw UpstreamBadGatewayException(
        service = service,
        code = "UPSTREAM_BAD_GATEWAY",
        detail = "${service.displayName} returned unexpected ${result.statusCode} (${result.code})",
        correlationId = correlationId,
    )
}
