package it.uni.monstertamer.bff.application.usecase

import io.smallrye.mutiny.Uni
import it.uni.monstertamer.bff.application.exception.UpstreamAuthenticationException
import it.uni.monstertamer.bff.application.exception.UpstreamAuthorizationException
import it.uni.monstertamer.bff.application.exception.UpstreamServiceUnavailableException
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
import it.uni.monstertamer.bff.application.result.DailyBonusSnapshot
import it.uni.monstertamer.bff.application.result.EncounterHistoryListSnapshot
import it.uni.monstertamer.bff.application.result.EncounterHistorySummarySnapshot
import it.uni.monstertamer.bff.application.result.EncounterOptionsSnapshot
import it.uni.monstertamer.bff.application.result.FriendsOverviewSnapshot
import it.uni.monstertamer.bff.application.result.HistoryConsequenceSummarySnapshot
import it.uni.monstertamer.bff.application.result.HistoryOpponentSummarySnapshot
import it.uni.monstertamer.bff.application.result.HistoryRewardSummarySnapshot
import it.uni.monstertamer.bff.application.result.LevelUpgradeQuoteSnapshot
import it.uni.monstertamer.bff.application.result.OwnedMonsterSnapshot
import it.uni.monstertamer.bff.application.result.PlayerProfileSnapshot
import it.uni.monstertamer.bff.application.result.PotionOptionSnapshot
import it.uni.monstertamer.bff.application.result.RosterSnapshot
import it.uni.monstertamer.bff.application.result.SettlementStatusSnapshot
import it.uni.monstertamer.bff.application.result.SpeciesStatsResult
import it.uni.monstertamer.bff.application.result.StarterSpeciesSnapshot
import it.uni.monstertamer.bff.application.result.TeamSlotSnapshot
import it.uni.monstertamer.bff.application.result.TeamSnapshot
import it.uni.monstertamer.bff.application.result.WalletSnapshot
import it.uni.monstertamer.bff.domain.policy.BootstrapState
import it.uni.monstertamer.bff.domain.policy.EncounterContextState
import it.uni.monstertamer.bff.domain.policy.OnboardingNextStep
import it.uni.monstertamer.bff.domain.policy.SectionStatus
import it.uni.monstertamer.bff.domain.policy.UpstreamFailureKind
import it.uni.monstertamer.bff.domain.policy.UpstreamService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

class GetGameBootstrapUseCaseTest {
    private val playerId = UUID.randomUUID()
    private val monster1Id = UUID.randomUUID()
    private val monster2Id = UUID.randomUUID()
    private val speciesId = UUID.randomUUID()

    private val budget = object : BffBudgetSettings {
        override fun callTimeout(): Duration = Duration.ofSeconds(2)
        override fun overallBudget(): Duration = Duration.ofSeconds(5)
        override fun safeGetMaxRetries(): Int = 0
        override fun upgradeQuoteConcurrency(): Int = 4
        override fun bootstrapHistoryLimit(): Int = 5
        override fun friendRequestsPreviewLimit(): Int = 5
    }

    @Test
    fun `aggregates initialized player state and skips upgrade quote call for knocked-down monster`() {
        val quoteCalls = mutableListOf<UUID>()
        val useCase = buildUseCase(
            quoteHandler = { id ->
                quoteCalls.add(id)
                Uni.createFrom().item(
                    UpstreamResult.Success(
                        LevelUpgradeQuoteSnapshot(id, 3, 500L, 0, "v1"),
                    ),
                )
            },
        )

        val result = useCase.execute(GetGameBootstrapQuery(playerId, null, "corr-boot-1"))
            .await().indefinitely()

        assertEquals(BootstrapState.READY, result.bootstrapState)
        assertFalse(result.onboardingRequired)
        assertEquals(SectionStatus.AVAILABLE, result.profile.status)
        assertEquals(SectionStatus.AVAILABLE, result.friends.status)
        assertEquals(SectionStatus.SKIPPED, result.onboarding.starterCatalogStatus)
        assertEquals(250L, result.economy.coins)
        assertEquals(SectionStatus.AVAILABLE, result.collection.status)
        assertEquals(SectionStatus.AVAILABLE, result.collection.upgradeQuotesStatus)
        assertEquals(listOf(monster1Id), quoteCalls)
        assertEquals(true, result.collection.monsters?.get(0)?.nextUpgradeQuote?.eligible)
        assertEquals(false, result.collection.monsters?.get(0)?.nextUpgradeQuote?.affordable)
        assertEquals(false, result.collection.monsters?.get(1)?.nextUpgradeQuote?.eligible)
        assertEquals("MONSTER_KNOCKED_DOWN", result.collection.monsters?.get(1)?.nextUpgradeQuote?.ineligibilityReason)
        assertTrue(result.warnings.isEmpty())
        assertTrue(result.degradedServices.isEmpty())
    }

