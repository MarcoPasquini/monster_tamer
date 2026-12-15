package it.uni.monstertamer.collection.application.usecase

import it.uni.monstertamer.collection.application.command.ApplyEncounterConsequencesCommand
import it.uni.monstertamer.collection.application.command.ApplyHealPurchaseCommand
import it.uni.monstertamer.collection.application.command.ApplyLevelUpgradePurchaseCommand
import it.uni.monstertamer.collection.application.command.BattleMonsterOutcomeInput
import it.uni.monstertamer.collection.application.command.DefeatedOpponentInput
import it.uni.monstertamer.collection.application.command.GrantStartersCommand
import it.uni.monstertamer.collection.application.command.PrevalidatePurchaseCommand
import it.uni.monstertamer.collection.application.command.PurchaseKind
import it.uni.monstertamer.collection.application.command.SaveTeamCommand
import it.uni.monstertamer.collection.application.command.ValidateTeamForEncounterCommand
import it.uni.monstertamer.collection.application.exception.CatalogUnavailableException
import it.uni.monstertamer.collection.application.exception.EncounterSettlementPendingException
import it.uni.monstertamer.collection.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.collection.application.exception.MonsterLevelConflictException
import it.uni.monstertamer.collection.application.exception.MonsterNotFoundException
import it.uni.monstertamer.collection.application.exception.OwnershipViolationException
import it.uni.monstertamer.collection.application.exception.StarterAlreadyGrantedException
import it.uni.monstertamer.collection.application.exception.TeamVersionConflictException
import it.uni.monstertamer.collection.application.exception.UnknownSpeciesException
import it.uni.monstertamer.collection.application.port.outbound.CatalogGateway
import it.uni.monstertamer.collection.application.port.outbound.ClockPort
import it.uni.monstertamer.collection.application.port.outbound.CollectionOperationRepository
import it.uni.monstertamer.collection.application.port.outbound.CollectionPolicySettings
import it.uni.monstertamer.collection.application.port.outbound.OperationPayloadCodec
import it.uni.monstertamer.collection.application.port.outbound.OwnedMonsterRepository
import it.uni.monstertamer.collection.application.port.outbound.TeamRepository
import it.uni.monstertamer.collection.application.query.GetCurrentTeamQuery
import it.uni.monstertamer.collection.application.query.GetOwnedMonsterQuery
import it.uni.monstertamer.collection.application.query.ListOwnedMonstersQuery
import it.uni.monstertamer.collection.domain.exception.DomainRuleException
import it.uni.monstertamer.collection.domain.exception.DomainValidationException
import it.uni.monstertamer.collection.domain.model.AcquisitionOutcome
import it.uni.monstertamer.collection.domain.model.CollectionOperationRecord
import it.uni.monstertamer.collection.domain.model.CollectionOperationType
import it.uni.monstertamer.collection.domain.model.ElementType
import it.uni.monstertamer.collection.domain.model.EncounterOutcome
import it.uni.monstertamer.collection.domain.model.MonsterStatus
import it.uni.monstertamer.collection.domain.model.OwnedMonster
import it.uni.monstertamer.collection.domain.model.SpeciesAbility
import it.uni.monstertamer.collection.domain.model.SpeciesCatalogEntry
import it.uni.monstertamer.collection.domain.model.Team
import it.uni.monstertamer.stats.BaseStats
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.UUID

class CollectionUseCasesTest {
    private val playerA = UUID.fromString("11111111-1111-4111-8111-000000000001")
    private val playerB = UUID.fromString("11111111-1111-4111-8111-000000000002")

    private val pyrokitId = UUID.fromString("51111111-1111-4111-8111-000000000001")
    private val aquafinId = UUID.fromString("51111111-1111-4111-8111-000000000003")
    private val sproutlingId = UUID.fromString("51111111-1111-4111-8111-000000000005")
    private val voltclawId = UUID.fromString("51111111-1111-4111-8111-000000000007")
    private val puffpawId = UUID.fromString("51111111-1111-4111-8111-000000000012")

    private lateinit var clock: MutableClock
    private lateinit var monstersRepo: InMemoryOwnedMonsterRepository
    private lateinit var teamsRepo: InMemoryTeamRepository
    private lateinit var opsRepo: InMemoryOperationRepository
    private lateinit var catalogGateway: FakeCatalogGateway
    private lateinit var codec: InMemoryPayloadCodec
    private lateinit var assembler: MonsterViewAssembler
    private lateinit var opStore: IdempotentOperationStore
    private lateinit var txRunner: TrackingTransactionRunner
    private lateinit var settings: MutablePolicySettings
    private lateinit var timeline: MutableList<String>

    private lateinit var grantStarters: GrantStartersUseCase
    private lateinit var listMonsters: ListOwnedMonstersUseCase
    private lateinit var getMonster: GetOwnedMonsterUseCase
    private lateinit var getTeam: GetCurrentTeamUseCase
    private lateinit var saveTeam: SaveTeamUseCase
    private lateinit var validateTeam: ValidateTeamForEncounterUseCase
    private lateinit var prevalidatePurchase: PrevalidatePurchaseUseCase
    private lateinit var applyHeal: ApplyHealPurchaseUseCase
    private lateinit var applyUpgrade: ApplyLevelUpgradePurchaseUseCase
    private lateinit var applyConsequences: ApplyEncounterConsequencesUseCase

