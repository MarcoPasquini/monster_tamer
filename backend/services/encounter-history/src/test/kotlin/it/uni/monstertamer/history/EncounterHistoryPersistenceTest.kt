package it.uni.monstertamer.history

import io.quarkus.narayana.jta.QuarkusTransaction
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import it.uni.monstertamer.history.application.exception.InvalidIntegrationEventException
import it.uni.monstertamer.history.application.port.outbound.EncounterHistoryRepository
import it.uni.monstertamer.history.application.port.outbound.ProcessedEvent
import it.uni.monstertamer.history.application.port.outbound.ProcessedEventRepository
import it.uni.monstertamer.history.application.port.outbound.ProcessedEventResult
import it.uni.monstertamer.history.application.result.RecordHistoryStatus
import it.uni.monstertamer.history.application.usecase.RecordEncounterHistoryUseCase
import it.uni.monstertamer.history.domain.model.AcquisitionOutcome
import it.uni.monstertamer.history.domain.model.EncounterOutcome
import it.uni.monstertamer.history.domain.model.RewardSummary
import jakarta.inject.Inject
import jakarta.persistence.EntityManager
import jakarta.persistence.PersistenceException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@QuarkusTest
@TestProfile(EncounterHistoryTestProfile::class)
class EncounterHistoryPersistenceTest {
    @Inject
    lateinit var historyRepository: EncounterHistoryRepository

    @Inject
    lateinit var processedEventRepository: ProcessedEventRepository

    @Inject
    lateinit var recordEncounterHistoryUseCase: RecordEncounterHistoryUseCase

    @Inject
    lateinit var entityManager: EntityManager

    @Test
    fun `persists and reloads victory defeat and flight snapshots with reverse chronological player-isolated queries`() {
        val playerA = UUID.randomUUID()
        val playerB = UUID.randomUUID()

        val victoryCmd = TestHistoryFixtures.victoryAcquiredCommand(
            playerId = playerA,
            completedAt = Instant.parse("2026-12-10T09:00:00Z"),
        )
        val upgradedCmd = TestHistoryFixtures.victoryUpgradedCommand(
            playerId = playerA,
            completedAt = Instant.parse("2026-12-10T10:00:00Z"),
        )
        val defeatCmd = TestHistoryFixtures.defeatCommand(
            playerId = playerA,
            completedAt = Instant.parse("2026-12-10T11:00:00Z"),
        )
        val flightCmd = TestHistoryFixtures.flightCommand(
            playerId = playerA,
            completedAt = Instant.parse("2026-12-10T12:00:00Z"),
        )
        val otherCmd = TestHistoryFixtures.victoryDuplicateBonusCommand(
            playerId = playerB,
            completedAt = Instant.parse("2026-12-10T13:00:00Z"),
        )

        listOf(victoryCmd, upgradedCmd, defeatCmd, flightCmd, otherCmd).forEach { cmd ->
            val result = recordEncounterHistoryUseCase.execute(cmd)
            assertEquals(RecordHistoryStatus.RECORDED, result.status)
        }

        val page = QuarkusTransaction.requiringNew().call {
            historyRepository.findPageByPlayerId(playerA, null, 10, 0)
        }
        assertEquals(4, page.size)
        assertEquals(
            listOf(flightCmd.encounterId, defeatCmd.encounterId, upgradedCmd.encounterId, victoryCmd.encounterId),
            page.map { it.encounterId },
        )

        val reloadedVictory = QuarkusTransaction.requiringNew().call {
            historyRepository.findByEncounterId(victoryCmd.encounterId)
        }
        assertNotNull(reloadedVictory)
        assertEquals(AcquisitionOutcome.ACQUIRED, reloadedVictory!!.consequences.acquisitionOutcome)
        assertEquals("pyrokit", reloadedVictory.consequences.acquiredMonster?.speciesCode)
        assertEquals(2, reloadedVictory.team.size)
        assertEquals("Ember Claw", reloadedVictory.opponent.abilities.single().name)

        val reloadedDefeat = QuarkusTransaction.requiringNew().call {
            historyRepository.findByEncounterId(defeatCmd.encounterId)
        }
        assertNotNull(reloadedDefeat)
        assertEquals(1, reloadedDefeat!!.consequences.lostMonsters.size)
        assertEquals(1, reloadedDefeat.consequences.knockedDownMonsters.size)

        val victoriesOnly = QuarkusTransaction.requiringNew().call {
            historyRepository.findPageByPlayerId(playerA, EncounterOutcome.VICTORY, 10, 0)
        }
        assertEquals(2, victoriesOnly.size)
        assertEquals(listOf(upgradedCmd.encounterId, victoryCmd.encounterId), victoriesOnly.map { it.encounterId })

        // Verify BIGINT coin columns support 64-bit rewards exceeding Int.MAX_VALUE
        val largeRewardCmd = TestHistoryFixtures.victoryDuplicateBonusCommand(
            playerId = playerA,
            completedAt = Instant.parse("2026-12-10T14:00:00Z"),
        ).let { base ->
            base.copy(
                rewards = RewardSummary(
                    totalCoins = 4_500_000_000L,
                    baseCoins = 3_000_000_000L,
                    duplicateBonusCoins = 1_500_000_000L,
                    walletTransactionId = base.rewards.walletTransactionId,
                ),
            )
        }
        assertEquals(RecordHistoryStatus.RECORDED, recordEncounterHistoryUseCase.execute(largeRewardCmd).status)
        val reloadedLarge = QuarkusTransaction.requiringNew().call {
            historyRepository.findByEncounterId(largeRewardCmd.encounterId)
        }
        assertNotNull(reloadedLarge)
        assertEquals(4_500_000_000L, reloadedLarge!!.rewards.totalCoins)
        assertEquals(3_000_000_000L, reloadedLarge.rewards.baseCoins)
        assertEquals(1_500_000_000L, reloadedLarge.rewards.duplicateBonusCoins)
    }