    @Test
    fun `handles uninitialized player with downstream 404s and loads starter catalog`() {
        val useCase = buildUseCase(
            profile = sampleProfile(initialized = false, status = "NOT_STARTED"),
            friends = UpstreamResult.NotFound(UpstreamService.PLAYER_PROFILE, "PLAYER_NOT_INITIALIZED", "not init"),
            roster = UpstreamResult.NotFound(UpstreamService.COLLECTION_TEAM, "ROSTER_NOT_FOUND", "not found"),
            team = UpstreamResult.NotFound(UpstreamService.COLLECTION_TEAM, "TEAM_NOT_FOUND", "not found"),
            wallet = UpstreamResult.NotFound(UpstreamService.ECONOMY_PROGRESSION, "WALLET_NOT_FOUND", "not found"),
            dailyBonus = UpstreamResult.NotFound(UpstreamService.ECONOMY_PROGRESSION, "WALLET_NOT_FOUND", "not found"),
            activeEncounter = UpstreamResult.NotFound(UpstreamService.ENCOUNTER, "NOT_FOUND", "none"),
            history = UpstreamResult.NotFound(UpstreamService.ENCOUNTER_HISTORY, "NOT_FOUND", "none"),
        )

        val result = useCase.execute(GetGameBootstrapQuery(playerId, null, "corr-uninit"))
            .await().indefinitely()

        assertEquals(BootstrapState.ONBOARDING_REQUIRED, result.bootstrapState)
        assertTrue(result.onboardingRequired)
        assertEquals(OnboardingNextStep.SELECT_STARTER, result.onboarding.nextStep)
        assertEquals(SectionStatus.AVAILABLE, result.onboarding.starterCatalogStatus)
        assertEquals(1, result.onboarding.availableStarters?.size)
        assertEquals(SectionStatus.NOT_INITIALIZED, result.collection.status)
        assertEquals(SectionStatus.NOT_INITIALIZED, result.economy.walletStatus)
        assertEquals(EncounterContextState.NOT_INITIALIZED, result.encounter.state)
        assertTrue(result.warnings.isEmpty())
        assertTrue(result.degradedServices.isEmpty())
    }

    @Test
    fun `degrades gracefully when encounter-history fails and marks pending settlement`() {
        val pendingEncounterId = UUID.randomUUID()
        val useCase = buildUseCase(
            history = UpstreamResult.Failed(
                service = UpstreamService.ENCOUNTER_HISTORY,
                kind = UpstreamFailureKind.SERVICE_UNAVAILABLE,
                code = "UPSTREAM_UNAVAILABLE",
                detail = "History unavailable",
            ),
            settlement = UpstreamResult.Success(
                SettlementStatusSnapshot(
                    encounterId = pendingEncounterId,
                    settlementId = UUID.randomUUID(),
                    status = "PENDING",
                    outcome = "VICTORY",
                    completedAt = Instant.now(),
                    settledAt = null,
                    rewards = null,
                    consequences = null,
                ),
            ),
        )

        val result = useCase.execute(GetGameBootstrapQuery(playerId, pendingEncounterId, "corr-degrade"))
            .await().indefinitely()

        assertEquals(BootstrapState.SETTLEMENT_PENDING, result.bootstrapState)
        assertEquals(EncounterContextState.SETTLEMENT_PENDING, result.encounter.state)
        assertEquals(SectionStatus.UNAVAILABLE, result.encounter.historyStatus)
        assertNull(result.encounter.recentHistory)
        assertNotNull(result.encounter.pendingSettlement)
        assertTrue(result.degradedServices.any { it.service == UpstreamService.ENCOUNTER_HISTORY })
        assertTrue(result.warnings.any { it.code == "HISTORY_UNAVAILABLE" })
        assertTrue(result.warnings.any { it.code == "SETTLEMENT_PENDING" })
    }

