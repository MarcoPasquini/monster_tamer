package it.uni.monstertamer.bff.application.usecase

import io.smallrye.mutiny.Uni
import it.uni.monstertamer.bff.application.exception.UpstreamTimeoutException
import it.uni.monstertamer.bff.application.port.outbound.BffBudgetSettings
import it.uni.monstertamer.bff.application.port.outbound.CollectionTeamGateway
import it.uni.monstertamer.bff.application.port.outbound.EconomyProgressionGateway
import it.uni.monstertamer.bff.application.port.outbound.EncounterGateway
import it.uni.monstertamer.bff.application.port.outbound.EncounterHistoryGateway
import it.uni.monstertamer.bff.application.port.outbound.MonsterCatalogGateway
import it.uni.monstertamer.bff.application.port.outbound.PlayerProfileGateway
import it.uni.monstertamer.bff.application.port.outbound.UpstreamResult
import it.uni.monstertamer.bff.application.query.GetGameBootstrapQuery
import it.uni.monstertamer.bff.application.result.ActiveEncounterSnapshot
import it.uni.monstertamer.bff.application.result.BootstrapCollectionSection
import it.uni.monstertamer.bff.application.result.BootstrapEconomySection
import it.uni.monstertamer.bff.application.result.BootstrapEncounterSection
import it.uni.monstertamer.bff.application.result.BootstrapFriendsSection
import it.uni.monstertamer.bff.application.result.BootstrapOnboardingSection
import it.uni.monstertamer.bff.application.result.BootstrapProfileSection
import it.uni.monstertamer.bff.application.result.BootstrapTeamSection
import it.uni.monstertamer.bff.application.result.DailyBonusSnapshot
import it.uni.monstertamer.bff.application.result.DegradedServiceNotice
import it.uni.monstertamer.bff.application.result.EncounterHistoryListSnapshot
import it.uni.monstertamer.bff.application.result.FriendsOverviewSnapshot
import it.uni.monstertamer.bff.application.result.GameBootstrapResult
import it.uni.monstertamer.bff.application.result.PlayerProfileSnapshot
import it.uni.monstertamer.bff.application.result.PotionOptionSnapshot
import it.uni.monstertamer.bff.application.result.RosterSnapshot
import it.uni.monstertamer.bff.application.result.ScreenWarning
import it.uni.monstertamer.bff.application.result.SettlementStatusSnapshot
import it.uni.monstertamer.bff.application.result.TeamSnapshot
import it.uni.monstertamer.bff.application.result.WalletSnapshot
import it.uni.monstertamer.bff.domain.policy.EncounterContextState
import it.uni.monstertamer.bff.domain.policy.OnboardingNextStep
import it.uni.monstertamer.bff.domain.policy.ScreenAggregationPolicy
import it.uni.monstertamer.bff.domain.policy.SectionStatus
import it.uni.monstertamer.bff.domain.policy.UpstreamService
import jakarta.enterprise.context.ApplicationScoped
import java.util.UUID

