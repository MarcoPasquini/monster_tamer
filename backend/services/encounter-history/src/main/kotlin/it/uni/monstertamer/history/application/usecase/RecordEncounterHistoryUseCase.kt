package it.uni.monstertamer.history.application.usecase

import it.uni.monstertamer.history.application.command.RecordEncounterHistoryCommand
import it.uni.monstertamer.history.application.exception.InvalidIntegrationEventException
import it.uni.monstertamer.history.application.port.outbound.ClockPort
import it.uni.monstertamer.history.application.port.outbound.EncounterHistoryRepository
import it.uni.monstertamer.history.application.port.outbound.EncounterLockPort
import it.uni.monstertamer.history.application.port.outbound.ProcessedEvent
import it.uni.monstertamer.history.application.port.outbound.ProcessedEventRepository
import it.uni.monstertamer.history.application.port.outbound.ProcessedEventResult
import it.uni.monstertamer.history.application.result.RecordEncounterHistoryResult
import it.uni.monstertamer.history.application.result.RecordHistoryStatus
import it.uni.monstertamer.history.domain.exception.DomainValidationException
import it.uni.monstertamer.history.domain.model.EncounterHistoryEntry
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.util.UUID

@ApplicationScoped
class RecordEncounterHistoryUseCase(
    private val historyRepository: EncounterHistoryRepository,
    private val processedEventRepository: ProcessedEventRepository,
    private val encounterLockPort: EncounterLockPort,
    private val clockPort: ClockPort,
) {
    @Transactional
    fun execute(command: RecordEncounterHistoryCommand): RecordEncounterHistoryResult {
        encounterLockPort.acquireEventLock(command.eventId)
        encounterLockPort.acquireEncounterLock(command.encounterId)

        val payloadHash = command.canonicalPayloadHash()
        val existingProcessed = processedEventRepository.findByEventId(command.eventId)
        if (existingProcessed != null) {
            verifyEquivalentRepetition(existingProcessed, command, payloadHash)
            val existing = historyRepository.findByEncounterId(command.encounterId)
                ?: throw InvalidIntegrationEventException(
                    "Processed event '${command.eventId}' references missing history entry for encounter '${command.encounterId}'",
                )
            return RecordEncounterHistoryResult(
                status = RecordHistoryStatus.DUPLICATE_EVENT,
                entry = existing,
            )
        }

        val now = clockPort.now()
        val existingByEncounter = historyRepository.findByEncounterId(command.encounterId)
        if (existingByEncounter != null) {
            processedEventRepository.record(
                ProcessedEvent(
                    eventId = command.eventId,
                    eventType = command.eventType,
                    eventVersion = command.eventVersion,
                    encounterId = command.encounterId,
                    settlementId = command.settlementId,
                    payloadHash = payloadHash,
                    correlationId = command.correlationId,
                    causationId = command.causationId,
                    processingResult = ProcessedEventResult.DUPLICATE_ENCOUNTER,
                    processedAt = now,
                ),
            )
            return RecordEncounterHistoryResult(
                status = RecordHistoryStatus.DUPLICATE_ENCOUNTER,
                entry = existingByEncounter,
            )
        }

        val existingBySettlement = historyRepository.findBySettlementId(command.settlementId)
        if (existingBySettlement != null) {
            throw InvalidIntegrationEventException(
                "Settlement '${command.settlementId}' is already recorded for encounter '${existingBySettlement.encounterId}'",
            )
        }

        val entry = try {
            EncounterHistoryEntry.record(
                id = UUID.randomUUID(),
                encounterId = command.encounterId,
                settlementId = command.settlementId,
                playerId = command.playerId,
                outcome = command.outcome,
                completedAt = command.completedAt,
                settledAt = command.settledAt,
                recordedAt = now,
                totalTurns = command.totalTurns,
                threshold = command.threshold,
                opponent = command.opponent,
                team = command.team,
                rewards = command.rewards,
                consequences = command.consequences,
            )
        } catch (exception: DomainValidationException) {
            throw InvalidIntegrationEventException(exception.message, exception)
        }

        val saved = historyRepository.insert(entry)
        processedEventRepository.record(
            ProcessedEvent(
                eventId = command.eventId,
                eventType = command.eventType,
                eventVersion = command.eventVersion,
                encounterId = command.encounterId,
                settlementId = command.settlementId,
                payloadHash = payloadHash,
                correlationId = command.correlationId,
                causationId = command.causationId,
                processingResult = ProcessedEventResult.RECORDED,
                processedAt = now,
            ),
        )
        return RecordEncounterHistoryResult(
            status = RecordHistoryStatus.RECORDED,
            entry = saved,
        )
    }

    private fun verifyEquivalentRepetition(
        existing: ProcessedEvent,
        command: RecordEncounterHistoryCommand,
        payloadHash: String,
    ) {
        if (existing.encounterId != command.encounterId) {
            throw InvalidIntegrationEventException(
                "Conflicting reuse of eventId '${command.eventId}': already recorded for encounter '${existing.encounterId}', received '${command.encounterId}'",
            )
        }
        if (existing.settlementId != command.settlementId) {
            throw InvalidIntegrationEventException(
                "Conflicting reuse of eventId '${command.eventId}': already recorded for settlement '${existing.settlementId}', received '${command.settlementId}'",
            )
        }
        if (existing.eventType != command.eventType || existing.eventVersion != command.eventVersion) {
            throw InvalidIntegrationEventException(
                "Conflicting reuse of eventId '${command.eventId}': event metadata mismatch " +
                    "(recorded ${existing.eventType}/v${existing.eventVersion}, received ${command.eventType}/v${command.eventVersion})",
            )
        }
        if (existing.payloadHash != payloadHash) {
            throw InvalidIntegrationEventException(
                "Conflicting reuse of eventId '${command.eventId}' for encounter '${command.encounterId}': payload fingerprint mismatch",
            )
        }
    }
}
