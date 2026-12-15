package it.uni.monstertamer.bff.application.usecase

import io.smallrye.mutiny.Uni
import it.uni.monstertamer.bff.application.exception.UpstreamTimeoutException
import it.uni.monstertamer.bff.application.port.outbound.BffBudgetSettings
import it.uni.monstertamer.bff.application.port.outbound.CollectionTeamGateway
import it.uni.monstertamer.bff.application.port.outbound.EconomyProgressionGateway
import it.uni.monstertamer.bff.application.port.outbound.EncounterGateway
import it.uni.monstertamer.bff.application.port.outbound.UpstreamResult
import it.uni.monstertamer.bff.application.query.GetGamePreparationQuery
import it.uni.monstertamer.bff.application.result.ApplicablePotionResult
import it.uni.monstertamer.bff.application.result.DegradedServiceNotice
import it.uni.monstertamer.bff.application.result.EncounterOptionsSnapshot
import it.uni.monstertamer.bff.application.result.GamePreparationResult
import it.uni.monstertamer.bff.application.result.PotionOptionSnapshot
import it.uni.monstertamer.bff.application.result.PreparationActiveEncounterSection
import it.uni.monstertamer.bff.application.result.PreparationCollectionSection
import it.uni.monstertamer.bff.application.result.PreparationEconomySection
import it.uni.monstertamer.bff.application.result.PreparationEncounterPreviewSection
import it.uni.monstertamer.bff.application.result.PreparationMonsterResult
import it.uni.monstertamer.bff.application.result.PreparationTeamSection
import it.uni.monstertamer.bff.application.result.ScreenWarning
import it.uni.monstertamer.bff.domain.policy.PreviewAvailabilityStatus
import it.uni.monstertamer.bff.domain.policy.ScreenAggregationPolicy
import it.uni.monstertamer.bff.domain.policy.SectionStatus
import it.uni.monstertamer.bff.domain.policy.UpstreamService
import jakarta.enterprise.context.ApplicationScoped

