package it.uni.monstertamer.history.application.port.outbound

import it.uni.monstertamer.history.domain.model.EncounterHistoryEntry
import it.uni.monstertamer.history.domain.model.EncounterOutcome
import java.time.Instant
import java.util.UUID

enum class ProcessedEventResult {
    RECORDED,
    DUPLICATE_ENCOUNTER,
}

data class ProcessedEvent(
    val eventId: UUID,
    val eventType: String,
    val eventVersion: Int,
    val encounterId: UUID,
    val settlementId: UUID,
    val payloadHash: String,
    val correlationId: String?,
    val causationId: String?,
    val processingResult: ProcessedEventResult,
    val processedAt: Instant,
)

interface EncounterHistoryRepository {
    fun insert(entry: EncounterHistoryEntry): EncounterHistoryEntry
    fun findByEncounterId(encounterId: UUID): EncounterHistoryEntry?
    fun findBySettlementId(settlementId: UUID): EncounterHistoryEntry?
    fun findPageByPlayerId(
        playerId: UUID,
        outcome: EncounterOutcome?,
        limit: Int,
        offset: Int,
    ): List<EncounterHistoryEntry>

    fun countByPlayerId(playerId: UUID, outcome: EncounterOutcome?): Long
}

interface ProcessedEventRepository {
    fun findByEventId(eventId: UUID): ProcessedEvent?
    fun record(processedEvent: ProcessedEvent)
    fun countByEncounterId(encounterId: UUID): Long
}

interface EncounterLockPort {
    fun acquireEventLock(eventId: UUID)
    fun acquireEncounterLock(encounterId: UUID)
}

interface ClockPort {
    fun now(): Instant
}