    @BeforeEach
    fun setUp() {
        timeline = mutableListOf()
        clock = MutableClock(Instant.parse("2026-12-04T12:00:00Z"))
        txRunner = TrackingTransactionRunner(timeline)
        monstersRepo = InMemoryOwnedMonsterRepository(timeline)
        teamsRepo = InMemoryTeamRepository()
        opsRepo = InMemoryOperationRepository(txRunner, timeline)
        catalogGateway = FakeCatalogGateway(
            species = listOf(
                species(pyrokitId, "pyrokit", "Pyrokit", ElementType.FIRE, 95, 26, 24),
                species(aquafinId, "aquafin", "Aquafin", ElementType.WATER, 105, 22, 23),
                species(sproutlingId, "sproutling", "Sproutling", ElementType.GRASS, 110, 23, 20),
                species(voltclawId, "voltclaw", "Voltclaw", ElementType.ELECTRIC, 88, 25, 30),
                species(puffpawId, "puffpaw", "Puffpaw", ElementType.NORMAL, 112, 24, 22),
            ),
            txRunner = txRunner,
            timeline = timeline,
        )
        codec = InMemoryPayloadCodec()
        assembler = MonsterViewAssembler(catalogGateway)
        opStore = IdempotentOperationStore(opsRepo, codec, clock)
        settings = MutablePolicySettings(maxStarterCount = 1)

        grantStarters = GrantStartersUseCase(monstersRepo, opsRepo, catalogGateway, opStore, settings, txRunner, clock)
        listMonsters = ListOwnedMonstersUseCase(monstersRepo, teamsRepo, assembler, txRunner)
        getMonster = GetOwnedMonsterUseCase(monstersRepo, teamsRepo, assembler, txRunner)
        getTeam = GetCurrentTeamUseCase(monstersRepo, teamsRepo, assembler, txRunner)
        saveTeam = SaveTeamUseCase(monstersRepo, teamsRepo, opsRepo, assembler, txRunner, clock)
        validateTeam = ValidateTeamForEncounterUseCase(monstersRepo, teamsRepo, opsRepo, assembler, txRunner)
        prevalidatePurchase = PrevalidatePurchaseUseCase(monstersRepo, assembler, txRunner)
        applyHeal = ApplyHealPurchaseUseCase(monstersRepo, teamsRepo, opsRepo, assembler, opStore, txRunner, clock)
        applyUpgrade = ApplyLevelUpgradePurchaseUseCase(monstersRepo, teamsRepo, opsRepo, assembler, opStore, txRunner, clock)
        applyConsequences = ApplyEncounterConsequencesUseCase(
            monstersRepo,
            teamsRepo,
            opsRepo,
            catalogGateway,
            assembler,
            opStore,
            txRunner,
            clock,
        )
    }

    @Test
    fun `starter initialization enforces default limit 1 supports configured maxCount and is idempotent`() {
        val overDefaultLimit = assertThrows(DomainValidationException::class.java) {
            grantStarters.execute(GrantStartersCommand(playerA, "init-too-many", listOf(pyrokitId, aquafinId)))
        }
        assertEquals("speciesIds", overDefaultLimit.field)
        assertTrue(monstersRepo.findByPlayerId(playerA).isEmpty())

        val first = grantStarters.execute(GrantStartersCommand(playerA, "init-1", listOf(pyrokitId)))
        assertEquals(1, first.monsters.size)
        assertTrue(first.monsters.all { it.level == 1 && it.currentHp == it.maxHp })

        val replay = grantStarters.execute(GrantStartersCommand(playerA, "init-1", listOf(pyrokitId)))
        assertEquals(first, replay)
        assertEquals(1, monstersRepo.findByPlayerId(playerA).size)

        assertThrows(IdempotencyKeyReusedException::class.java) {
            grantStarters.execute(GrantStartersCommand(playerA, "init-1", listOf(sproutlingId)))
        }
        assertThrows(StarterAlreadyGrantedException::class.java) {
            grantStarters.execute(GrantStartersCommand(playerA, "init-2", listOf(sproutlingId)))
        }

        val unknownId = UUID.randomUUID()
        assertThrows(UnknownSpeciesException::class.java) {
            grantStarters.execute(GrantStartersCommand(playerB, "init-b", listOf(unknownId)))
        }
        assertTrue(monstersRepo.findByPlayerId(playerB).isEmpty())

        // Configurable max-count allows up to configured limit and rejects exceeding it
        settings.maxStarterCount = 3
        val multiStarterPlayer = UUID.randomUUID()
        assertThrows(DomainValidationException::class.java) {
            grantStarters.execute(
                GrantStartersCommand(
                    multiStarterPlayer,
                    "init-4",
                    listOf(pyrokitId, aquafinId, sproutlingId, voltclawId),
                ),
            )
        }
        val multiGranted = grantStarters.execute(
            GrantStartersCommand(multiStarterPlayer, "init-3", listOf(pyrokitId, aquafinId, sproutlingId)),
        )
        assertEquals(3, multiGranted.monsters.size)
    }

