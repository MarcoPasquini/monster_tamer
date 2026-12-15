package it.uni.monstertamer.history.application.usecase

import it.uni.monstertamer.history.TestHistoryFixtures
import it.uni.monstertamer.history.application.exception.HistoryEntryNotFoundException
import it.uni.monstertamer.history.application.exception.InvalidIntegrationEventException
import it.uni.monstertamer.history.application.exception.OwnershipViolationException
import it.uni.monstertamer.history.application.port.outbound.ClockPort
import it.uni.monstertamer.history.application.port.outbound.EncounterHistoryRepository
import it.uni.monstertamer.history.application.port.outbound.EncounterLockPort
import it.uni.monstertamer.history.application.port.outbound.ProcessedEvent
import it.uni.monstertamer.history.application.port.outbound.ProcessedEventRepository
import it.uni.monstertamer.history.application.port.outbound.ProcessedEventResult
import it.uni.monstertamer.history.application.query.GetEncounterHistoryEntryQuery
import it.uni.monstertamer.history.application.query.ListEncounterHistoryQuery
import it.uni.monstertamer.history.application.result.RecordHistoryStatus
import it.uni.monstertamer.history.domain.exception.DomainValidationException
import it.uni.monstertamer.history.domain.model.EncounterHistoryEntry
import it.uni.monstertamer.history.domain.model.EncounterOutcome
import it.uni.monstertamer.history.domain.model.RewardSummary
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class HistoryUseCasesTest {
    private class InMemoryHistoryRepository : EncounterHistoryRepository {
        val entriesByEncounterId = LinkedHashMap<UUID, EncounterHistoryEntry>()

        override fun insert(entry: EncounterHistoryEntry): EncounterHistoryEntry {
            entriesByEncounterId[entry.encounterId] = entry
            return entry
        }

        override fun findByEncounterId(encounterId: UUID): EncounterHistoryEntry? =
            entriesByEncounterId[encounterId]

        override fun findBySettlementId(settlementId: UUID): EncounterHistoryEntry? =
            entriesByEncounterId.values.firstOrNull { it.settlementId == settlementId }

        override fun findPageByPlayerId(
            playerId: UUID,
            outcome: EncounterOutcome?,
            limit: Int,
            offset: Int,
        ): List<EncounterHistoryEntry> = entriesByEncounterId.values
            .filter { it.playerId == playerId && (outcome == null || it.outcome == outcome) }
            .sortedWith(
                compareByDescending<EncounterHistoryEntry> { it.completedAt }
                    .thenByDescending { it.id },
            )
            .drop(offset)
            .take(limit)

        override fun countByPlayerId(playerId: UUID, outcome: EncounterOutcome?): Long =
            entriesByEncounterId.values.count { it.playerId == playerId && (outcome == null || it.outcome == outcome) }.toLong()
    }

    private class InMemoryProcessedEventRepository : ProcessedEventRepository {
        val events = LinkedHashMap<UUID, ProcessedEvent>()

        override fun findByEventId(eventId: UUID): ProcessedEvent? = events[eventId]

        override fun record(processedEvent: ProcessedEvent) {
            events[processedEvent.eventId] = processedEvent
        }

        override fun countByEncounterId(encounterId: UUID): Long =
            events.values.count { it.encounterId == encounterId }.toLong()
    }

    private class RecordingLockPort : EncounterLockPort {
        val acquiredLocks = mutableListOf<String>()
        override fun acquireEventLock(eventId: UUID) {
            acquiredLocks.add("event:$eventId")
        }

        override fun acquireEncounterLock(encounterId: UUID) {
            acquiredLocks.add("encounter:$encounterId")
        }
    }

    private class FixedClock(private var current: Instant) : ClockPort {
        override fun now(): Instant = current
    }

    @Test
    fun `records new encounter entry and handles both duplicate eventId and second eventId for same encounterId`() {
        val historyRepo = InMemoryHistoryRepository()
        val processedRepo = InMemoryProcessedEventRepository()
        val lockPort = RecordingLockPort()
        val fixedNow = Instant.parse("2026-12-10T10:05:00Z")
        val useCase = RecordEncounterHistoryUseCase(historyRepo, processedRepo, lockPort, FixedClock(fixedNow))

        val command = TestHistoryFixtures.victoryAcquiredCommand()
        val first = useCase.execute(command)
        assertEquals(RecordHistoryStatus.RECORDED, first.status)
        assertEquals(1, historyRepo.entriesByEncounterId.size)
        assertEquals(1, processedRepo.events.size)
        assertEquals(ProcessedEventResult.RECORDED, processedRepo.events[command.eventId]?.processingResult)
        assertEquals(command.canonicalPayloadHash(), processedRepo.events[command.eventId]?.payloadHash)
        assertEquals(listOf("event:${command.eventId}", "encounter:${command.encounterId}"), lockPort.acquiredLocks)

        // Exact redelivery with same eventId (even with reordered team slots) -> DUPLICATE_EVENT, no new writes
        val sameEventRetry = useCase.execute(command.copy(team = command.team.reversed()))
        assertEquals(RecordHistoryStatus.DUPLICATE_EVENT, sameEventRetry.status)
        assertEquals(first.entry?.id, sameEventRetry.entry?.id)
        assertEquals(1, historyRepo.entriesByEncounterId.size)
        assertEquals(1, processedRepo.events.size)

        // Distinct eventId for the SAME encounterId -> DUPLICATE_ENCOUNTER, preserves original immutable entry
        val secondEventId = UUID.randomUUID()
        val secondEvent = command.copy(
            eventId = secondEventId,
            rewards = RewardSummary(totalCoins = 999, baseCoins = 999, duplicateBonusCoins = 0),
        )
        val duplicateEncounter = useCase.execute(secondEvent)
        assertEquals(RecordHistoryStatus.DUPLICATE_ENCOUNTER, duplicateEncounter.status)
        assertEquals(first.entry, duplicateEncounter.entry)
        assertEquals(120L, historyRepo.findByEncounterId(command.encounterId)?.rewards?.totalCoins)
        assertEquals(1, historyRepo.entriesByEncounterId.size)
        assertEquals(ProcessedEventResult.DUPLICATE_ENCOUNTER, processedRepo.events[secondEventId]?.processingResult)
    }

    @Test
    fun `rejects conflicting settlementId reuse and invalid domain invariants without writing state`() {
        val historyRepo = InMemoryHistoryRepository()
        val processedRepo = InMemoryProcessedEventRepository()
        val useCase = RecordEncounterHistoryUseCase(
            historyRepo,
            processedRepo,
            RecordingLockPort(),
            FixedClock(Instant.parse("2026-12-10T10:05:00Z")),
        )

        val valid = TestHistoryFixtures.victoryAcquiredCommand()
        useCase.execute(valid)

        // Different encounterId reusing same settlementId -> InvalidIntegrationEventException
        val reusedSettlement = TestHistoryFixtures.victoryAcquiredCommand(settlementId = valid.settlementId)
        assertThrows(InvalidIntegrationEventException::class.java) {
            useCase.execute(reusedSettlement)
        }
        assertEquals(1, historyRepo.entriesByEncounterId.size)

        // Semantically invalid flight with coins -> InvalidIntegrationEventException, nothing written
        val invalidFlight = TestHistoryFixtures.flightCommand().copy(
            rewards = RewardSummary(totalCoins = 50, baseCoins = 50, duplicateBonusCoins = 0),
        )
        assertThrows(InvalidIntegrationEventException::class.java) {
            useCase.execute(invalidFlight)
        }
        assertEquals(null, processedRepo.findByEventId(invalidFlight.eventId))
    }

    @Test
    fun `rejects eventId reuse with different encounterId settlementId or payload content without mutating existing entry`() {
        val historyRepo = InMemoryHistoryRepository()
        val processedRepo = InMemoryProcessedEventRepository()
        val useCase = RecordEncounterHistoryUseCase(
            historyRepo,
            processedRepo,
            RecordingLockPort(),
            FixedClock(Instant.parse("2026-12-10T10:05:00Z")),
        )

        val original = TestHistoryFixtures.victoryAcquiredCommand()
        val recorded = useCase.execute(original)
        assertEquals(RecordHistoryStatus.RECORDED, recorded.status)

        // 1. Exact equivalent repetition -> DUPLICATE_EVENT
        val exactRepeat = useCase.execute(original)
        assertEquals(RecordHistoryStatus.DUPLICATE_EVENT, exactRepeat.status)
        assertEquals(recorded.entry, exactRepeat.entry)

        // 2. Same eventId + different encounterId -> InvalidIntegrationEventException
        val differentEncounter = TestHistoryFixtures.victoryAcquiredCommand(
            eventId = original.eventId,
            playerId = original.playerId,
        )
        assertThrows(InvalidIntegrationEventException::class.java) {
            useCase.execute(differentEncounter)
        }
        assertEquals(null, historyRepo.findByEncounterId(differentEncounter.encounterId))

        // 3. Same eventId + same encounterId + different settlementId -> InvalidIntegrationEventException
        val differentSettlement = original.copy(settlementId = UUID.randomUUID())
        assertThrows(InvalidIntegrationEventException::class.java) {
            useCase.execute(differentSettlement)
        }

        // 4. Same eventId + same encounterId + same settlementId + different payload content -> InvalidIntegrationEventException
        val differentPayload = original.copy(
            rewards = RewardSummary(totalCoins = 999, baseCoins = 999, duplicateBonusCoins = 0),
        )
        assertThrows(InvalidIntegrationEventException::class.java) {
            useCase.execute(differentPayload)
        }

        // Existing history entry and processed_events record remain completely untouched
        assertEquals(1, historyRepo.entriesByEncounterId.size)
        assertEquals(1, processedRepo.events.size)
        assertEquals(recorded.entry, historyRepo.findByEncounterId(original.encounterId))
        assertEquals(120L, historyRepo.findByEncounterId(original.encounterId)?.rewards?.totalCoins)
        assertEquals(original.canonicalPayloadHash(), processedRepo.findByEventId(original.eventId)?.payloadHash)
    }

    @Test
    fun `lists history in reverse chronological order with pagination filtering and enforces ownership on detail`() {
        val historyRepo = InMemoryHistoryRepository()
        val listUseCase = ListEncounterHistoryUseCase(historyRepo)
        val getUseCase = GetEncounterHistoryEntryUseCase(historyRepo)

        val playerA = UUID.randomUUID()
        val playerB = UUID.randomUUID()

        val e1 = TestHistoryFixtures.entryFrom(
            TestHistoryFixtures.victoryAcquiredCommand(
                playerId = playerA,
                completedAt = Instant.parse("2026-12-10T09:00:00Z"),
            ),
        )
        val e2 = TestHistoryFixtures.entryFrom(
            TestHistoryFixtures.flightCommand(
                playerId = playerA,
                completedAt = Instant.parse("2026-12-10T11:00:00Z"),
            ),
        )
        val e3 = TestHistoryFixtures.entryFrom(
            TestHistoryFixtures.defeatCommand(
                playerId = playerA,
                completedAt = Instant.parse("2026-12-10T10:00:00Z"),
            ),
        )
        val otherEntry = TestHistoryFixtures.entryFrom(
            TestHistoryFixtures.victoryAcquiredCommand(
                playerId = playerB,
                completedAt = Instant.parse("2026-12-10T12:00:00Z"),
            ),
        )
        listOf(e1, e2, e3, otherEntry).forEach(historyRepo::insert)

        // Page 1 of player A -> newest first (e2, e3)
        val page1 = listUseCase.execute(ListEncounterHistoryQuery(playerId = playerA, limit = 2, offset = 0))
        assertEquals(3L, page1.totalCount)
        assertTrue(page1.hasMore)
        assertEquals(listOf(e2.encounterId, e3.encounterId), page1.entries.map { it.encounterId })

        // Page 2 -> oldest (e1)
        val page2 = listUseCase.execute(ListEncounterHistoryQuery(playerId = playerA, limit = 2, offset = 2))
        assertEquals(3L, page2.totalCount)
        assertFalse(page2.hasMore)
        assertEquals(listOf(e1.encounterId), page2.entries.map { it.encounterId })

        // Filter by FLIGHT
        val flights = listUseCase.execute(
            ListEncounterHistoryQuery(playerId = playerA, outcome = EncounterOutcome.FLIGHT),
        )
        assertEquals(1L, flights.totalCount)
        assertEquals(e2.encounterId, flights.entries.single().encounterId)

        // Empty player
        val empty = listUseCase.execute(ListEncounterHistoryQuery(playerId = UUID.randomUUID()))
        assertEquals(0L, empty.totalCount)
        assertTrue(empty.entries.isEmpty())
        assertFalse(empty.hasMore)

        // Invalid pagination
        assertThrows(DomainValidationException::class.java) {
            ListEncounterHistoryQuery(playerId = playerA, limit = 0)
        }
        assertThrows(DomainValidationException::class.java) {
            ListEncounterHistoryQuery(playerId = playerA, limit = 101)
        }
        assertThrows(DomainValidationException::class.java) {
            ListEncounterHistoryQuery(playerId = playerA, offset = -1)
        }

        // Detail ownership checks
        assertEquals(e1, getUseCase.execute(GetEncounterHistoryEntryQuery(playerA, e1.encounterId)))
        assertThrows(OwnershipViolationException::class.java) {
            getUseCase.execute(GetEncounterHistoryEntryQuery(playerA, otherEntry.encounterId))
        }
        assertThrows(HistoryEntryNotFoundException::class.java) {
            getUseCase.execute(GetEncounterHistoryEntryQuery(playerA, UUID.randomUUID()))
        }
    }
}
