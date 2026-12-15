package it.uni.monstertamer.bff.application.usecase

import io.smallrye.mutiny.Uni
import it.uni.monstertamer.bff.application.exception.UpstreamAuthenticationException
import it.uni.monstertamer.bff.application.exception.UpstreamBadGatewayException
import it.uni.monstertamer.bff.application.port.outbound.BffBudgetSettings
import it.uni.monstertamer.bff.application.port.outbound.CollectionTeamGateway
import it.uni.monstertamer.bff.application.port.outbound.EconomyProgressionGateway
import it.uni.monstertamer.bff.application.port.outbound.EncounterGateway
import it.uni.monstertamer.bff.application.port.outbound.UpstreamResult
import it.uni.monstertamer.bff.application.query.GetGamePreparationQuery
import it.uni.monstertamer.bff.application.result.ActiveEncounterSnapshot
import it.uni.monstertamer.bff.application.result.DailyBonusSnapshot
import it.uni.monstertamer.bff.application.result.EncounterOptionsSnapshot
import it.uni.monstertamer.bff.application.result.LevelUpgradeQuoteSnapshot
import it.uni.monstertamer.bff.application.result.OpponentOptionSnapshot
import it.uni.monstertamer.bff.application.result.OwnedMonsterSnapshot
import it.uni.monstertamer.bff.application.result.PotionOptionSnapshot
import it.uni.monstertamer.bff.application.result.RosterSnapshot
import it.uni.monstertamer.bff.application.result.SettlementStatusSnapshot
import it.uni.monstertamer.bff.application.result.TeamSlotSnapshot
import it.uni.monstertamer.bff.application.result.TeamSnapshot
import it.uni.monstertamer.bff.application.result.WalletSnapshot
import it.uni.monstertamer.bff.domain.policy.PreparationReadiness
import it.uni.monstertamer.bff.domain.policy.PreviewAvailabilityStatus
import it.uni.monstertamer.bff.domain.policy.SectionStatus
import it.uni.monstertamer.bff.domain.policy.UpstreamFailureKind
import it.uni.monstertamer.bff.domain.policy.UpstreamService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.UUID

class GetGamePreparationUseCaseTest {
    private val playerId = UUID.randomUUID()
    private val injuredMonsterId = UUID.randomUUID()
    private val fullHpMonsterId = UUID.randomUUID()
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
    fun `aggregates preparation screen with heal eligibility, affordable potions, quotes, and preview`() {
        val useCase = buildUseCase()
        val result = useCase.execute(GetGamePreparationQuery(playerId, "corr-prep-1"))
            .await().indefinitely()

        assertEquals(PreparationReadiness.READY_FOR_ENCOUNTER, result.readiness)
        assertEquals(250L, result.economy.coins)
        assertEquals(SectionStatus.AVAILABLE, result.economy.potionsStatus)
        assertEquals(PreviewAvailabilityStatus.AVAILABLE, result.encounterPreview.status)

        val injured = result.collection.monsters[0]
        assertTrue(injured.healEligible)
        assertEquals(3, injured.applicablePotions?.size)
        assertEquals(true, injured.applicablePotions?.get(0)?.affordable)
        assertEquals(false, injured.applicablePotions?.get(2)?.affordable)

        val fullHp = result.collection.monsters[1]
        assertFalse(fullHp.healEligible)
        assertEquals(0, fullHp.applicablePotions?.size)
        assertTrue(result.warnings.isEmpty())
    }