@ApplicationScoped
class GetGamePreparationUseCase(
    private val collectionTeamGateway: CollectionTeamGateway,
    private val economyProgressionGateway: EconomyProgressionGateway,
    private val encounterGateway: EncounterGateway,
    private val upgradeQuoteCoordinator: UpgradeQuoteCoordinator,
    private val budgetSettings: BffBudgetSettings,
) {
    fun execute(query: GetGamePreparationQuery): Uni<GamePreparationResult> {
        val corrId = query.correlationId
        return Uni.combine().all().unis(
            collectionTeamGateway.listRoster(corrId),
            collectionTeamGateway.getCurrentTeam(corrId),
            economyProgressionGateway.getWallet(corrId),
            economyProgressionGateway.getPotionOptions(corrId),
            encounterGateway.getActiveEncounter(corrId),
            encounterGateway.getEncounterOptions(corrId),
        ).asTuple()
            .chain { tuple ->
                val rosterResult = tuple.item1
                val teamResult = tuple.item2
                val walletResult = tuple.item3
                val potionsResult = tuple.item4
                val activeEncounterResult = tuple.item5
                val previewResult = tuple.item6

                firstAuthFailure(
                    listOf(
                        rosterResult,
                        teamResult,
                        walletResult,
                        potionsResult,
                        activeEncounterResult,
                        previewResult,
                    ),
                    corrId,
                )?.let { throw it }

                val roster = requireSuccess(rosterResult, UpstreamService.COLLECTION_TEAM, corrId)
                val team = requireSuccess(teamResult, UpstreamService.COLLECTION_TEAM, corrId)
                val wallet = requireSuccess(walletResult, UpstreamService.ECONOMY_PROGRESSION, corrId)
                val activeEncounter = requireSuccess(activeEncounterResult, UpstreamService.ENCOUNTER, corrId)

                val warnings = mutableListOf<ScreenWarning>()
                val degraded = mutableListOf<DegradedServiceNotice>()

                val (potionsStatus, potions) = resolvePotions(potionsResult, warnings, degraded)
                val previewSection = resolvePreview(previewResult, warnings, degraded)

                upgradeQuoteCoordinator.enrichRoster(roster.monsters, wallet.balanceCoins, corrId)
                    .map { enrichedRoster ->
                        enrichedRoster.degradedNotice?.let(degraded::add)
                        enrichedRoster.warning?.let(warnings::add)

                        val monsters = enrichedRoster.monsters.map { enriched ->
                            val healEligible = ScreenAggregationPolicy.isHealEligible(
                                currentHp = enriched.currentHp,
                                maxHp = enriched.maxHp,
                            )
                            val applicable = potions?.let { catalog ->
                                if (!healEligible) {
                                    emptyList()
                                } else {
                                    catalog.map { potion ->
                                        ApplicablePotionResult(
                                            tier = potion.tier,
                                            priceCoins = potion.priceCoins,
                                            healAmountHp = potion.healAmountHp,
                                            affordable = ScreenAggregationPolicy.isAffordable(
                                                wallet.balanceCoins,
                                                potion.priceCoins,
                                            ) == true,
                                        )
                                    }
                                }
                            }
                            PreparationMonsterResult(
                                monster = enriched,
                                healEligible = healEligible,
                                applicablePotions = applicable,
                            )
                        }

                        val readiness = ScreenAggregationPolicy.resolvePreparationReadiness(
                            hasActiveEncounter = activeEncounter.active,
                            teamValid = team.valid,
                            previewStatus = previewSection.status,
                        )

                        GamePreparationResult(
                            readiness = readiness,
                            economy = PreparationEconomySection(
                                coins = wallet.balanceCoins,
                                potionsStatus = potionsStatus,
                                potions = potions,
                            ),
                            collection = PreparationCollectionSection(
                                upgradeQuotesStatus = enrichedRoster.quoteStatus,
                                totalCount = roster.totalCount,
                                availableCount = roster.availableCount,
                                knockedDownCount = roster.knockedDownCount,
                                monsters = monsters,
                            ),
                            team = PreparationTeamSection(
                                status = SectionStatus.AVAILABLE,
                                data = team,
                            ),
                            activeEncounter = PreparationActiveEncounterSection(
                                active = activeEncounter.active,
                                encounter = if (activeEncounter.active) activeEncounter.encounter else null,
                            ),
                            encounterPreview = previewSection,
                            warnings = warnings,
                            degradedServices = degraded,
                        )
                    }
            }
            .ifNoItem().after(budgetSettings.overallBudget()).failWith {
                UpstreamTimeoutException(
                    service = UpstreamService.COLLECTION_TEAM,
                    code = "UPSTREAM_TIMEOUT",
                    detail = "Game preparation exceeded overall time budget",
                    correlationId = corrId,
                )
            }
    }

    private fun resolvePotions(
        result: UpstreamResult<List<PotionOptionSnapshot>>,
        warnings: MutableList<ScreenWarning>,
        degraded: MutableList<DegradedServiceNotice>,
    ): Pair<SectionStatus, List<PotionOptionSnapshot>?> = when (result) {
        is UpstreamResult.Success -> SectionStatus.AVAILABLE to result.value
        is UpstreamResult.NotFound -> {
            degraded.add(
                DegradedServiceNotice(
                    service = UpstreamService.ECONOMY_PROGRESSION,
                    section = "potions",
                    status = SectionStatus.UNAVAILABLE,
                    code = result.code,
                    message = result.detail,
                ),
            )
            warnings.add(
                ScreenWarning(
                    code = "POTIONS_UNAVAILABLE",
                    section = "potions",
                    message = "Healing potion catalog is temporarily unavailable",
                ),
            )
            SectionStatus.UNAVAILABLE to null
        }
        is UpstreamResult.DomainRejected -> {
            degraded.add(
                DegradedServiceNotice(
                    service = UpstreamService.ECONOMY_PROGRESSION,
                    section = "potions",
                    status = SectionStatus.UNAVAILABLE,
                    code = result.code,
                    message = result.detail,
                ),
            )
            warnings.add(
                ScreenWarning(
                    code = "POTIONS_UNAVAILABLE",
                    section = "potions",
                    message = result.detail,
                ),
            )
            SectionStatus.UNAVAILABLE to null
        }
        is UpstreamResult.Failed -> {
            degraded.add(
                DegradedServiceNotice(
                    service = UpstreamService.ECONOMY_PROGRESSION,
                    section = "potions",
                    status = SectionStatus.UNAVAILABLE,
                    code = result.code,
                    message = result.detail,
                ),
            )
            warnings.add(
                ScreenWarning(
                    code = "POTIONS_UNAVAILABLE",
                    section = "potions",
                    message = "Healing potion catalog is temporarily unavailable",
                ),
            )
            SectionStatus.UNAVAILABLE to null
        }
    }

    private fun resolvePreview(
        result: UpstreamResult<EncounterOptionsSnapshot>,
        warnings: MutableList<ScreenWarning>,
        degraded: MutableList<DegradedServiceNotice>,
    ): PreparationEncounterPreviewSection = when (result) {
        is UpstreamResult.Success -> PreparationEncounterPreviewSection(
            status = PreviewAvailabilityStatus.AVAILABLE,
            blockedCode = null,
            blockedDetail = null,
            data = result.value,
        )
        is UpstreamResult.DomainRejected -> {
            val previewStatus = ScreenAggregationPolicy.classifyPreviewRejection(result.statusCode, result.code)
            PreparationEncounterPreviewSection(
                status = previewStatus,
                blockedCode = result.code,
                blockedDetail = result.detail,
                data = null,
            )
        }
        is UpstreamResult.NotFound -> {
            degraded.add(
                DegradedServiceNotice(
                    service = UpstreamService.ENCOUNTER,
                    section = "encounterPreview",
                    status = SectionStatus.UNAVAILABLE,
                    code = result.code,
                    message = result.detail,
                ),
            )
            warnings.add(
                ScreenWarning(
                    code = "ENCOUNTER_PREVIEW_UNAVAILABLE",
                    section = "encounterPreview",
                    message = "Encounter preview is temporarily unavailable",
                ),
            )
            PreparationEncounterPreviewSection(
                status = PreviewAvailabilityStatus.UNAVAILABLE,
                blockedCode = result.code,
                blockedDetail = result.detail,
                data = null,
            )
        }
        is UpstreamResult.Failed -> {
            degraded.add(
                DegradedServiceNotice(
                    service = UpstreamService.ENCOUNTER,
                    section = "encounterPreview",
                    status = SectionStatus.UNAVAILABLE,
                    code = result.code,
                    message = result.detail,
                ),
            )
            warnings.add(
                ScreenWarning(
                    code = "ENCOUNTER_PREVIEW_UNAVAILABLE",
                    section = "encounterPreview",
                    message = "Encounter preview is temporarily unavailable",
                ),
            )
            PreparationEncounterPreviewSection(
                status = PreviewAvailabilityStatus.UNAVAILABLE,
                blockedCode = result.code,
                blockedDetail = result.detail,
                data = null,
            )
        }
    }
}