    @Test
    fun `team management enforces ownership version conflict and eligibility`() {
        val monsterA1 = grantStarters.execute(GrantStartersCommand(playerA, "init-a", listOf(pyrokitId))).monsters[0].id
        val monsterA2 = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(BattleMonsterOutcomeInput(monsterA1, 80)),
                defeatedOpponent = DefeatedOpponentInput(aquafinId, 1),
            ),
        ).acquiredMonster!!.id
        val monsterB1 = grantStarters.execute(GrantStartersCommand(playerB, "init-b", listOf(sproutlingId))).monsters[0].id

        val initial = getTeam.execute(GetCurrentTeamQuery(playerA))
        assertFalse(initial.valid)
        assertEquals(0L, initial.version)
        assertEquals(listOf("TEAM_EMPTY"), initial.validationErrors)

        val saved = saveTeam.execute(SaveTeamCommand(playerA, listOf(monsterA1, monsterA2), expectedVersion = 0L))
        assertTrue(saved.valid)
        assertEquals(1L, saved.version)
        assertEquals(listOf(monsterA1, monsterA2), saved.slots.map { it.monster.id })

        assertThrows(TeamVersionConflictException::class.java) {
            saveTeam.execute(SaveTeamCommand(playerA, listOf(monsterA1), expectedVersion = 0L))
        }
        assertThrows(OwnershipViolationException::class.java) {
            saveTeam.execute(SaveTeamCommand(playerA, listOf(monsterA1, monsterB1), expectedVersion = 1L))
        }
        assertThrows(OwnershipViolationException::class.java) {
            getMonster.execute(GetOwnedMonsterQuery(playerA, monsterB1))
        }
        assertThrows(MonsterNotFoundException::class.java) {
            getMonster.execute(GetOwnedMonsterQuery(playerA, UUID.randomUUID()))
        }
    }

    @Test
    fun `level upgrades scale HP proportionally prevent zero HP and reject knocked down`() {
        val starter = grantStarters.execute(GrantStartersCommand(playerA, "init-prop", listOf(pyrokitId))).monsters.first()

        // Drop starter to 1 HP and capture a lvl-1 aquafin (25% of 105 = 26 HP)
        val afterWin = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(BattleMonsterOutcomeInput(starter.id, 1)),
                defeatedOpponent = DefeatedOpponentInput(aquafinId, 1),
            ),
        )
        val capturedAqua = afterWin.acquiredMonster!!
        assertEquals(26, capturedAqua.currentHp)

        // Upgrading 1 HP monster must never drop HP to 0
        val oneHpUpgrade = applyUpgrade.execute(
            ApplyLevelUpgradePurchaseCommand(playerA, "upg-1hp", starter.id, expectedCurrentLevel = 1),
        )
        assertEquals(2, oneHpUpgrade.monster.level)
        assertEquals(1, oneHpUpgrade.monster.currentHp)

        // Upgrading injured aquafin (26/105 lvl 1 -> maxHp 124 lvl 2) scales proportionally to 31 HP
        val aquaUpgrade = applyUpgrade.execute(
            ApplyLevelUpgradePurchaseCommand(playerA, "upg-aqua", capturedAqua.id, expectedCurrentLevel = 1),
        )
        assertEquals(2, aquaUpgrade.monster.level)
        assertEquals(124, aquaUpgrade.monster.maxHp)
        assertEquals(31, aquaUpgrade.monster.currentHp)

        // Knock down starter (collection size = 2 <= 3) -> shop prevalidate & upgrade reject
        applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.DEFEAT,
                teamMonsters = listOf(BattleMonsterOutcomeInput(starter.id, 0)),
            ),
        )
        val preErr = assertThrows(DomainRuleException::class.java) {
            prevalidatePurchase.execute(
                PrevalidatePurchaseCommand(playerA, starter.id, PurchaseKind.LEVEL_UPGRADE),
            )
        }
        assertEquals("MONSTER_KNOCKED_DOWN", preErr.code)

        val upgErr = assertThrows(DomainRuleException::class.java) {
            applyUpgrade.execute(ApplyLevelUpgradePurchaseCommand(playerA, "upg-kd", starter.id))
        }
        assertEquals("MONSTER_KNOCKED_DOWN", upgErr.code)

        // Defeating a higher-level pyrokit while starter is knocked down upgrades level while keeping 0 HP / KNOCKED_DOWN until healed
        val kdUpgradeWin = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(BattleMonsterOutcomeInput(capturedAqua.id, 25)),
                defeatedOpponent = DefeatedOpponentInput(pyrokitId, 5),
            ),
        )
        assertEquals(AcquisitionOutcome.UPGRADED, kdUpgradeWin.acquisitionOutcome)
        assertEquals(5, kdUpgradeWin.upgradedMonster!!.level)
        assertEquals(2, kdUpgradeWin.upgradedMonster.previousLevel)
        assertEquals(MonsterStatus.KNOCKED_DOWN, kdUpgradeWin.upgradedMonster.status)
        assertEquals(0, kdUpgradeWin.upgradedMonster.currentHp)
    }

    @Test
    fun `purchases heal and upgrade idempotently and enforce eligibility`() {
        val starter = grantStarters.execute(GrantStartersCommand(playerA, "init-a", listOf(pyrokitId))).monsters.first()
        val encounterId = UUID.randomUUID()

        // Reduce HP via an encounter victory (keep 45 HP, defeat lvl 1 aquafin -> capture aquafin too)
        applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = encounterId,
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(BattleMonsterOutcomeInput(starter.id, 45)),
                defeatedOpponent = DefeatedOpponentInput(aquafinId, 1),
            ),
        )

        val preHeal = prevalidatePurchase.execute(
            PrevalidatePurchaseCommand(playerA, starter.id, PurchaseKind.HEAL, healAmount = 30),
        )
        assertTrue(preHeal.eligible)
        assertEquals(45, preHeal.currentHp)

        val heal1 = applyHeal.execute(ApplyHealPurchaseCommand(playerA, "heal-1", starter.id, 30))
        assertEquals(30, heal1.healedAmount)
        assertEquals(75, heal1.monster.currentHp)

        // Replay returns exact result without overhealing
        val heal1Replay = applyHeal.execute(ApplyHealPurchaseCommand(playerA, "heal-1", starter.id, 30))
        assertEquals(heal1, heal1Replay)

        // Different payload with same key fails
        assertThrows(IdempotencyKeyReusedException::class.java) {
            applyHeal.execute(ApplyHealPurchaseCommand(playerA, "heal-1", starter.id, 20))
        }

        val heal2 = applyHeal.execute(ApplyHealPurchaseCommand(playerA, "heal-2", starter.id, 50))
        assertEquals(20, heal2.healedAmount)
        assertEquals(95, heal2.monster.currentHp)

        // Full HP rejection
        val fullError = assertThrows(DomainRuleException::class.java) {
            applyHeal.execute(ApplyHealPurchaseCommand(playerA, "heal-3", starter.id, 10))
        }
        assertEquals("MONSTER_ALREADY_FULL_HP", fullError.code)

        // Upgrade level (full HP 95/95 scales proportionally to 113/113)
        val upgrade = applyUpgrade.execute(
            ApplyLevelUpgradePurchaseCommand(playerA, "upg-1", starter.id, expectedCurrentLevel = 1),
        )
        assertEquals(1, upgrade.previousLevel)
        assertEquals(2, upgrade.monster.level)
        assertTrue(upgrade.monster.maxHp > 95)
        assertEquals(upgrade.monster.maxHp, upgrade.monster.currentHp)

        val upgradeReplay = applyUpgrade.execute(
            ApplyLevelUpgradePurchaseCommand(playerA, "upg-1", starter.id, expectedCurrentLevel = 1),
        )
        assertEquals(upgrade, upgradeReplay)

        assertThrows(MonsterLevelConflictException::class.java) {
            applyUpgrade.execute(ApplyLevelUpgradePurchaseCommand(playerA, "upg-2", starter.id, expectedCurrentLevel = 1))
        }
    }

    @Test
    fun `encounter consequences handle deletion knockdown healing revival flight penalty and duplicate victory rules`() {
        val m1 = grantStarters.execute(GrantStartersCommand(playerA, "init-a", listOf(pyrokitId))).monsters[0]
        val m2 = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(BattleMonsterOutcomeInput(m1.id, 95)),
                defeatedOpponent = DefeatedOpponentInput(aquafinId, 1),
            ),
        ).acquiredMonster!!
        val m3 = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(BattleMonsterOutcomeInput(m1.id, 95)),
                defeatedOpponent = DefeatedOpponentInput(sproutlingId, 1),
            ),
        ).acquiredMonster!!

        saveTeam.execute(SaveTeamCommand(playerA, listOf(m1.id, m2.id, m3.id), expectedVersion = 0L))

        // 1. Victory capturing 4th species (voltclaw level 3)
        val enc1 = UUID.randomUUID()
        val win1 = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = enc1,
                idempotencyKey = "settle-1",
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(
                    BattleMonsterOutcomeInput(m1.id, 70),
                    BattleMonsterOutcomeInput(m2.id, 80),
                    BattleMonsterOutcomeInput(m3.id, 90),
                ),
                defeatedOpponent = DefeatedOpponentInput(voltclawId, 3),
            ),
        )
        assertEquals(AcquisitionOutcome.ACQUIRED, win1.acquisitionOutcome)
        assertNotNull(win1.acquiredMonster)
        assertEquals(3, win1.acquiredMonster!!.level)
        assertEquals(4, listMonsters.execute(ListOwnedMonstersQuery(playerA)).totalCount)

        // Replay with different header still prevented by natural encounterId idempotency
        val win1Replay = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = enc1,
                idempotencyKey = "settle-1-retry-header",
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(
                    BattleMonsterOutcomeInput(m1.id, 70),
                    BattleMonsterOutcomeInput(m2.id, 80),
                    BattleMonsterOutcomeInput(m3.id, 90),
                ),
                defeatedOpponent = DefeatedOpponentInput(voltclawId, 3),
            ),
        )
        assertEquals(win1, win1Replay)

        // 2. Defeat with 4 monsters where 3 hit 0 HP -> 1st deleted (4->3), 2nd & 3rd knocked down (<=3)!
        val enc2 = UUID.randomUUID()
        val defeat1 = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = enc2,
                outcome = EncounterOutcome.DEFEAT,
                teamMonsters = listOf(
                    BattleMonsterOutcomeInput(m1.id, 0),
                    BattleMonsterOutcomeInput(m2.id, 0),
                    BattleMonsterOutcomeInput(m3.id, 0),
                ),
            ),
        )
        assertEquals(listOf(m1.id), defeat1.lostMonsterIds)
        assertEquals(listOf(m2.id, m3.id), defeat1.knockedDownMonsters.map { it.id })
        assertEquals(3, listMonsters.execute(ListOwnedMonstersQuery(playerA)).totalCount)

        // Team removed lost m1 and now contains m2, m3 (both knocked down -> invalid team!)
        val teamAfterDefeat = getTeam.execute(GetCurrentTeamQuery(playerA))
        assertFalse(teamAfterDefeat.valid)
        assertEquals(listOf(m2.id, m3.id), teamAfterDefeat.slots.map { it.monster.id })
        assertTrue("TEAM_MONSTER_INELIGIBLE" in teamAfterDefeat.validationErrors)
        assertThrows(DomainRuleException::class.java) {
            validateTeam.execute(ValidateTeamForEncounterCommand(playerA))
        }

        // Advancing time has NO effect: knockdown has no timeout
        clock.advance(Duration.ofHours(24))

        val rosterAfterWaiting = listMonsters.execute(ListOwnedMonstersQuery(playerA))
        assertEquals(1, rosterAfterWaiting.availableCount)
        assertEquals(2, rosterAfterWaiting.knockedDownCount)

        val m2StillKnockedDown = getMonster.execute(GetOwnedMonsterQuery(playerA, m2.id))
        assertEquals(MonsterStatus.KNOCKED_DOWN, m2StillKnockedDown.status)
        assertEquals(0, m2StillKnockedDown.currentHp)
        assertFalse(getTeam.execute(GetCurrentTeamQuery(playerA)).valid)

        // Healing via potion is the ONLY way to restore HP & revive knocked-down monsters
        val preHealM2 = prevalidatePurchase.execute(
            PrevalidatePurchaseCommand(playerA, m2.id, PurchaseKind.HEAL, healAmount = 42),
        )
        assertTrue(preHealM2.eligible)
        assertEquals(0, preHealM2.currentHp)

        val healedM2 = applyHeal.execute(ApplyHealPurchaseCommand(playerA, "revive-m2", m2.id, 42))
        assertEquals(42, healedM2.healedAmount)
        assertEquals(42, healedM2.monster.currentHp)
        assertEquals(MonsterStatus.AVAILABLE, healedM2.monster.status)

        val healedM3 = applyHeal.execute(ApplyHealPurchaseCommand(playerA, "revive-m3", m3.id, 60))
        assertEquals(60, healedM3.healedAmount)
        assertEquals(60, healedM3.monster.currentHp)
        assertEquals(MonsterStatus.AVAILABLE, healedM3.monster.status)

        val teamAfterHealing = validateTeam.execute(ValidateTeamForEncounterCommand(playerA))
        assertTrue(teamAfterHealing.valid)
        assertEquals(listOf(42, 60), teamAfterHealing.slots.map { it.monster.currentHp })

        // 3. Flight with <= 3 monsters and flightPenaltyMonsterId -> knocked down instead of removed from collection!
        val enc3 = UUID.randomUUID()
        val flightKnockdown = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = enc3,
                outcome = EncounterOutcome.FLIGHT,
                teamMonsters = listOf(
                    BattleMonsterOutcomeInput(m2.id, 42),
                    BattleMonsterOutcomeInput(m3.id, 60),
                ),
                flightPenaltyMonsterId = m2.id,
            ),
        )
        assertTrue(flightKnockdown.lostMonsterIds.isEmpty())
        assertEquals(listOf(m2.id), flightKnockdown.knockedDownMonsters.map { it.id })
        assertEquals(0, flightKnockdown.knockedDownMonsters.single().currentHp)
        assertEquals(MonsterStatus.KNOCKED_DOWN, flightKnockdown.knockedDownMonsters.single().status)
        assertEquals(3, listMonsters.execute(ListOwnedMonstersQuery(playerA)).totalCount)
        assertFalse(getTeam.execute(GetCurrentTeamQuery(playerA)).valid)

        // Flight without penalty (42% safe case) leaves monsters intact
        val healedM2Again = applyHeal.execute(ApplyHealPurchaseCommand(playerA, "revive-m2-after-flight", m2.id, 42))
        assertEquals(42, healedM2Again.monster.currentHp)
        val safeFlight = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.FLIGHT,
                teamMonsters = listOf(
                    BattleMonsterOutcomeInput(m2.id, 42),
                    BattleMonsterOutcomeInput(m3.id, 60),
                ),
                flightPenaltyMonsterId = null,
            ),
        )
        assertTrue(safeFlight.lostMonsterIds.isEmpty())
        assertTrue(safeFlight.knockedDownMonsters.isEmpty())

        // 4. Victory against owned species (aquafin) at higher level -> scales HP proportionally (42/105 -> 66/165)
        val enc4 = UUID.randomUUID()
        val upgradeWin = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = enc4,
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(
                    BattleMonsterOutcomeInput(m2.id, 42),
                    BattleMonsterOutcomeInput(m3.id, 60),
                ),
                defeatedOpponent = DefeatedOpponentInput(aquafinId, 4),
            ),
        )
        assertEquals(AcquisitionOutcome.UPGRADED, upgradeWin.acquisitionOutcome)
        assertEquals(4, upgradeWin.upgradedMonster!!.level)
        assertEquals(1, upgradeWin.upgradedMonster.previousLevel)
        assertEquals(66, upgradeWin.upgradedMonster.currentHp)
        assertTrue(upgradeWin.upgradedMonster.currentHp >= 1)

        // 5. Victory against owned species (aquafin) at <= level -> duplicate bonus eligible
        val enc5 = UUID.randomUUID()
        val dupWin = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = enc5,
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(
                    BattleMonsterOutcomeInput(m2.id, 42),
                    BattleMonsterOutcomeInput(m3.id, 60),
                ),
                defeatedOpponent = DefeatedOpponentInput(aquafinId, 4),
            ),
        )
        assertEquals(AcquisitionOutcome.DUPLICATE_BONUS_ELIGIBLE, dupWin.acquisitionOutcome)
        assertEquals(aquafinId, dupWin.duplicateSpeciesId)
        assertNull(dupWin.acquiredMonster)
        assertNull(dupWin.upgradedMonster)

        // 6. Capture a 4th monster (puffpaw), then flight with penalty while > 3 monsters -> PERMANENT_LOSS!
        val m5 = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(BattleMonsterOutcomeInput(m2.id, 42)),
                defeatedOpponent = DefeatedOpponentInput(puffpawId, 1),
            ),
        ).acquiredMonster!!
        assertEquals(4, listMonsters.execute(ListOwnedMonstersQuery(playerA)).totalCount)

        val flightLoss = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.FLIGHT,
                teamMonsters = listOf(BattleMonsterOutcomeInput(m5.id, 20)),
                flightPenaltyMonsterId = m5.id,
            ),
        )
        assertEquals(listOf(m5.id), flightLoss.lostMonsterIds)
        assertTrue(flightLoss.knockedDownMonsters.isEmpty())
        assertEquals(3, listMonsters.execute(ListOwnedMonstersQuery(playerA)).totalCount)

        // 7. Sequential 4->3 battle loss + flight penalty on surviving teammate -> teammate enters KNOCKED_DOWN instead of being removed
        val m6 = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(BattleMonsterOutcomeInput(m2.id, 42)),
                defeatedOpponent = DefeatedOpponentInput(puffpawId, 1),
            ),
        ).acquiredMonster!!
        assertEquals(4, listMonsters.execute(ListOwnedMonstersQuery(playerA)).totalCount)

        val mixedFlight = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.FLIGHT,
                teamMonsters = listOf(
                    BattleMonsterOutcomeInput(m6.id, 0),
                    BattleMonsterOutcomeInput(m3.id, 50),
                ),
                flightPenaltyMonsterId = m3.id,
            ),
        )
        assertEquals(listOf(m6.id), mixedFlight.lostMonsterIds)
        assertEquals(listOf(m3.id), mixedFlight.knockedDownMonsters.map { it.id })
        assertEquals(0, mixedFlight.knockedDownMonsters.single().currentHp)
        assertEquals(MonsterStatus.KNOCKED_DOWN, mixedFlight.knockedDownMonsters.single().status)
        assertEquals(3, listMonsters.execute(ListOwnedMonstersQuery(playerA)).totalCount)

        // 8. If flightPenaltyMonsterId already hit 0 HP and was knocked down in the same flight (<= 3), it is not duplicated
        val healedM3ForDup = applyHeal.execute(ApplyHealPurchaseCommand(playerA, "heal-m3-dup", m3.id, 50))
        assertEquals(MonsterStatus.AVAILABLE, healedM3ForDup.monster.status)
        val sameTargetFlight = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.FLIGHT,
                teamMonsters = listOf(BattleMonsterOutcomeInput(m3.id, 0)),
                flightPenaltyMonsterId = m3.id,
            ),
        )
        assertTrue(sameTargetFlight.lostMonsterIds.isEmpty())
        assertEquals(listOf(m3.id), sameTargetFlight.knockedDownMonsters.map { it.id })
    }

    @Test
    fun `multi-KO consequences follow chronological knockedOutOrder rather than team slot order`() {
        val m1 = grantStarters.execute(GrantStartersCommand(playerA, "init-ko", listOf(pyrokitId))).monsters[0]
        val m2 = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(BattleMonsterOutcomeInput(m1.id, 95)),
                defeatedOpponent = DefeatedOpponentInput(aquafinId, 1),
            ),
        ).acquiredMonster!!
        val m3 = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(BattleMonsterOutcomeInput(m1.id, 95)),
                defeatedOpponent = DefeatedOpponentInput(sproutlingId, 1),
            ),
        ).acquiredMonster!!
        applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(BattleMonsterOutcomeInput(m1.id, 95)),
                defeatedOpponent = DefeatedOpponentInput(voltclawId, 1),
            ),
        )
        saveTeam.execute(SaveTeamCommand(playerA, listOf(m1.id, m2.id, m3.id), expectedVersion = 0L))
        assertEquals(4, listMonsters.execute(ListOwnedMonstersQuery(playerA)).totalCount)

        // Slot 2 (m2) is knocked out first, then slot 1 (m1) is knocked out second.
        // Collection starts at 4 -> m2 gets PERMANENT_LOSS (4 -> 3), m1 gets KNOCKDOWN (stays at 3).
        val result = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(
                    BattleMonsterOutcomeInput(m1.id, 0),
                    BattleMonsterOutcomeInput(m2.id, 0),
                    BattleMonsterOutcomeInput(m3.id, 50),
                ),
                knockedOutOrder = listOf(m2.id, m1.id),
                defeatedOpponent = DefeatedOpponentInput(puffpawId, 2),
            ),
        )

        assertEquals(listOf(m2.id), result.lostMonsterIds)
        assertEquals(listOf(m1.id), result.knockedDownMonsters.map { it.id })
        assertEquals(AcquisitionOutcome.ACQUIRED, result.acquisitionOutcome)
        assertEquals(4, listMonsters.execute(ListOwnedMonstersQuery(playerA)).totalCount)
        assertEquals(MonsterStatus.KNOCKED_DOWN, getMonster.execute(GetOwnedMonsterQuery(playerA, m1.id)).status)
    }

    @Test
    fun `flight penalty with zero remainingHp is evaluated once after combat KOs without double penalty`() {
        val m1 = grantStarters.execute(GrantStartersCommand(playerA, "init-fl0", listOf(pyrokitId))).monsters[0]
        val m2 = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(BattleMonsterOutcomeInput(m1.id, 95)),
                defeatedOpponent = DefeatedOpponentInput(aquafinId, 1),
            ),
        ).acquiredMonster!!
        val m3 = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(BattleMonsterOutcomeInput(m1.id, 95)),
                defeatedOpponent = DefeatedOpponentInput(sproutlingId, 1),
            ),
        ).acquiredMonster!!
        applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(BattleMonsterOutcomeInput(m1.id, 95)),
                defeatedOpponent = DefeatedOpponentInput(voltclawId, 1),
            ),
        )
        assertEquals(4, listMonsters.execute(ListOwnedMonstersQuery(playerA)).totalCount)

        // m1 was KO'd in combat, then player fled and m2 took the flight penalty (also remainingHp = 0).
        // Combat KO (m1) must be evaluated first (4 -> 3 PERMANENT_LOSS), then flight penalty (m2 -> KNOCKDOWN) once.
        val result = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.FLIGHT,
                teamMonsters = listOf(
                    BattleMonsterOutcomeInput(m1.id, 0),
                    BattleMonsterOutcomeInput(m2.id, 0),
                    BattleMonsterOutcomeInput(m3.id, 60),
                ),
                knockedOutOrder = listOf(m1.id),
                flightPenaltyMonsterId = m2.id,
            ),
        )

        assertEquals(listOf(m1.id), result.lostMonsterIds)
        assertEquals(listOf(m2.id), result.knockedDownMonsters.map { it.id })
        assertEquals(3, listMonsters.execute(ListOwnedMonstersQuery(playerA)).totalCount)
        assertEquals(MonsterStatus.KNOCKED_DOWN, getMonster.execute(GetOwnedMonsterQuery(playerA, m2.id)).status)
    }

    @Test
    fun `omitting knockedOutOrder falls back to teamMonsters order and invalid knockedOutOrder is rejected`() {
        val m1 = grantStarters.execute(GrantStartersCommand(playerA, "init-fb", listOf(pyrokitId))).monsters[0]
        val m2 = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(BattleMonsterOutcomeInput(m1.id, 95)),
                defeatedOpponent = DefeatedOpponentInput(aquafinId, 1),
            ),
        ).acquiredMonster!!
        val m3 = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(BattleMonsterOutcomeInput(m1.id, 95)),
                defeatedOpponent = DefeatedOpponentInput(sproutlingId, 1),
            ),
        ).acquiredMonster!!
        applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(BattleMonsterOutcomeInput(m1.id, 95)),
                defeatedOpponent = DefeatedOpponentInput(voltclawId, 1),
            ),
        )
        saveTeam.execute(SaveTeamCommand(playerA, listOf(m1.id, m2.id, m3.id), expectedVersion = 0L))

        // Invalid knockedOutOrder variants are rejected with DomainValidationException before mutating state
        assertThrows(DomainValidationException::class.java) {
            applyConsequences.execute(
                ApplyEncounterConsequencesCommand(
                    playerId = playerA,
                    encounterId = UUID.randomUUID(),
                    outcome = EncounterOutcome.DEFEAT,
                    teamMonsters = listOf(BattleMonsterOutcomeInput(m1.id, 0), BattleMonsterOutcomeInput(m2.id, 0)),
                    knockedOutOrder = listOf(m1.id, m1.id),
                ),
            )
        }
        assertThrows(DomainValidationException::class.java) {
            applyConsequences.execute(
                ApplyEncounterConsequencesCommand(
                    playerId = playerA,
                    encounterId = UUID.randomUUID(),
                    outcome = EncounterOutcome.VICTORY,
                    teamMonsters = listOf(BattleMonsterOutcomeInput(m1.id, 0), BattleMonsterOutcomeInput(m2.id, 25)),
                    knockedOutOrder = listOf(m2.id),
                    defeatedOpponent = DefeatedOpponentInput(puffpawId, 1),
                ),
            )
        }
        assertThrows(DomainValidationException::class.java) {
            applyConsequences.execute(
                ApplyEncounterConsequencesCommand(
                    playerId = playerA,
                    encounterId = UUID.randomUUID(),
                    outcome = EncounterOutcome.DEFEAT,
                    teamMonsters = listOf(BattleMonsterOutcomeInput(m1.id, 0)),
                    knockedOutOrder = listOf(UUID.randomUUID()),
                ),
            )
        }
        assertThrows(DomainValidationException::class.java) {
            applyConsequences.execute(
                ApplyEncounterConsequencesCommand(
                    playerId = playerA,
                    encounterId = UUID.randomUUID(),
                    outcome = EncounterOutcome.FLIGHT,
                    teamMonsters = listOf(BattleMonsterOutcomeInput(m1.id, 0), BattleMonsterOutcomeInput(m2.id, 30)),
                    knockedOutOrder = listOf(m1.id),
                    flightPenaltyMonsterId = m1.id,
                ),
            )
        }

        // Omitting knockedOutOrder evaluates remainingHp == 0 entries in teamMonsters order ([m2, m1])
        val fallbackResult = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.DEFEAT,
                teamMonsters = listOf(
                    BattleMonsterOutcomeInput(m2.id, 0),
                    BattleMonsterOutcomeInput(m1.id, 0),
                    BattleMonsterOutcomeInput(m3.id, 50),
                ),
            ),
        )
        assertEquals(listOf(m2.id), fallbackResult.lostMonsterIds)
        assertEquals(listOf(m1.id), fallbackResult.knockedDownMonsters.map { it.id })
    }

    @Test
    fun `catalog outage stops operations cleanly without partial mutation`() {
        catalogGateway.failNextCall = true
        assertThrows(CatalogUnavailableException::class.java) {
            grantStarters.execute(GrantStartersCommand(playerA, "init-fail", listOf(pyrokitId)))
        }
        assertTrue(monstersRepo.findByPlayerId(playerA).isEmpty())
    }

    @Test
    fun `mutating use cases resolve catalog outside transactions and before acquiring locks`() {
        // 1. GrantStartersUseCase
        timeline.clear()
        val starter = grantStarters.execute(GrantStartersCommand(playerA, "order-init", listOf(pyrokitId))).monsters.single()
        assertCatalogPrecedesLocks("grantStarters")

        // 2. SaveTeamUseCase
        timeline.clear()
        saveTeam.execute(SaveTeamCommand(playerA, listOf(starter.id), expectedVersion = 0L))
        assertCatalogPrecedesLocks("saveTeam")

        // 3. ApplyEncounterConsequencesUseCase (injure starter to 40 HP and capture aquafin)
        timeline.clear()
        applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(BattleMonsterOutcomeInput(starter.id, 40)),
                defeatedOpponent = DefeatedOpponentInput(aquafinId, 1),
            ),
        )
        assertCatalogPrecedesLocks("applyEncounterConsequences")

        // 4. ApplyHealPurchaseUseCase
        timeline.clear()
        applyHeal.execute(ApplyHealPurchaseCommand(playerA, "order-heal", starter.id, 20))
        assertCatalogPrecedesLocks("applyHeal")

        // 5. ApplyLevelUpgradePurchaseUseCase
        timeline.clear()
        applyUpgrade.execute(ApplyLevelUpgradePurchaseCommand(playerA, "order-upg", starter.id, expectedCurrentLevel = 1))
        assertCatalogPrecedesLocks("applyUpgrade")
    }

    @Test
    fun `saveTeam and encounter consequences retry once outside lock when concurrent write adds unseen species`() {
        val starter = grantStarters.execute(GrantStartersCommand(playerA, "retry-init", listOf(pyrokitId))).monsters.single()
        val now = clock.now()

        // Simulate concurrent capture of voltclaw right between unlocked pre-read and locked findByPlayerIdForUpdate in SaveTeamUseCase
        val concurrentVolt = OwnedMonster(
            id = UUID.randomUUID(),
            playerId = playerA,
            speciesId = voltclawId,
            level = 2,
            currentHp = 50,
            status = MonsterStatus.AVAILABLE,
            acquiredAt = now.plusSeconds(1),
            updatedAt = now.plusSeconds(1),
        )
        monstersRepo.onNextForUpdate = { monstersRepo.save(concurrentVolt) }

        timeline.clear()
        val savedTeam = saveTeam.execute(SaveTeamCommand(playerA, listOf(starter.id, concurrentVolt.id), expectedVersion = 0L))
        assertEquals(listOf(starter.id, concurrentVolt.id), savedTeam.slots.map { it.monster.id })
        assertEquals(2, timeline.count { it == "CATALOG" }, "Expected initial catalog call plus one unlocked retry call")

        // Simulate concurrent capture of puffpaw right between unlocked pre-read and locked read in ApplyEncounterConsequencesUseCase
        val concurrentPuff = OwnedMonster(
            id = UUID.randomUUID(),
            playerId = playerA,
            speciesId = puffpawId,
            level = 1,
            currentHp = 40,
            status = MonsterStatus.AVAILABLE,
            acquiredAt = now.plusSeconds(2),
            updatedAt = now.plusSeconds(2),
        )
        monstersRepo.onNextForUpdate = { monstersRepo.save(concurrentPuff) }

        timeline.clear()
        val result = applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.DEFEAT,
                teamMonsters = listOf(BattleMonsterOutcomeInput(starter.id, 60)),
            ),
        )
        assertEquals(60, result.updatedTeamMonsters.single().currentHp)
        assertEquals(2, timeline.count { it == "CATALOG" }, "Expected initial catalog call plus one unlocked retry call")
    }

    @Test
    fun `validateTeam rejects unsettled lastCompletedEncounterId and succeeds once consequences are recorded`() {
        val starters = grantStarters.execute(GrantStartersCommand(playerA, "init-pending-check", listOf(pyrokitId)))
        val starter = starters.monsters.single()
        saveTeam.execute(SaveTeamCommand(playerA, listOf(starter.id), expectedVersion = 0L))

        val encounterId = UUID.randomUUID()
        assertThrows(EncounterSettlementPendingException::class.java) {
            validateTeam.execute(
                ValidateTeamForEncounterCommand(
                    playerId = playerA,
                    lastCompletedEncounterId = encounterId,
                ),
            )
        }

        // Consequences recorded for another player do not unblock playerA
        val otherStarter = grantStarters.execute(GrantStartersCommand(playerB, "init-other", listOf(aquafinId)))
            .monsters.single()
        val otherEncounterId = UUID.randomUUID()
        applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerB,
                encounterId = otherEncounterId,
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(BattleMonsterOutcomeInput(otherStarter.id, 90)),
                defeatedOpponent = DefeatedOpponentInput(sproutlingId, 1),
            ),
        )
        assertThrows(EncounterSettlementPendingException::class.java) {
            validateTeam.execute(
                ValidateTeamForEncounterCommand(
                    playerId = playerA,
                    lastCompletedEncounterId = otherEncounterId,
                ),
            )
        }

        applyConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = playerA,
                encounterId = encounterId,
                outcome = EncounterOutcome.VICTORY,
                teamMonsters = listOf(BattleMonsterOutcomeInput(starter.id, 70)),
                defeatedOpponent = DefeatedOpponentInput(sproutlingId, 2),
            ),
        )
        val validated = validateTeam.execute(
            ValidateTeamForEncounterCommand(
                playerId = playerA,
                lastCompletedEncounterId = encounterId,
            ),
        )
        assertTrue(validated.valid)
        assertEquals(70, validated.slots.single().monster.currentHp)
    }

    private fun assertCatalogPrecedesLocks(operation: String) {
        val lastCatalogIdx = timeline.lastIndexOf("CATALOG")
        val firstLockIdx = timeline.indexOfFirst { it.startsWith("LOCK:") || it == "FOR_UPDATE" }
        assertTrue(lastCatalogIdx >= 0, "$operation should invoke catalogGateway")
        assertTrue(firstLockIdx >= 0, "$operation should acquire a DB lock")
        assertTrue(
            lastCatalogIdx < firstLockIdx,
            "$operation resolved catalog after acquiring DB lock: $timeline",
        )
    }

    private fun species(
        id: UUID,
        code: String,
        name: String,
        type: ElementType,
        hp: Int,
        attack: Int,
        speed: Int,
    ) = SpeciesCatalogEntry(
        id = id,
        code = code,
        name = name,
        type = type,
        description = "$name description",
        imageUrl = "http://localhost:8081/api/v1/catalog/assets/species/$code.svg",
        baseStats = BaseStats(hp, attack, speed),
        abilities = listOf(
            SpeciesAbility(
                id = UUID.nameUUIDFromBytes(code.toByteArray()),
                code = "$code-strike",
                name = "$name Strike",
                type = type,
                power = 45,
                accuracy = 100,
                description = "Strike",
            ),
        ),
    )

    private class MutablePolicySettings(
        var maxStarterCount: Int,
    ) : CollectionPolicySettings {
        override fun starterMaxCount(): Int = maxStarterCount
    }

    private class MutableClock(private var current: Instant) : ClockPort {
        override fun now(): Instant = current
        fun advance(duration: Duration) {
            current = current.plus(duration)
        }
    }

    private class TrackingTransactionRunner(
        private val timeline: MutableList<String>,
    ) : TransactionRunner() {
        private var activeDepth = 0

        val inTransaction: Boolean
            get() = activeDepth > 0

        override fun <T> inNewTransaction(block: () -> T): T {
            activeDepth++
            timeline.add("TX_BEGIN")
            return try {
                block()
            } finally {
                timeline.add("TX_END")
                activeDepth--
            }
        }
    }

    private class FakeCatalogGateway(
        species: List<SpeciesCatalogEntry>,
        private val txRunner: TrackingTransactionRunner,
        private val timeline: MutableList<String>,
    ) : CatalogGateway {
        private val byId = species.associateBy { it.id }
        var failNextCall = false

        override fun findSpeciesById(speciesId: UUID): SpeciesCatalogEntry? {
            assertFalse(txRunner.inTransaction, "CatalogGateway.findSpeciesById must never be called inside a DB transaction")
            timeline.add("CATALOG")
            if (failNextCall) {
                failNextCall = false
                throw CatalogUnavailableException("Simulated catalog outage")
            }
            return byId[speciesId]
        }

        override fun findSpeciesByIds(speciesIds: Set<UUID>): Map<UUID, SpeciesCatalogEntry> {
            assertFalse(txRunner.inTransaction, "CatalogGateway.findSpeciesByIds must never be called inside a DB transaction")
            timeline.add("CATALOG")
            if (failNextCall) {
                failNextCall = false
                throw CatalogUnavailableException("Simulated catalog outage")
            }
            return speciesIds.mapNotNull { id -> byId[id]?.let { id to it } }.toMap()
        }
    }

    private class InMemoryOwnedMonsterRepository(
        private val timeline: MutableList<String>,
    ) : OwnedMonsterRepository {
        private val store = linkedMapOf<UUID, OwnedMonster>()
        var onNextForUpdate: (() -> Unit)? = null

        override fun findByPlayerId(playerId: UUID): List<OwnedMonster> =
            store.values.filter { it.playerId == playerId }.sortedBy { it.acquiredAt }

        override fun findByPlayerIdForUpdate(playerId: UUID): List<OwnedMonster> {
            timeline.add("FOR_UPDATE")
            onNextForUpdate?.let { callback ->
                onNextForUpdate = null
                callback()
            }
            return findByPlayerId(playerId)
        }

        override fun findById(ownedMonsterId: UUID): OwnedMonster? = store[ownedMonsterId]

        override fun findByIdForUpdate(ownedMonsterId: UUID): OwnedMonster? {
            timeline.add("FOR_UPDATE")
            return store[ownedMonsterId]
        }

        override fun findByIds(ownedMonsterIds: Collection<UUID>): List<OwnedMonster> =
            ownedMonsterIds.mapNotNull { store[it] }

        override fun save(monster: OwnedMonster): OwnedMonster {
            val saved = monster.copy(version = monster.version + 1)
            store[saved.id] = saved
            return saved
        }

        override fun saveAll(monsters: Collection<OwnedMonster>): List<OwnedMonster> = monsters.map(::save)

        override fun deleteByIds(ownedMonsterIds: Collection<UUID>) {
            ownedMonsterIds.forEach { store.remove(it) }
        }
    }

    private class InMemoryTeamRepository : TeamRepository {
        private val store = linkedMapOf<UUID, Team>()

        override fun findByPlayerId(playerId: UUID): Team? = store[playerId]

        override fun findByPlayerIdForUpdate(playerId: UUID): Team? = store[playerId]

        override fun save(team: Team): Team {
            store[team.playerId] = team
            return team
        }
    }

    private class InMemoryOperationRepository(
        private val txRunner: TrackingTransactionRunner,
        private val timeline: MutableList<String>,
    ) : CollectionOperationRepository {
        private val ops = linkedMapOf<Pair<CollectionOperationType, String>, CollectionOperationRecord>()

        override fun acquireLock(lockKey: String) {
            assertTrue(txRunner.inTransaction, "Advisory lock '$lockKey' must be acquired inside a transaction")
            timeline.add("LOCK:$lockKey")
        }

        override fun findByTypeAndKey(
            operationType: CollectionOperationType,
            operationKey: String,
        ): CollectionOperationRecord? = ops[operationType to operationKey]

        override fun findByPlayerAndIdempotencyKey(
            playerId: UUID,
            operationType: CollectionOperationType,
            idempotencyKey: String,
        ): CollectionOperationRecord? = ops.values.firstOrNull {
            it.playerId == playerId && it.operationType == operationType && it.idempotencyKey == idempotencyKey
        }

        override fun existsStarterForPlayer(playerId: UUID): Boolean =
            ops.values.any { it.playerId == playerId && it.operationType == CollectionOperationType.STARTER_INITIALIZATION }

        override fun insert(record: CollectionOperationRecord): CollectionOperationRecord {
            ops[record.operationType to record.operationKey] = record
            return record
        }
    }

    private class InMemoryPayloadCodec : OperationPayloadCodec {
        private val serialized = linkedMapOf<String, Any>()

        override fun fingerprint(payload: Any): String = payload.toString()

        override fun <T> serialize(value: T): String {
            val token = UUID.randomUUID().toString()
            serialized[token] = value as Any
            return token
        }

        @Suppress("UNCHECKED_CAST")
        override fun <T> deserialize(json: String, targetType: Class<T>): T = serialized.getValue(json) as T
    }
}