    @Test
    fun `handles 422 invalid team and 409 active encounter preview rejections gracefully`() {
        val invalidTeamUseCase = buildUseCase(
            team = UpstreamResult.Success(sampleTeam(valid = false, errors = listOf("TEAM_MONSTER_INELIGIBLE"))),
            preview = UpstreamResult.DomainRejected(
                service = UpstreamService.ENCOUNTER,
                statusCode = 422,
                code = "TEAM_MONSTER_INELIGIBLE",
                detail = "Team contains knocked-down monster",
            ),
        )
        val invalidResult = invalidTeamUseCase.execute(GetGamePreparationQuery(playerId, "corr-422"))
            .await().indefinitely()
        assertEquals(PreparationReadiness.TEAM_INVALID, invalidResult.readiness)
        assertEquals(PreviewAvailabilityStatus.BLOCKED_INVALID_TEAM, invalidResult.encounterPreview.status)
        assertEquals("TEAM_MONSTER_INELIGIBLE", invalidResult.encounterPreview.blockedCode)
        assertTrue(invalidResult.degradedServices.isEmpty())

        val activeEncounterUseCase = buildUseCase(
            activeEncounter = UpstreamResult.Success(ActiveEncounterSnapshot(true, null)),
            preview = UpstreamResult.DomainRejected(
                service = UpstreamService.ENCOUNTER,
                statusCode = 409,
                code = "ACTIVE_ENCOUNTER_EXISTS",
                detail = "An active encounter is already in progress",
            ),
        )
        val activeResult = activeEncounterUseCase.execute(GetGamePreparationQuery(playerId, "corr-409"))
            .await().indefinitely()
        assertEquals(PreparationReadiness.ACTIVE_ENCOUNTER_IN_PROGRESS, activeResult.readiness)
        assertEquals(PreviewAvailabilityStatus.BLOCKED_ACTIVE_ENCOUNTER, activeResult.encounterPreview.status)
    }

    @Test
    fun `degrades when preview or potions are unavailable and fails on required errors or 401`() {
        val degradedUseCase = buildUseCase(
            potions = UpstreamResult.Failed(
                service = UpstreamService.ECONOMY_PROGRESSION,
                kind = UpstreamFailureKind.SERVICE_UNAVAILABLE,
                code = "UPSTREAM_UNAVAILABLE",
                detail = "Potions down",
            ),
            preview = UpstreamResult.Failed(
                service = UpstreamService.ENCOUNTER,
                kind = UpstreamFailureKind.TIMEOUT,
                code = "UPSTREAM_TIMEOUT",
                detail = "Preview timed out",
            ),
        )
        val degraded = degradedUseCase.execute(GetGamePreparationQuery(playerId, "corr-deg"))
            .await().indefinitely()
        assertEquals(PreparationReadiness.PREVIEW_UNAVAILABLE, degraded.readiness)
        assertEquals(SectionStatus.UNAVAILABLE, degraded.economy.potionsStatus)
        assertNull(degraded.collection.monsters[0].applicablePotions)
        assertEquals(PreviewAvailabilityStatus.UNAVAILABLE, degraded.encounterPreview.status)
        assertEquals(2, degraded.degradedServices.size)

        val badGatewayUseCase = buildUseCase(
            roster = UpstreamResult.Failed(
                service = UpstreamService.COLLECTION_TEAM,
                kind = UpstreamFailureKind.BAD_GATEWAY,
                code = "UPSTREAM_BAD_GATEWAY",
                detail = "Invalid JSON",
            ),
        )
        assertThrows(UpstreamBadGatewayException::class.java) {
            badGatewayUseCase.execute(GetGamePreparationQuery(playerId, "corr-502")).await().indefinitely()
        }

        val authFailUseCase = buildUseCase(
            preview = UpstreamResult.Failed(
                service = UpstreamService.ENCOUNTER,
                kind = UpstreamFailureKind.UNAUTHORIZED,
                code = "UNAUTHORIZED",
                detail = "Expired JWT",
            ),
        )
        assertThrows(UpstreamAuthenticationException::class.java) {
            authFailUseCase.execute(GetGamePreparationQuery(playerId, "corr-401")).await().indefinitely()
        }
    }