    @Test
    fun `database unique and check constraints reject duplicate encounterId settlementId and invalid non-victory rewards`() {
        val playerId = UUID.randomUUID()
        val entry = TestHistoryFixtures.entryFrom(TestHistoryFixtures.victoryAcquiredCommand(playerId = playerId))

        QuarkusTransaction.requiringNew().run {
            historyRepository.insert(entry)
        }

        // Duplicate encounter_id violates uq_encounter_history_entries_encounter_id
        assertThrows(PersistenceException::class.java) {
            QuarkusTransaction.requiringNew().run {
                historyRepository.insert(
                    entry.copy(
                        id = UUID.randomUUID(),
                        settlementId = UUID.randomUUID(),
                    ),
                )
            }
        }

        // Duplicate settlement_id violates uq_encounter_history_entries_settlement_id
        assertThrows(PersistenceException::class.java) {
            QuarkusTransaction.requiringNew().run {
                historyRepository.insert(
                    entry.copy(
                        id = UUID.randomUUID(),
                        encounterId = UUID.randomUUID(),
                    ),
                )
            }
        }

        // Database CHECK constraint rejects FLIGHT row with non-zero coins even if bypassing domain code
        assertThrows(PersistenceException::class.java) {
            QuarkusTransaction.requiringNew().run {
                entityManager.createNativeQuery(
                    """
                    INSERT INTO encounter_history.encounter_history_entries (
                        id, encounter_id, settlement_id, player_id, outcome,
                        completed_at, settled_at, recorded_at, total_turns, threshold,
                        coins_earned, base_coins, duplicate_bonus_coins, wallet_transaction_id,
                        acquisition_outcome, opponent_species_id, opponent_species_name, opponent_level,
                        opponent_snapshot, team_snapshot, consequences_snapshot
                    ) VALUES (
                        :id, :encounterId, :settlementId, :playerId, 'FLIGHT',
                        now(), now(), now(), 1, 0,
                        50, 50, 0, NULL,
                        'NONE', :speciesId, 'Pyrokit', 5,
                        '{}'::jsonb, '[]'::jsonb, '{}'::jsonb
                    )
                    """.trimIndent(),
                )
                    .setParameter("id", UUID.randomUUID())
                    .setParameter("encounterId", UUID.randomUUID())
                    .setParameter("settlementId", UUID.randomUUID())
                    .setParameter("playerId", playerId)
                    .setParameter("speciesId", TestHistoryFixtures.PYROKIT_SPECIES_ID)
                    .executeUpdate()
            }
        }
    }

