package it.uni.monstertamer.collection

import io.quarkus.narayana.jta.QuarkusTransaction
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import it.uni.monstertamer.collection.application.command.ApplyEncounterConsequencesCommand
import it.uni.monstertamer.collection.application.command.ApplyHealPurchaseCommand
import it.uni.monstertamer.collection.application.command.BattleMonsterOutcomeInput
import it.uni.monstertamer.collection.application.command.DefeatedOpponentInput
import it.uni.monstertamer.collection.application.command.GrantStartersCommand
import it.uni.monstertamer.collection.application.command.PrevalidatePurchaseCommand
import it.uni.monstertamer.collection.application.command.PurchaseKind
import it.uni.monstertamer.collection.application.command.SaveTeamCommand
import it.uni.monstertamer.collection.application.command.ValidateTeamForEncounterCommand
import it.uni.monstertamer.collection.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.collection.application.exception.StarterAlreadyGrantedException
import it.uni.monstertamer.collection.application.exception.TeamVersionConflictException
import it.uni.monstertamer.collection.application.port.outbound.OwnedMonsterRepository
import it.uni.monstertamer.collection.application.port.outbound.TeamRepository
import it.uni.monstertamer.collection.application.query.GetCurrentTeamQuery
import it.uni.monstertamer.collection.application.query.GetOwnedMonsterQuery
import it.uni.monstertamer.collection.application.query.ListOwnedMonstersQuery
import it.uni.monstertamer.collection.application.usecase.ApplyEncounterConsequencesUseCase
import it.uni.monstertamer.collection.application.usecase.ApplyHealPurchaseUseCase
import it.uni.monstertamer.collection.application.usecase.GetCurrentTeamUseCase
import it.uni.monstertamer.collection.application.usecase.GetOwnedMonsterUseCase
import it.uni.monstertamer.collection.application.usecase.GrantStartersUseCase
import it.uni.monstertamer.collection.application.usecase.ListOwnedMonstersUseCase
import it.uni.monstertamer.collection.application.usecase.PrevalidatePurchaseUseCase
import it.uni.monstertamer.collection.application.usecase.SaveTeamUseCase
import it.uni.monstertamer.collection.application.usecase.ValidateTeamForEncounterUseCase
import it.uni.monstertamer.collection.domain.exception.DomainRuleException
import it.uni.monstertamer.collection.domain.model.EncounterOutcome
import it.uni.monstertamer.collection.domain.model.MonsterStatus
import it.uni.monstertamer.collection.domain.model.OwnedMonster
import jakarta.inject.Inject
import jakarta.persistence.EntityManager
import jakarta.persistence.PersistenceException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@QuarkusTest
@TestProfile(CollectionTestProfile::class)
class CollectionPersistenceTest {
    @Inject
    lateinit var entityManager: EntityManager

    @Inject
    lateinit var ownedMonsterRepository: OwnedMonsterRepository

    @Inject
    lateinit var teamRepository: TeamRepository

    @Inject
    lateinit var grantStarters: GrantStartersUseCase

    @Inject
    lateinit var saveTeam: SaveTeamUseCase

    @Inject
    lateinit var applyEncounterConsequences: ApplyEncounterConsequencesUseCase

    @Inject
    lateinit var listOwnedMonsters: ListOwnedMonstersUseCase

    @Inject
    lateinit var getOwnedMonster: GetOwnedMonsterUseCase

    @Inject
    lateinit var getCurrentTeam: GetCurrentTeamUseCase

    @Inject
    lateinit var prevalidatePurchase: PrevalidatePurchaseUseCase

    @Inject
    lateinit var applyHealPurchase: ApplyHealPurchaseUseCase

    @Inject
    lateinit var validateTeamForEncounter: ValidateTeamForEncounterUseCase

    @Inject
    lateinit var testClock: ControllableTestClock

    private val pyrokitId = UUID.fromString("51111111-1111-4111-8111-000000000001")
    private val aquafinId = UUID.fromString("51111111-1111-4111-8111-000000000003")
    private val sproutlingId = UUID.fromString("51111111-1111-4111-8111-000000000005")

    @BeforeEach
    fun resetClock() {
        testClock.reset()
    }