    private fun buildUseCase(
        roster: UpstreamResult<RosterSnapshot> = UpstreamResult.Success(sampleRoster()),
        team: UpstreamResult<TeamSnapshot> = UpstreamResult.Success(sampleTeam(valid = true, errors = emptyList())),
        wallet: UpstreamResult<WalletSnapshot> = UpstreamResult.Success(WalletSnapshot(250L)),
        potions: UpstreamResult<List<PotionOptionSnapshot>> = UpstreamResult.Success(
            listOf(
                PotionOptionSnapshot("BASE", 100L, 25),
                PotionOptionSnapshot("PRO", 200L, 50),
                PotionOptionSnapshot("ULTRA", 375L, 100),
            ),
        ),
        activeEncounter: UpstreamResult<ActiveEncounterSnapshot> = UpstreamResult.Success(ActiveEncounterSnapshot(false, null)),
        preview: UpstreamResult<EncounterOptionsSnapshot> = UpstreamResult.Success(sampleOptions()),
    ): GetGamePreparationUseCase {
        val economyGateway = object : EconomyProgressionGateway {
            override fun getWallet(correlationId: String) = Uni.createFrom().item(wallet)
            override fun getDailyBonusStatus(correlationId: String): Uni<UpstreamResult<DailyBonusSnapshot>> =
                Uni.createFrom().item(UpstreamResult.NotFound(UpstreamService.ECONOMY_PROGRESSION, "UNUSED", "unused"))
            override fun getPotionOptions(correlationId: String) = Uni.createFrom().item(potions)
            override fun getLevelUpgradeQuote(
                ownedMonsterId: UUID,
                correlationId: String,
            ): Uni<UpstreamResult<LevelUpgradeQuoteSnapshot>> = Uni.createFrom().item(
                UpstreamResult.Success(LevelUpgradeQuoteSnapshot(ownedMonsterId, 4, 500L, 0, "v1")),
            )
            override fun getEncounterSettlementStatus(encounterId: UUID, correlationId: String): Uni<UpstreamResult<SettlementStatusSnapshot>> =
                Uni.createFrom().item(UpstreamResult.NotFound(UpstreamService.ECONOMY_PROGRESSION, "UNUSED", "unused"))
        }
        return GetGamePreparationUseCase(
            collectionTeamGateway = object : CollectionTeamGateway {
                override fun listRoster(correlationId: String) = Uni.createFrom().item(roster)
                override fun getCurrentTeam(correlationId: String) = Uni.createFrom().item(team)
            },
            economyProgressionGateway = economyGateway,
            encounterGateway = object : EncounterGateway {
                override fun getActiveEncounter(correlationId: String) = Uni.createFrom().item(activeEncounter)
                override fun getEncounterOptions(correlationId: String) = Uni.createFrom().item(preview)
            },
            upgradeQuoteCoordinator = UpgradeQuoteCoordinator(economyGateway, budget),
            budgetSettings = budget,
        )
    }

    private fun sampleMonster(id: UUID, hp: Int) = OwnedMonsterSnapshot(
        id = id,
        playerId = playerId,
        speciesId = speciesId,
        speciesCode = "polve",
        speciesName = "Polve",
        elementType = "FIRE",
        imageUrl = "https://localhost:8443/api/v1/catalog/assets/species/polve.png",
        level = 4,
        currentHp = hp,
        maxHp = 100,
        attack = 32,
        speed = 27,
        status = "AVAILABLE",
        inTeam = true,
        teamSlotPosition = 1,
        abilities = emptyList(),
        acquiredAt = Instant.now(),
        updatedAt = Instant.now(),
    )

    private fun sampleRoster() = RosterSnapshot(
        monsters = listOf(
            sampleMonster(injuredMonsterId, 50),
            sampleMonster(fullHpMonsterId, 100),
        ),
        totalCount = 2,
        availableCount = 2,
        knockedDownCount = 0,
    )

    private fun sampleTeam(valid: Boolean, errors: List<String>) = TeamSnapshot(
        teamId = UUID.randomUUID(),
        playerId = playerId,
        version = 2L,
        valid = valid,
        validationErrors = errors,
        slots = listOf(TeamSlotSnapshot(1, sampleMonster(injuredMonsterId, 50))),
        updatedAt = Instant.now(),
    )

    private fun sampleOptions() = EncounterOptionsSnapshot(
        optionGenerationId = UUID.randomUUID(),
        playerId = playerId,
        teamVersion = 2L,
        teamHarmonicLevel = 4,
        options = listOf(
            OpponentOptionSnapshot(
                speciesId = speciesId,
                speciesCode = "margosta",
                speciesName = "Margosta",
                elementType = "WATER",
                description = "Crostaceo muscoloso",
                imageUrl = "https://localhost:8443/api/v1/catalog/assets/species/margosta.png",
                level = 5,
                threshold = 1,
                maxHp = 120,
                attack = 35,
                speed = 30,
                abilities = emptyList(),
            ),
        ),
        createdAt = Instant.now(),
        updatedAt = Instant.now(),
    )
}