@ApplicationScoped
class GetGameBootstrapUseCase(
    private val playerProfileGateway: PlayerProfileGateway,
    private val monsterCatalogGateway: MonsterCatalogGateway,
    private val collectionTeamGateway: CollectionTeamGateway,
    private val economyProgressionGateway: EconomyProgressionGateway,
    private val encounterGateway: EncounterGateway,
    private val encounterHistoryGateway: EncounterHistoryGateway,
    private val upgradeQuoteCoordinator: UpgradeQuoteCoordinator,
    private val budgetSettings: BffBudgetSettings,
) {
    fun execute(query: GetGameBootstrapQuery): Uni<GameBootstrapResult> {
        val corrId = query.correlationId
        val coreGroup = Uni.combine().all().unis(
            playerProfileGateway.getMyProfile(corrId),
            playerProfileGateway.getFriendsOverview(corrId),
            collectionTeamGateway.listRoster(corrId),
            collectionTeamGateway.getCurrentTeam(corrId),
            economyProgressionGateway.getWallet(corrId),
        ).asTuple()

        val secondaryGroup = Uni.combine().all().unis(
            economyProgressionGateway.getDailyBonusStatus(corrId),
            economyProgressionGateway.getPotionOptions(corrId),
            encounterGateway.getActiveEncounter(corrId),
            encounterHistoryGateway.listRecentHistory(budgetSettings.bootstrapHistoryLimit(), corrId),
            fetchOptionalSettlement(query.pendingEncounterId, corrId),
        ).asTuple()

        return Uni.combine().all().unis(coreGroup, secondaryGroup).asTuple()
            .chain { combined ->
                val core = combined.item1
                val secondary = combined.item2
                val phase1 = Phase1Results(
                    profile = core.item1,
                    friends = core.item2,
                    roster = core.item3,
                    team = core.item4,
                    wallet = core.item5,
                    dailyBonus = secondary.item1,
                    potions = secondary.item2,
                    activeEncounter = secondary.item3,
                    recentHistory = secondary.item4,
                    pendingSettlement = secondary.item5,
                )

                firstAuthFailure(
                    listOf(
                        phase1.profile,
                        phase1.friends,
                        phase1.roster,
                        phase1.team,
                        phase1.wallet,
                        phase1.dailyBonus,
                        phase1.potions,
                        phase1.activeEncounter,
                        phase1.recentHistory,
                        phase1.pendingSettlement,
                    ),
                    corrId,
                )?.let { throw it }

                val profile = requireSuccess(phase1.profile, UpstreamService.PLAYER_PROFILE, corrId)
                if (!profile.initialized) {
                    buildUninitializedBootstrap(profile, phase1, corrId)
                } else {
                    buildInitializedBootstrap(query, profile, phase1, corrId)
                }
            }
            .ifNoItem().after(budgetSettings.overallBudget()).failWith {
                UpstreamTimeoutException(
                    service = UpstreamService.PLAYER_PROFILE,
                    code = "UPSTREAM_TIMEOUT",
                    detail = "Game bootstrap exceeded overall time budget",
                    correlationId = corrId,
                )
            }
    }

    private fun fetchOptionalSettlement(
        pendingEncounterId: UUID?,
        correlationId: String,
    ): Uni<out UpstreamResult<SettlementStatusSnapshot>?> = if (pendingEncounterId != null) {
        economyProgressionGateway.getEncounterSettlementStatus(pendingEncounterId, correlationId)
    } else {
        Uni.createFrom().nullItem()
    }

    private fun buildUninitializedBootstrap(
        profile: PlayerProfileSnapshot,
        phase1: Phase1Results,
        correlationId: String,
    ): Uni<GameBootstrapResult> = monsterCatalogGateway.listSpecies(correlationId).map { catalogResult ->
        firstAuthFailure(listOf(catalogResult), correlationId)?.let { throw it }

        val warnings = mutableListOf<ScreenWarning>()
        val degraded = mutableListOf<DegradedServiceNotice>()

        val friendsSection = resolveUninitializedOptionalFriends(phase1.friends, warnings, degraded)
        val walletSection = resolveUninitializedSection(phase1.wallet, UpstreamService.ECONOMY_PROGRESSION, "wallet", warnings, degraded)
        val dailyBonusSection = resolveUninitializedSection(phase1.dailyBonus, UpstreamService.ECONOMY_PROGRESSION, "dailyBonus", warnings, degraded)
        val potionsSection = resolveOptionalSection(phase1.potions, UpstreamService.ECONOMY_PROGRESSION, "potions", warnings, degraded)
        val rosterSection = resolveUninitializedSection(phase1.roster, UpstreamService.COLLECTION_TEAM, "collection", warnings, degraded)
        val teamSection = resolveUninitializedSection(phase1.team, UpstreamService.COLLECTION_TEAM, "team", warnings, degraded)
        val activeEncSection = resolveUninitializedSection(phase1.activeEncounter, UpstreamService.ENCOUNTER, "activeEncounter", warnings, degraded)
        val historySection = resolveUninitializedSection(phase1.recentHistory, UpstreamService.ENCOUNTER_HISTORY, "history", warnings, degraded)

        val (starterStatus, starters) = when (catalogResult) {
            is UpstreamResult.Success -> SectionStatus.AVAILABLE to catalogResult.value
            is UpstreamResult.NotFound -> {
                degraded.add(
                    DegradedServiceNotice(
                        service = UpstreamService.MONSTER_CATALOG,
                        section = "starterCatalog",
                        status = SectionStatus.UNAVAILABLE,
                        code = catalogResult.code,
                        message = catalogResult.detail,
                    ),
                )
                warnings.add(
                    ScreenWarning(
                        code = "STARTER_CATALOG_UNAVAILABLE",
                        section = "onboarding",
                        message = "Starter species catalog is temporarily unavailable",
                    ),
                )
                SectionStatus.UNAVAILABLE to null
            }
            is UpstreamResult.DomainRejected -> {
                degraded.add(
                    DegradedServiceNotice(
                        service = UpstreamService.MONSTER_CATALOG,
                        section = "starterCatalog",
                        status = SectionStatus.UNAVAILABLE,
                        code = catalogResult.code,
                        message = catalogResult.detail,
                    ),
                )
                warnings.add(
                    ScreenWarning(
                        code = "STARTER_CATALOG_UNAVAILABLE",
                        section = "onboarding",
                        message = "Starter species catalog is temporarily unavailable",
                    ),
                )
                SectionStatus.UNAVAILABLE to null
            }
            is UpstreamResult.Failed -> {
                degraded.add(
                    DegradedServiceNotice(
                        service = UpstreamService.MONSTER_CATALOG,
                        section = "starterCatalog",
                        status = SectionStatus.UNAVAILABLE,
                        code = catalogResult.code,
                        message = catalogResult.detail,
                    ),
                )
                warnings.add(
                    ScreenWarning(
                        code = "STARTER_CATALOG_UNAVAILABLE",
                        section = "onboarding",
                        message = "Starter species catalog is temporarily unavailable",
                    ),
                )
                SectionStatus.UNAVAILABLE to null
            }
        }

        val nextStep = ScreenAggregationPolicy.resolveOnboardingNextStep(
            initialized = profile.initialized,
            initializationStatus = profile.initializationStatus,
        )
        val bootstrapState = ScreenAggregationPolicy.resolveBootstrapState(
            initialized = profile.initialized,
            initializationStatus = profile.initializationStatus,
            encounterState = EncounterContextState.NOT_INITIALIZED,
        )

        GameBootstrapResult(
            bootstrapState = bootstrapState,
            onboardingRequired = true,
            profile = BootstrapProfileSection(status = SectionStatus.AVAILABLE, data = profile),
            friends = friendsSection,
            onboarding = BootstrapOnboardingSection(
                nextStep = nextStep,
                starterCatalogStatus = starterStatus,
                availableStarters = starters,
            ),
            economy = BootstrapEconomySection(
                walletStatus = walletSection.first,
                coins = walletSection.second?.balanceCoins,
                dailyBonusStatus = dailyBonusSection.first,
                dailyBonus = dailyBonusSection.second,
                potionsStatus = potionsSection.first,
                potions = potionsSection.second,
            ),
            collection = BootstrapCollectionSection(
                status = rosterSection.first,
                upgradeQuotesStatus = SectionStatus.NOT_INITIALIZED,
                totalCount = rosterSection.second?.totalCount,
                availableCount = rosterSection.second?.availableCount,
                knockedDownCount = rosterSection.second?.knockedDownCount,
                monsters = null,
            ),
            team = BootstrapTeamSection(
                status = teamSection.first,
                data = teamSection.second,
            ),
            encounter = BootstrapEncounterSection(
                state = EncounterContextState.NOT_INITIALIZED,
                activeEncounterStatus = activeEncSection.first,
                activeEncounter = null,
                pendingSettlementStatus = SectionStatus.NOT_INITIALIZED,
                pendingSettlement = null,
                historyStatus = historySection.first,
                recentHistory = historySection.second,
                latestCompletedEncounter = null,
            ),
            warnings = warnings,
            degradedServices = degraded,
        )
    }

    private fun buildInitializedBootstrap(
        query: GetGameBootstrapQuery,
        profile: PlayerProfileSnapshot,
        phase1: Phase1Results,
        correlationId: String,
    ): Uni<GameBootstrapResult> {
        val roster = requireSuccess(phase1.roster, UpstreamService.COLLECTION_TEAM, correlationId)
        val team = requireSuccess(phase1.team, UpstreamService.COLLECTION_TEAM, correlationId)
        val wallet = requireSuccess(phase1.wallet, UpstreamService.ECONOMY_PROGRESSION, correlationId)
        val activeEncounter = requireSuccess(phase1.activeEncounter, UpstreamService.ENCOUNTER, correlationId)

        val warnings = mutableListOf<ScreenWarning>()
        val degraded = mutableListOf<DegradedServiceNotice>()

        val friendsSection = resolveInitializedFriends(phase1.friends, warnings, degraded)
        val dailyBonusPair = resolveOptionalSection(phase1.dailyBonus, UpstreamService.ECONOMY_PROGRESSION, "dailyBonus", warnings, degraded)
        val potionsPair = resolveOptionalSection(phase1.potions, UpstreamService.ECONOMY_PROGRESSION, "potions", warnings, degraded)
        val historyPair = resolveOptionalSection(phase1.recentHistory, UpstreamService.ENCOUNTER_HISTORY, "history", warnings, degraded)

        val encounterResolution = resolveEncounterContext(
            pendingEncounterId = query.pendingEncounterId,
            activeEncounter = activeEncounter,
            pendingSettlementResult = phase1.pendingSettlement,
            historyStatus = historyPair.first,
            recentHistory = historyPair.second,
            warnings = warnings,
            degraded = degraded,
        )

        return upgradeQuoteCoordinator.enrichRoster(roster.monsters, wallet.balanceCoins, correlationId)
            .map { enrichedRoster ->
                enrichedRoster.degradedNotice?.let(degraded::add)
                enrichedRoster.warning?.let(warnings::add)

                val bootstrapState = ScreenAggregationPolicy.resolveBootstrapState(
                    initialized = profile.initialized,
                    initializationStatus = profile.initializationStatus,
                    encounterState = encounterResolution.state,
                )

                GameBootstrapResult(
                    bootstrapState = bootstrapState,
                    onboardingRequired = false,
                    profile = BootstrapProfileSection(status = SectionStatus.AVAILABLE, data = profile),
                    friends = friendsSection,
                    onboarding = BootstrapOnboardingSection(
                        nextStep = OnboardingNextStep.NONE,
                        starterCatalogStatus = SectionStatus.SKIPPED,
                        availableStarters = null,
                    ),
                    economy = BootstrapEconomySection(
                        walletStatus = SectionStatus.AVAILABLE,
                        coins = wallet.balanceCoins,
                        dailyBonusStatus = dailyBonusPair.first,
                        dailyBonus = dailyBonusPair.second,
                        potionsStatus = potionsPair.first,
                        potions = potionsPair.second,
                    ),
                    collection = BootstrapCollectionSection(
                        status = SectionStatus.AVAILABLE,
                        upgradeQuotesStatus = enrichedRoster.quoteStatus,
                        totalCount = roster.totalCount,
                        availableCount = roster.availableCount,
                        knockedDownCount = roster.knockedDownCount,
                        monsters = enrichedRoster.monsters,
                    ),
                    team = BootstrapTeamSection(
                        status = SectionStatus.AVAILABLE,
                        data = team,
                    ),
                    encounter = BootstrapEncounterSection(
                        state = encounterResolution.state,
                        activeEncounterStatus = SectionStatus.AVAILABLE,
                        activeEncounter = if (activeEncounter.active) activeEncounter.encounter else null,
                        pendingSettlementStatus = encounterResolution.pendingSettlementStatus,
                        pendingSettlement = encounterResolution.pendingSettlement,
                        historyStatus = historyPair.first,
                        recentHistory = historyPair.second,
                        latestCompletedEncounter = historyPair.second?.entries?.firstOrNull(),
                    ),
                    warnings = warnings,
                    degradedServices = degraded,
                )
            }
    }

    private fun resolveEncounterContext(
        pendingEncounterId: UUID?,
        activeEncounter: ActiveEncounterSnapshot,
        pendingSettlementResult: UpstreamResult<SettlementStatusSnapshot>?,
        historyStatus: SectionStatus,
        recentHistory: EncounterHistoryListSnapshot?,
        warnings: MutableList<ScreenWarning>,
        degraded: MutableList<DegradedServiceNotice>,
    ): EncounterResolution {
        if (activeEncounter.active) {
            return EncounterResolution(
                state = EncounterContextState.ACTIVE,
                pendingSettlementStatus = SectionStatus.SKIPPED,
                pendingSettlement = null,
            )
        }
        if (pendingEncounterId == null || pendingSettlementResult == null) {
            return EncounterResolution(
                state = EncounterContextState.IDLE,
                pendingSettlementStatus = SectionStatus.SKIPPED,
                pendingSettlement = null,
            )
        }
        return when (pendingSettlementResult) {
            is UpstreamResult.Success -> {
                val settlement = pendingSettlementResult.value
                val state = when (settlement.status.uppercase()) {
                    "FAILED" -> EncounterContextState.SETTLEMENT_FAILED
                    "COMPLETED" -> {
                        val recordedInHistory = recentHistory?.entries?.any { it.encounterId == pendingEncounterId } == true
                        if (recordedInHistory) {
                            EncounterContextState.IDLE
                        } else {
                            if (historyStatus == SectionStatus.AVAILABLE) {
                                warnings.add(
                                    ScreenWarning(
                                        code = "SETTLEMENT_HISTORY_PENDING",
                                        section = "encounter",
                                        message = "Encounter settlement completed; history projection is still synchronizing",
                                    ),
                                )
                            }
                            EncounterContextState.SETTLEMENT_PENDING
                        }
                    }
                    else -> {
                        warnings.add(
                            ScreenWarning(
                                code = "SETTLEMENT_PENDING",
                                section = "encounter",
                                message = "Recent encounter settlement is still in progress",
                            ),
                        )
                        EncounterContextState.SETTLEMENT_PENDING
                    }
                }
                EncounterResolution(
                    state = state,
                    pendingSettlementStatus = SectionStatus.AVAILABLE,
                    pendingSettlement = settlement,
                )
            }
            is UpstreamResult.NotFound -> {
                warnings.add(
                    ScreenWarning(
                        code = "SETTLEMENT_PENDING",
                        section = "encounter",
                        message = "Recent encounter settlement has not yet been materialized",
                    ),
                )
                EncounterResolution(
                    state = EncounterContextState.SETTLEMENT_PENDING,
                    pendingSettlementStatus = SectionStatus.UNAVAILABLE,
                    pendingSettlement = null,
                )
            }
            is UpstreamResult.DomainRejected -> {
                warnings.add(
                    ScreenWarning(
                        code = "SETTLEMENT_STATUS_UNAVAILABLE",
                        section = "encounter",
                        message = pendingSettlementResult.detail,
                    ),
                )
                EncounterResolution(
                    state = EncounterContextState.SETTLEMENT_PENDING,
                    pendingSettlementStatus = SectionStatus.UNAVAILABLE,
                    pendingSettlement = null,
                )
            }
            is UpstreamResult.Failed -> {
                degraded.add(
                    DegradedServiceNotice(
                        service = UpstreamService.ECONOMY_PROGRESSION,
                        section = "pendingSettlement",
                        status = SectionStatus.UNAVAILABLE,
                        code = pendingSettlementResult.code,
                        message = pendingSettlementResult.detail,
                    ),
                )
                warnings.add(
                    ScreenWarning(
                        code = "SETTLEMENT_STATUS_UNAVAILABLE",
                        section = "encounter",
                        message = "Unable to check pending encounter settlement status",
                    ),
                )
                EncounterResolution(
                    state = EncounterContextState.SETTLEMENT_PENDING,
                    pendingSettlementStatus = SectionStatus.UNAVAILABLE,
                    pendingSettlement = null,
                )
            }
        }
    }

    private fun resolveUninitializedOptionalFriends(
        result: UpstreamResult<FriendsOverviewSnapshot>,
        warnings: MutableList<ScreenWarning>,
        degraded: MutableList<DegradedServiceNotice>,
    ): BootstrapFriendsSection {
        val resolved = resolveUninitializedSection(result, UpstreamService.PLAYER_PROFILE, "friends", warnings, degraded)
        return BootstrapFriendsSection(
            status = resolved.first,
            data = resolved.second,
        )
    }

    private fun resolveInitializedFriends(
        result: UpstreamResult<FriendsOverviewSnapshot>,
        warnings: MutableList<ScreenWarning>,
        degraded: MutableList<DegradedServiceNotice>,
    ): BootstrapFriendsSection {
        val resolved = resolveOptionalSection(result, UpstreamService.PLAYER_PROFILE, "friends", warnings, degraded)
        return BootstrapFriendsSection(
            status = resolved.first,
            data = resolved.second,
        )
    }

    private fun <T> resolveUninitializedSection(
        result: UpstreamResult<T>,
        service: UpstreamService,
        section: String,
        warnings: MutableList<ScreenWarning>,
        degraded: MutableList<DegradedServiceNotice>,
    ): Pair<SectionStatus, T?> = when (result) {
        is UpstreamResult.Success -> SectionStatus.AVAILABLE to result.value
        is UpstreamResult.NotFound -> SectionStatus.NOT_INITIALIZED to null
        is UpstreamResult.DomainRejected -> SectionStatus.NOT_INITIALIZED to null
        is UpstreamResult.Failed -> {
            degraded.add(
                DegradedServiceNotice(
                    service = service,
                    section = section,
                    status = SectionStatus.UNAVAILABLE,
                    code = result.code,
                    message = result.detail,
                ),
            )
            warnings.add(
                ScreenWarning(
                    code = "${section.uppercase()}_UNAVAILABLE",
                    section = section,
                    message = "${service.displayName} is temporarily unavailable",
                ),
            )
            SectionStatus.UNAVAILABLE to null
        }
    }

    private fun <T> resolveOptionalSection(
        result: UpstreamResult<T>,
        service: UpstreamService,
        section: String,
        warnings: MutableList<ScreenWarning>,
        degraded: MutableList<DegradedServiceNotice>,
    ): Pair<SectionStatus, T?> = when (result) {
        is UpstreamResult.Success -> SectionStatus.AVAILABLE to result.value
        is UpstreamResult.NotFound -> {
            degraded.add(
                DegradedServiceNotice(
                    service = service,
                    section = section,
                    status = SectionStatus.UNAVAILABLE,
                    code = result.code,
                    message = result.detail,
                ),
            )
            warnings.add(
                ScreenWarning(
                    code = "${section.uppercase()}_UNAVAILABLE",
                    section = section,
                    message = "${service.displayName} returned not found for $section",
                ),
            )
            SectionStatus.UNAVAILABLE to null
        }
        is UpstreamResult.DomainRejected -> {
            degraded.add(
                DegradedServiceNotice(
                    service = service,
                    section = section,
                    status = SectionStatus.UNAVAILABLE,
                    code = result.code,
                    message = result.detail,
                ),
            )
            warnings.add(
                ScreenWarning(
                    code = "${section.uppercase()}_UNAVAILABLE",
                    section = section,
                    message = result.detail,
                ),
            )
            SectionStatus.UNAVAILABLE to null
        }
        is UpstreamResult.Failed -> {
            degraded.add(
                DegradedServiceNotice(
                    service = service,
                    section = section,
                    status = SectionStatus.UNAVAILABLE,
                    code = result.code,
                    message = result.detail,
                ),
            )
            warnings.add(
                ScreenWarning(
                    code = "${section.uppercase()}_UNAVAILABLE",
                    section = section,
                    message = "${service.displayName} is temporarily unavailable",
                ),
            )
            SectionStatus.UNAVAILABLE to null
        }
    }

    private data class Phase1Results(
        val profile: UpstreamResult<PlayerProfileSnapshot>,
        val friends: UpstreamResult<FriendsOverviewSnapshot>,
        val roster: UpstreamResult<RosterSnapshot>,
        val team: UpstreamResult<TeamSnapshot>,
        val wallet: UpstreamResult<WalletSnapshot>,
        val dailyBonus: UpstreamResult<DailyBonusSnapshot>,
        val potions: UpstreamResult<List<PotionOptionSnapshot>>,
        val activeEncounter: UpstreamResult<ActiveEncounterSnapshot>,
        val recentHistory: UpstreamResult<EncounterHistoryListSnapshot>,
        val pendingSettlement: UpstreamResult<SettlementStatusSnapshot>?,
    )

    private data class EncounterResolution(
        val state: EncounterContextState,
        val pendingSettlementStatus: SectionStatus,
        val pendingSettlement: SettlementStatusSnapshot?,
    )
}