    @Test
    fun `fails when required section fails and propagates 401 or 403 from any section`() {
        val unavailableUseCase = buildUseCase(
            wallet = UpstreamResult.Failed(
                service = UpstreamService.ECONOMY_PROGRESSION,
                kind = UpstreamFailureKind.SERVICE_UNAVAILABLE,
                code = "UPSTREAM_UNAVAILABLE",
                detail = "Wallet down",
            ),
        )
        assertThrows(UpstreamServiceUnavailableException::class.java) {
            unavailableUseCase.execute(GetGameBootstrapQuery(playerId, null, "corr-503")).await().indefinitely()
        }

        val unauthOptionalUseCase = buildUseCase(
            history = UpstreamResult.Failed(
                service = UpstreamService.ENCOUNTER_HISTORY,
                kind = UpstreamFailureKind.UNAUTHORIZED,
                code = "UNAUTHORIZED",
                detail = "Expired JWT",
            ),
        )
        assertThrows(UpstreamAuthenticationException::class.java) {
            unauthOptionalUseCase.execute(GetGameBootstrapQuery(playerId, null, "corr-401")).await().indefinitely()
        }

        val forbiddenQuoteUseCase = buildUseCase(
            quoteHandler = {
                Uni.createFrom().item(
                    UpstreamResult.Failed(
                        service = UpstreamService.ECONOMY_PROGRESSION,
                        kind = UpstreamFailureKind.FORBIDDEN,
                        code = "INSUFFICIENT_SCOPE",
                        detail = "Missing scope",
                    ),
                )
            },
        )
        assertThrows(UpstreamAuthorizationException::class.java) {
            forbiddenQuoteUseCase.execute(GetGameBootstrapQuery(playerId, null, "corr-403")).await().indefinitely()
        }
    }

    private fun buildUseCase(
        profile: UpstreamResult<PlayerProfileSnapshot> = sampleProfile(true, "COMPLETED"),
        friends: UpstreamResult<FriendsOverviewSnapshot> = UpstreamResult.Success(FriendsOverviewSnapshot(1, 0, 0, emptyList())),
        roster: UpstreamResult<RosterSnapshot> = UpstreamResult.Success(sampleRoster()),
        team: UpstreamResult<TeamSnapshot> = UpstreamResult.Success(sampleTeam()),
        wallet: UpstreamResult<WalletSnapshot> = UpstreamResult.Success(WalletSnapshot(250L)),
        dailyBonus: UpstreamResult<DailyBonusSnapshot> = UpstreamResult.Success(sampleDailyBonus()),
        potions: UpstreamResult<List<PotionOptionSnapshot>> = UpstreamResult.Success(
            listOf(PotionOptionSnapshot("BASE", 100L, 25)),
        ),
        activeEncounter: UpstreamResult<ActiveEncounterSnapshot> = UpstreamResult.Success(ActiveEncounterSnapshot(false, null)),
        history: UpstreamResult<EncounterHistoryListSnapshot> = UpstreamResult.Success(sampleHistory()),
        settlement: UpstreamResult<SettlementStatusSnapshot> = UpstreamResult.NotFound(
            UpstreamService.ECONOMY_PROGRESSION,
            "SETTLEMENT_NOT_FOUND",
            "none",
        ),
        quoteHandler: (UUID) -> Uni<UpstreamResult<LevelUpgradeQuoteSnapshot>> = { id ->
            Uni.createFrom().item(UpstreamResult.Success(LevelUpgradeQuoteSnapshot(id, 3, 500L, 0, "v1")))
        },
    ): GetGameBootstrapUseCase {
        val economyGateway = object : EconomyProgressionGateway {
            override fun getWallet(correlationId: String) = Uni.createFrom().item(wallet)
            override fun getDailyBonusStatus(correlationId: String) = Uni.createFrom().item(dailyBonus)
            override fun getPotionOptions(correlationId: String) = Uni.createFrom().item(potions)
            override fun getLevelUpgradeQuote(ownedMonsterId: UUID, correlationId: String) = quoteHandler(ownedMonsterId)
            override fun getEncounterSettlementStatus(encounterId: UUID, correlationId: String) =
                Uni.createFrom().item(settlement)
        }
        return GetGameBootstrapUseCase(
            playerProfileGateway = object : PlayerProfileGateway {
                override fun getMyProfile(correlationId: String) = Uni.createFrom().item(profile)
                override fun getFriendsOverview(correlationId: String) = Uni.createFrom().item(friends)
            },
            monsterCatalogGateway = object : MonsterCatalogGateway {
                override fun listSpecies(correlationId: String): Uni<UpstreamResult<List<StarterSpeciesSnapshot>>> =
                    Uni.createFrom().item(
                        UpstreamResult.Success(
                            listOf(
                                StarterSpeciesSnapshot(
                                    id = speciesId,
                                    code = "pyrokit",
                                    name = "Pyrokit",
                                    type = "FIRE",
                                    description = "Fire fox",
                                    imageUrl = "https://localhost:8443/api/v1/catalog/assets/species/pyrokit.svg",
                                    asciiArtUrl = "https://localhost:8443/api/v1/catalog/assets/species/pyrokit.ascii.v1.json",
                                    baseStats = SpeciesStatsResult(95, 26, 24),
                                    abilities = emptyList(),
                                ),
                            ),
                        ),
                    )
            },
            collectionTeamGateway = object : CollectionTeamGateway {
                override fun listRoster(correlationId: String) = Uni.createFrom().item(roster)
                override fun getCurrentTeam(correlationId: String) = Uni.createFrom().item(team)
            },
            economyProgressionGateway = economyGateway,
            encounterGateway = object : EncounterGateway {
                override fun getActiveEncounter(correlationId: String) = Uni.createFrom().item(activeEncounter)
                override fun getEncounterOptions(correlationId: String): Uni<UpstreamResult<EncounterOptionsSnapshot>> =
                    Uni.createFrom().item(UpstreamResult.NotFound(UpstreamService.ENCOUNTER, "UNUSED", "unused"))
            },
            encounterHistoryGateway = object : EncounterHistoryGateway {
                override fun listRecentHistory(limit: Int, correlationId: String) = Uni.createFrom().item(history)
                override fun getEncounterHistoryById(
                    encounterId: UUID,
                    correlationId: String,
                ): Uni<UpstreamResult<EncounterHistorySummarySnapshot>> =
                    Uni.createFrom().item(UpstreamResult.NotFound(UpstreamService.ENCOUNTER_HISTORY, "UNUSED", "unused"))
            },
            upgradeQuoteCoordinator = UpgradeQuoteCoordinator(economyGateway, budget),
            budgetSettings = budget,
        )
    }