    @Test
    fun `postgresql constraints enforce uniqueness levels knockdown consistency and cross-player team fk`() {
        val playerA = UUID.randomUUID()
        val playerB = UUID.randomUUID()
        val now = Instant.parse("2026-12-04T12:00:00Z")

        val monsterA = OwnedMonster(
            id = UUID.randomUUID(),
            playerId = playerA,
            speciesId = pyrokitId,
            level = 1,
            currentHp = 95,
            status = MonsterStatus.AVAILABLE,
            acquiredAt = now,
            updatedAt = now,
        )
        val monsterB = OwnedMonster(
            id = UUID.randomUUID(),
            playerId = playerB,
            speciesId = pyrokitId, // same species allowed across distinct players
            level = 1,
            currentHp = 95,
            status = MonsterStatus.AVAILABLE,
            acquiredAt = now,
            updatedAt = now,
        )

        QuarkusTransaction.requiringNew().run {
            ownedMonsterRepository.saveAll(listOf(monsterA, monsterB))
        }

        // V2 migration dropped knockdown_until column
        val knockdownUntilColCount = (entityManager.createNativeQuery(
            """
            SELECT count(*) FROM information_schema.columns
            WHERE table_schema = 'collection_team'
              AND table_name = 'owned_monsters'
              AND column_name = 'knockdown_until'
            """.trimIndent(),
        ).singleResult as Number).toInt()
        assertEquals(0, knockdownUntilColCount, "V2 migration must remove knockdown_until column")

        // Duplicate (player_id, species_id) rejected
        assertConstraintFailure(
            """
            INSERT INTO collection_team.owned_monsters
                (id, player_id, species_id, level, current_hp, status, acquired_at, updated_at, version)
            VALUES
                ('${UUID.randomUUID()}', '$playerA', '$pyrokitId', 1, 95, 'AVAILABLE', NOW(), NOW(), 0)
            """.trimIndent(),
        )

        // Level out of 1..100 rejected
        assertConstraintFailure(
            """
            INSERT INTO collection_team.owned_monsters
                (id, player_id, species_id, level, current_hp, status, acquired_at, updated_at, version)
            VALUES
                ('${UUID.randomUUID()}', '$playerA', '$aquafinId', 101, 95, 'AVAILABLE', NOW(), NOW(), 0)
            """.trimIndent(),
        )

        // AVAILABLE with 0 HP rejected
        assertConstraintFailure(
            """
            INSERT INTO collection_team.owned_monsters
                (id, player_id, species_id, level, current_hp, status, acquired_at, updated_at, version)
            VALUES
                ('${UUID.randomUUID()}', '$playerA', '$aquafinId', 1, 0, 'AVAILABLE', NOW(), NOW(), 0)
            """.trimIndent(),
        )

        // KNOCKED_DOWN with positive HP rejected
        assertConstraintFailure(
            """
            INSERT INTO collection_team.owned_monsters
                (id, player_id, species_id, level, current_hp, status, acquired_at, updated_at, version)
            VALUES
                ('${UUID.randomUUID()}', '$playerA', '$aquafinId', 1, 10, 'KNOCKED_DOWN', NOW(), NOW(), 0)
            """.trimIndent(),
        )

        // KNOCKED_DOWN with 0 HP is valid without any timeout column
        QuarkusTransaction.requiringNew().run {
            entityManager.createNativeQuery(
                """
                INSERT INTO collection_team.owned_monsters
                    (id, player_id, species_id, level, current_hp, status, acquired_at, updated_at, version)
                VALUES
                    ('${UUID.randomUUID()}', '$playerB', '$aquafinId', 1, 0, 'KNOCKED_DOWN', NOW(), NOW(), 0)
                """.trimIndent(),
            ).executeUpdate()
            entityManager.flush()
        }

        // Save valid team for playerA
        val teamA = saveTeam.execute(SaveTeamCommand(playerA, listOf(monsterA.id), expectedVersion = 0L))

        // Composite FK prevents inserting playerB's monster into playerA's team
        assertConstraintFailure(
            """
            INSERT INTO collection_team.team_slots (team_id, slot_position, player_id, owned_monster_id)
            VALUES ('${teamA.teamId}', 2, '$playerA', '${monsterB.id}')
            """.trimIndent(),
        )

        // Slot position outside 1..3 rejected
        assertConstraintFailure(
            """
            INSERT INTO collection_team.team_slots (team_id, slot_position, player_id, owned_monster_id)
            VALUES ('${teamA.teamId}', 4, '$playerA', '${monsterA.id}')
            """.trimIndent(),
        )

        // Duplicate monster in same team rejected
        assertConstraintFailure(
            """
            INSERT INTO collection_team.team_slots (team_id, slot_position, player_id, owned_monster_id)
            VALUES ('${teamA.teamId}', 2, '$playerA', '${monsterA.id}')
            """.trimIndent(),
        )

        // Cross-player query isolation
        val playerAMonsters = ownedMonsterRepository.findByPlayerId(playerA)
        assertEquals(listOf(monsterA.id), playerAMonsters.map { it.id })
        assertNull(teamRepository.findByPlayerId(playerB))
    }