    @Test
    fun `processed event failure rolls back history insert atomically within local transaction`() {
        val existingEventId = UUID.randomUUID()
        val now = Instant.parse("2026-12-10T14:00:00Z")
        val dummyHash = "a".repeat(64)

        QuarkusTransaction.requiringNew().run {
            processedEventRepository.record(
                ProcessedEvent(
                    eventId = existingEventId,
                    eventType = "encounter.settlement.completed.v1",
                    eventVersion = 1,
                    encounterId = UUID.randomUUID(),
                    settlementId = UUID.randomUUID(),
                    payloadHash = dummyHash,
                    correlationId = "corr-pre",
                    causationId = null,
                    processingResult = ProcessedEventResult.RECORDED,
                    processedAt = now,
                ),
            )
        }

        val entry = TestHistoryFixtures.entryFrom(TestHistoryFixtures.victoryAcquiredCommand())
        assertThrows(PersistenceException::class.java) {
            QuarkusTransaction.requiringNew().run {
                historyRepository.insert(entry)
                processedEventRepository.record(
                    ProcessedEvent(
                        eventId = existingEventId,
                        eventType = "encounter.settlement.completed.v1",
                        eventVersion = 1,
                        encounterId = entry.encounterId,
                        settlementId = entry.settlementId,
                        payloadHash = dummyHash,
                        correlationId = "corr-fail",
                        causationId = null,
                        processingResult = ProcessedEventResult.RECORDED,
                        processedAt = now,
                    ),
                )
            }
        }

        val reloaded = QuarkusTransaction.requiringNew().call {
            historyRepository.findByEncounterId(entry.encounterId)
        }
        assertNull(reloaded, "History entry insert must roll back when processed_events insert fails")
    }