    private fun sampleProfile(initialized: Boolean, status: String) = UpstreamResult.Success(
        PlayerProfileSnapshot(
            playerId = playerId,
            username = "ash",
            displayName = "Ash",
            avatar = null,
            timezone = "UTC",
            initialized = initialized,
            initializationStatus = status,
            initializedAt = if (initialized) Instant.now() else null,
            version = 1L,
            createdAt = Instant.now(),
            updatedAt = Instant.now(),
        ),
    )

    private fun sampleMonster(id: UUID, hp: Int, status: String, inTeam: Boolean, slot: Int?) = OwnedMonsterSnapshot(
        id = id,
        playerId = playerId,
        speciesId = speciesId,
        speciesCode = "pyrokit",
        speciesName = "Pyrokit",
        elementType = "FIRE",
        imageUrl = "https://localhost:8443/api/v1/catalog/assets/species/pyrokit.svg",
        level = 3,
        currentHp = hp,
        maxHp = 100,
        attack = 30,
        speed = 25,
        status = status,
        inTeam = inTeam,
        teamSlotPosition = slot,
        abilities = emptyList(),
        acquiredAt = Instant.now(),
        updatedAt = Instant.now(),
    )

    private fun sampleRoster() = RosterSnapshot(
        monsters = listOf(
            sampleMonster(monster1Id, 80, "AVAILABLE", true, 1),
            sampleMonster(monster2Id, 0, "KNOCKED_DOWN", false, null),
        ),
        totalCount = 2,
        availableCount = 1,
        knockedDownCount = 1,
    )

    private fun sampleTeam() = TeamSnapshot(
        teamId = UUID.randomUUID(),
        playerId = playerId,
        version = 1L,
        valid = true,
        validationErrors = emptyList(),
        slots = listOf(TeamSlotSnapshot(1, sampleMonster(monster1Id, 80, "AVAILABLE", true, 1))),
        updatedAt = Instant.now(),
    )

    private fun sampleDailyBonus() = DailyBonusSnapshot(
        gameDate = LocalDate.of(2026, 12, 15),
        walletBalanceCoins = 250L,
        claimedToday = false,
        streakDaysIfClaimedToday = 1,
        todayRewardCoins = 100L,
        nextGameDate = LocalDate.of(2026, 12, 16),
        nextDayRewardCoins = 125L,
        claimedDatesThisMonth = emptyList(),
    )

    private fun sampleHistory() = EncounterHistoryListSnapshot(
        entries = listOf(
            EncounterHistorySummarySnapshot(
                historyId = UUID.randomUUID(),
                encounterId = UUID.randomUUID(),
                settlementId = UUID.randomUUID(),
                playerId = playerId,
                outcome = "VICTORY",
                completedAt = Instant.now(),
                settledAt = Instant.now(),
                recordedAt = Instant.now(),
                totalTurns = 3,
                threshold = 1,
                opponent = HistoryOpponentSummarySnapshot(speciesId, "aquafin", "Aquafin", "WATER", "https://x/a.svg", 4, 1),
                team = emptyList(),
                rewards = HistoryRewardSummarySnapshot(150L, 150L, 0L, UUID.randomUUID()),
                consequences = HistoryConsequenceSummarySnapshot("NONE", null, null, null, emptyList(), emptyList()),
            ),
        ),
        totalCount = 1L,
        limit = 5,
        offset = 0,
        hasMore = false,
    )
}