    @Test
    fun `transaction rolls back completely on failure midway through local writes`() {
        val playerId = UUID.randomUUID()
        val now = Instant.parse("2026-12-04T12:00:00Z")
        val monsterId = UUID.randomUUID()

        assertThrows(PersistenceException::class.java) {
            QuarkusTransaction.requiringNew().run {
                ownedMonsterRepository.save(
                    OwnedMonster(
                        id = monsterId,
                        playerId = playerId,
                        speciesId = pyrokitId,
                        level = 1,
                        currentHp = 95,
                        status = MonsterStatus.AVAILABLE,
                        acquiredAt = now,
                        updatedAt = now,
                    ),
                )
                // Force constraint violation after valid save
                entityManager.createNativeQuery(
                    """
                    INSERT INTO collection_team.collection_operations
                        (id, operation_type, operation_key, idempotency_key, player_id, request_fingerprint, response_status, response_payload, created_at)
                    VALUES
                        ('${UUID.randomUUID()}', 'INVALID_TYPE', 'k1', NULL, '$playerId', 'fp', 200, '{}'::jsonb, NOW())
                    """.trimIndent(),
                ).executeUpdate()
                entityManager.flush()
            }
        }

        assertNull(ownedMonsterRepository.findById(monsterId))
        assertTrue(ownedMonsterRepository.findByPlayerId(playerId).isEmpty())
    }