    @Test
    fun `concurrent settlement deliveries for the same encounterId produce exactly one immutable history entry`() {
        val playerId = UUID.randomUUID()
        val sharedEncounterId = UUID.randomUUID()
        val sharedSettlementId = UUID.randomUUID()
        val cmd1 = TestHistoryFixtures.victoryAcquiredCommand(
            playerId = playerId,
            encounterId = sharedEncounterId,
            settlementId = sharedSettlementId,
            eventId = UUID.randomUUID(),
        )
        val cmd2 = cmd1.copy(eventId = UUID.randomUUID())

        val barrier = CyclicBarrier(2)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val futures = listOf(cmd1, cmd2).map { cmd ->
                executor.submit(
                    Callable {
                        barrier.await(10, TimeUnit.SECONDS)
                        recordEncounterHistoryUseCase.execute(cmd)
                    },
                )
            }
            val results = futures.map { it.get(15, TimeUnit.SECONDS) }
            val statuses = results.map { it.status }.toSet()
            assertEquals(setOf(RecordHistoryStatus.RECORDED, RecordHistoryStatus.DUPLICATE_ENCOUNTER), statuses)
            assertEquals(results[0].entry?.id, results[1].entry?.id)

            val totalForPlayer = QuarkusTransaction.requiringNew().call {
                historyRepository.countByPlayerId(playerId, null)
            }
            assertEquals(1L, totalForPlayer)
            val processedCount = QuarkusTransaction.requiringNew().call {
                processedEventRepository.countByEncounterId(sharedEncounterId)
            }
            assertEquals(2L, processedCount)
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `persists canonical payloadHash and rejects conflicting eventId reuse without altering existing entry`() {
        val playerId = UUID.randomUUID()
        val original = TestHistoryFixtures.victoryAcquiredCommand(playerId = playerId)

        val first = recordEncounterHistoryUseCase.execute(original)
        assertEquals(RecordHistoryStatus.RECORDED, first.status)

        // Exact equivalent repetition -> DUPLICATE_EVENT
        val repeat = recordEncounterHistoryUseCase.execute(original)
        assertEquals(RecordHistoryStatus.DUPLICATE_EVENT, repeat.status)
        assertEquals(first.entry?.id, repeat.entry?.id)

        // Same eventId + different encounterId -> rejected
        val differentEncounter = TestHistoryFixtures.victoryAcquiredCommand(
            eventId = original.eventId,
            playerId = playerId,
        )
        assertThrows(InvalidIntegrationEventException::class.java) {
            recordEncounterHistoryUseCase.execute(differentEncounter)
        }

        // Same eventId + same encounterId + different settlementId -> rejected
        assertThrows(InvalidIntegrationEventException::class.java) {
            recordEncounterHistoryUseCase.execute(original.copy(settlementId = UUID.randomUUID()))
        }

        // Same eventId + same encounterId + same settlementId + different payload -> rejected
        assertThrows(InvalidIntegrationEventException::class.java) {
            recordEncounterHistoryUseCase.execute(
                original.copy(
                    rewards = RewardSummary(totalCoins = 777, baseCoins = 777, duplicateBonusCoins = 0),
                ),
            )
        }

        val persistedEntry = QuarkusTransaction.requiringNew().call {
            historyRepository.findByEncounterId(original.encounterId)
        }
        assertNotNull(persistedEntry)
        assertEquals(120L, persistedEntry!!.rewards.totalCoins)
        assertNull(
            QuarkusTransaction.requiringNew().call {
                historyRepository.findByEncounterId(differentEncounter.encounterId)
            },
        )
        val storedProcessed = QuarkusTransaction.requiringNew().call {
            processedEventRepository.findByEventId(original.eventId)
        }
        assertNotNull(storedProcessed)
        assertEquals(original.canonicalPayloadHash(), storedProcessed!!.payloadHash)
        assertEquals(original.encounterId, storedProcessed.encounterId)
        assertEquals(original.settlementId, storedProcessed.settlementId)
    }

    @Test
    fun `concurrent eventId collision across different encounters records one entry and rejects the conflicting encounter`() {
        val playerId = UUID.randomUUID()
        val sharedEventId = UUID.randomUUID()
        val cmdA = TestHistoryFixtures.victoryAcquiredCommand(
            eventId = sharedEventId,
            playerId = playerId,
        )
        val cmdB = TestHistoryFixtures.flightCommand(
            eventId = sharedEventId,
            playerId = playerId,
        )

        val barrier = CyclicBarrier(2)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val futures = listOf(cmdA, cmdB).map { cmd ->
                executor.submit(
                    Callable {
                        barrier.await(10, TimeUnit.SECONDS)
                        recordEncounterHistoryUseCase.execute(cmd)
                    },
                )
            }

            val outcomes = futures.map { future ->
                try {
                    Result.success(future.get(15, TimeUnit.SECONDS))
                } catch (exception: ExecutionException) {
                    Result.failure(exception.cause ?: exception)
                }
            }

            val successes = outcomes.mapNotNull { it.getOrNull() }
            val failures = outcomes.mapNotNull { it.exceptionOrNull() }

            assertEquals(1, successes.size, "Exactly one colliding command should succeed")
            assertEquals(RecordHistoryStatus.RECORDED, successes.single().status)
            assertEquals(1, failures.size, "Exactly one colliding command should fail as invalid")
            assertTrue(
                failures.single() is InvalidIntegrationEventException,
                "Expected InvalidIntegrationEventException, got ${failures.single()}",
            )

            val winnerEncounterId = successes.single().entry!!.encounterId
            val loserEncounterId = if (winnerEncounterId == cmdA.encounterId) cmdB.encounterId else cmdA.encounterId

            val totalForPlayer = QuarkusTransaction.requiringNew().call {
                historyRepository.countByPlayerId(playerId, null)
            }
            assertEquals(1L, totalForPlayer)
            assertNotNull(
                QuarkusTransaction.requiringNew().call {
                    historyRepository.findByEncounterId(winnerEncounterId)
                },
            )
            assertNull(
                QuarkusTransaction.requiringNew().call {
                    historyRepository.findByEncounterId(loserEncounterId)
                },
            )
            val storedProcessed = QuarkusTransaction.requiringNew().call {
                processedEventRepository.findByEventId(sharedEventId)
            }
            assertNotNull(storedProcessed)
            assertEquals(winnerEncounterId, storedProcessed!!.encounterId)
        } finally {
            executor.shutdownNow()
        }
    }
}