    @Test
    fun `concurrent starter initialization and team saves preserve exact single winner and idempotency`() {
        val player1 = UUID.randomUUID()
        val executor = Executors.newFixedThreadPool(2)
        try {
            // 1. Concurrent starter initialization with DIFFERENT idempotency keys -> exactly one succeeds, one gets StarterAlreadyGrantedException
            val barrier1 = CountDownLatch(1)
            val initFutures = listOf("key-a", "key-b").map { key ->
                executor.submit(
                    Callable {
                        barrier1.await(5, TimeUnit.SECONDS)
                        try {
                            Result.success(grantStarters.execute(GrantStartersCommand(player1, key, listOf(pyrokitId))))
                        } catch (exception: StarterAlreadyGrantedException) {
                            Result.failure(exception)
                        }
                    },
                )
            }
            barrier1.countDown()
            val initResults = initFutures.map { it.get(15, TimeUnit.SECONDS) }
            assertEquals(1, initResults.count { it.isSuccess })
            assertEquals(1, initResults.count { it.exceptionOrNull() is StarterAlreadyGrantedException })
            val starterMonster = initResults.first { it.isSuccess }.getOrThrow().monsters.single()
            assertEquals(1, ownedMonsterRepository.findByPlayerId(player1).size)

            // Capture a second monster so concurrent team saves can compete with distinct selections
            val capturedMonster = applyEncounterConsequences.execute(
                ApplyEncounterConsequencesCommand(
                    playerId = player1,
                    encounterId = UUID.randomUUID(),
                    outcome = EncounterOutcome.VICTORY,
                    teamMonsters = listOf(BattleMonsterOutcomeInput(starterMonster.id, 80)),
                    defeatedOpponent = DefeatedOpponentInput(aquafinId, 1),
                ),
            ).acquiredMonster!!

            // 2. Concurrent team saves with the SAME expectedVersion = 0 -> exactly one succeeds, one gets TeamVersionConflictException
            val barrier2 = CountDownLatch(1)
            val teamFutures = listOf(listOf(starterMonster.id), listOf(capturedMonster.id)).map { selection ->
                executor.submit(
                    Callable {
                        barrier2.await(5, TimeUnit.SECONDS)
                        try {
                            Result.success(saveTeam.execute(SaveTeamCommand(player1, selection, expectedVersion = 0L)))
                        } catch (exception: TeamVersionConflictException) {
                            Result.failure(exception)
                        }
                    },
                )
            }
            barrier2.countDown()
            val teamResults = teamFutures.map { it.get(15, TimeUnit.SECONDS) }
            assertEquals(1, teamResults.count { it.isSuccess })
            assertEquals(1, teamResults.count { it.exceptionOrNull() is TeamVersionConflictException })

            // 3. Concurrent identical encounter consequences for same encounterId -> both receive identical outcome, only 1 monster acquired
            val encounterId = UUID.randomUUID()
            val barrier3 = CountDownLatch(1)
            val settlementFutures = (1..2).map { idx ->
                executor.submit(
                    Callable {
                        barrier3.await(5, TimeUnit.SECONDS)
                        applyEncounterConsequences.execute(
                            ApplyEncounterConsequencesCommand(
                                playerId = player1,
                                encounterId = encounterId,
                                idempotencyKey = "settle-race-$idx",
                                outcome = EncounterOutcome.VICTORY,
                                teamMonsters = listOf(BattleMonsterOutcomeInput(starterMonster.id, 65)),
                                defeatedOpponent = DefeatedOpponentInput(sproutlingId, 2),
                            ),
                        )
                    },
                )
            }
            barrier3.countDown()
            val settlementResults = settlementFutures.map { it.get(15, TimeUnit.SECONDS) }
            assertEquals(settlementResults[0], settlementResults[1])
            assertEquals(3, ownedMonsterRepository.findByPlayerId(player1).size)
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `concurrent distinct encounters reusing the same Idempotency-Key return single winner and conflict`() {
        val player = UUID.randomUUID()
        val starter = grantStarters.execute(GrantStartersCommand(player, "init-race", listOf(pyrokitId))).monsters.single()
        val executor = Executors.newFixedThreadPool(2)
        try {
            repeat(4) { round ->
                val sharedKey = "shared-enc-key-$round"
                val e1 = UUID.randomUUID()
                val e2 = UUID.randomUUID()
                val cmd1 = ApplyEncounterConsequencesCommand(
                    playerId = player,
                    encounterId = e1,
                    idempotencyKey = sharedKey,
                    outcome = EncounterOutcome.DEFEAT,
                    teamMonsters = listOf(BattleMonsterOutcomeInput(starter.id, 80 - round)),
                )
                val cmd2 = ApplyEncounterConsequencesCommand(
                    playerId = player,
                    encounterId = e2,
                    idempotencyKey = sharedKey,
                    outcome = EncounterOutcome.DEFEAT,
                    teamMonsters = listOf(BattleMonsterOutcomeInput(starter.id, 70 - round)),
                )

                val barrier = CyclicBarrier(2)
                val futures = listOf(cmd1, cmd2).map { cmd ->
                    executor.submit(
                        Callable {
                            barrier.await(5, TimeUnit.SECONDS)
                            try {
                                Result.success(cmd to applyEncounterConsequences.execute(cmd))
                            } catch (exception: IdempotencyKeyReusedException) {
                                Result.failure(exception)
                            }
                        },
                    )
                }
                val outcomes = futures.map { it.get(15, TimeUnit.SECONDS) }
                assertEquals(1, outcomes.count { it.isSuccess }, "Expected exactly one winner in round $round")
                assertEquals(
                    1,
                    outcomes.count { it.exceptionOrNull() is IdempotencyKeyReusedException },
                    "Expected exactly one IdempotencyKeyReusedException in round $round",
                )

                // Natural encounter replay of the winner must still return the exact stored result
                val (winnerCmd, winnerResult) = outcomes.first { it.isSuccess }.getOrThrow()
                val replay = applyEncounterConsequences.execute(winnerCmd)
                assertEquals(winnerResult, replay)
            }
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `knockdown persists indefinitely across time until revived by healing and applies to flight penalties when collection has at most 3 monsters`() {
        val player = UUID.randomUUID()
        val starter = grantStarters.execute(GrantStartersCommand(player, "init-kd-persist", listOf(pyrokitId))).monsters.single()
        saveTeam.execute(SaveTeamCommand(player, listOf(starter.id), expectedVersion = 0L))

        // Flight penalty with <= 3 monsters knocks down the monster in PostgreSQL instead of deleting it
        val flightResult = applyEncounterConsequences.execute(
            ApplyEncounterConsequencesCommand(
                playerId = player,
                encounterId = UUID.randomUUID(),
                outcome = EncounterOutcome.FLIGHT,
                teamMonsters = listOf(BattleMonsterOutcomeInput(starter.id, 70)),
                flightPenaltyMonsterId = starter.id,
            ),
        )
        assertTrue(flightResult.lostMonsterIds.isEmpty())
        assertEquals(listOf(starter.id), flightResult.knockedDownMonsters.map { it.id })

        val beforeWait = QuarkusTransaction.requiringNew().call { ownedMonsterRepository.findById(starter.id)!! }
        assertEquals(MonsterStatus.KNOCKED_DOWN, beforeWait.status)
        assertEquals(0, beforeWait.currentHp)

        // Advancing time by 24 hours does NOT recover the monster or mutate PostgreSQL
        testClock.advance(Duration.ofHours(24))

        val roster = listOwnedMonsters.execute(ListOwnedMonstersQuery(player))
        assertEquals(0, roster.availableCount)
        assertEquals(1, roster.knockedDownCount)
        assertEquals(0, roster.monsters.single().currentHp)

        val detail = getOwnedMonster.execute(GetOwnedMonsterQuery(player, starter.id))
        assertEquals(MonsterStatus.KNOCKED_DOWN, detail.status)
        assertEquals(0, detail.currentHp)

        val team = getCurrentTeam.execute(GetCurrentTeamQuery(player))
        assertFalse(team.valid)
        assertTrue("TEAM_MONSTER_INELIGIBLE" in team.validationErrors)
        assertThrows(DomainRuleException::class.java) {
            validateTeamForEncounter.execute(ValidateTeamForEncounterCommand(player))
        }

        // Heal prevalidation succeeds on knocked-down monster; level upgrade prevalidation rejects it
        val preHeal = prevalidatePurchase.execute(
            PrevalidatePurchaseCommand(player, starter.id, PurchaseKind.HEAL, healAmount = 35),
        )
        assertTrue(preHeal.eligible)
        assertEquals(0, preHeal.currentHp)
        assertThrows(DomainRuleException::class.java) {
            prevalidatePurchase.execute(
                PrevalidatePurchaseCommand(player, starter.id, PurchaseKind.LEVEL_UPGRADE),
            )
        }

        // Database row and version remain completely untouched by read/prevalidate calls
        @Suppress("UNCHECKED_CAST")
        val rawRow = entityManager.createNativeQuery(
            """
            SELECT status, current_hp, updated_at, version
            FROM collection_team.owned_monsters
            WHERE id = :id
            """.trimIndent(),
        )
            .setParameter("id", starter.id)
            .singleResult as Array<Any?>
        assertEquals("KNOCKED_DOWN", rawRow[0])
        assertEquals(0, (rawRow[1] as Number).toInt())
        assertEquals(beforeWait.updatedAt, (rawRow[2] as Instant))
        assertEquals(beforeWait.version, (rawRow[3] as Number).toLong())

        // Healing persists AVAILABLE + restored HP and bumps the row version
        val healed = applyHealPurchase.execute(ApplyHealPurchaseCommand(player, "heal-revive-persist", starter.id, 35))
        assertEquals(35, healed.healedAmount)
        assertEquals(MonsterStatus.AVAILABLE, healed.monster.status)
        assertEquals(35, healed.monster.currentHp)

        val afterHeal = QuarkusTransaction.requiringNew().call { ownedMonsterRepository.findById(starter.id)!! }
        assertEquals(MonsterStatus.AVAILABLE, afterHeal.status)
        assertEquals(35, afterHeal.currentHp)
        assertEquals(beforeWait.version + 1L, afterHeal.version)
        assertTrue(validateTeamForEncounter.execute(ValidateTeamForEncounterCommand(player)).valid)
    }

    private fun assertConstraintFailure(sql: String) {
        assertThrows(PersistenceException::class.java) {
            QuarkusTransaction.requiringNew().run {
                entityManager.createNativeQuery(sql).executeUpdate()
                entityManager.flush()
            }
        }
    }
}
