package it.uni.monstertamer.encounter.application.usecase

import it.uni.monstertamer.encounter.application.command.ExecuteEncounterActionCommand
import it.uni.monstertamer.encounter.application.exception.CommandIdReusedException
import it.uni.monstertamer.encounter.application.exception.EncounterNotFoundException
import it.uni.monstertamer.encounter.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.encounter.application.exception.OwnershipViolationException
import it.uni.monstertamer.encounter.application.port.outbound.ClockPort
import it.uni.monstertamer.encounter.application.port.outbound.CorrelationContextPort
import it.uni.monstertamer.encounter.application.port.outbound.EncounterActionRepository
import it.uni.monstertamer.encounter.application.port.outbound.EncounterPolicySettings
import it.uni.monstertamer.encounter.application.port.outbound.EncounterRepository
import it.uni.monstertamer.encounter.application.port.outbound.OutboxRepository
import it.uni.monstertamer.encounter.application.port.outbound.RandomSource
import it.uni.monstertamer.encounter.application.result.EncounterResult
import it.uni.monstertamer.encounter.application.result.ExecuteEncounterActionResult
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.util.UUID

@ApplicationScoped
class ExecuteEncounterActionUseCase(
    private val encounterRepository: EncounterRepository,
    private val actionRepository: EncounterActionRepository,
    private val outboxRepository: OutboxRepository,
    private val policySettings: EncounterPolicySettings,
    private val randomSource: RandomSource,
    private val clockPort: ClockPort,
    private val correlationContextPort: CorrelationContextPort,
) {
    @Transactional
    fun execute(command: ExecuteEncounterActionCommand): ExecuteEncounterActionResult {
        val normalizedIdemKey = IdempotencySupport.normalizeOptionalKey(command.idempotencyKey)
        val actionFingerprint = IdempotencySupport.actionFingerprint(command.action)
        val idemFingerprint = IdempotencySupport.idempotencyActionFingerprint(command.commandId, command.action)

        val encounter = encounterRepository.findByIdForUpdate(command.encounterId)
            ?: throw EncounterNotFoundException(command.encounterId)
        if (encounter.playerId != command.playerId) {
            throw OwnershipViolationException(
                "Player '${command.playerId}' cannot execute actions on encounter '${encounter.id}' owned by another player",
            )
        }

        if (normalizedIdemKey != null) {
            actionRepository.findByEncounterIdAndIdempotencyKey(encounter.id, normalizedIdemKey)?.let { recorded ->
                val recordedIdemFingerprint = IdempotencySupport.idempotencyActionFingerprint(
                    recorded.commandId,
                    recorded.action,
                )
                if (recordedIdemFingerprint != idemFingerprint) {
                    throw IdempotencyKeyReusedException(normalizedIdemKey)
                }
                return ExecuteEncounterActionResult(
                    commandId = recorded.commandId,
                    sequenceNumber = recorded.sequenceNumber,
                    actionAppliedAt = recorded.createdAt,
                    turnSummary = recorded.summary,
                    encounter = IdempotencySupport.reconstructEncounterResult(encounter, recorded),
                )
            }
        }

        actionRepository.findByEncounterIdAndCommandId(encounter.id, command.commandId)?.let { recorded ->
            if (recorded.requestFingerprint != actionFingerprint) {
                throw CommandIdReusedException(command.commandId)
            }
            return ExecuteEncounterActionResult(
                commandId = recorded.commandId,
                sequenceNumber = recorded.sequenceNumber,
                actionAppliedAt = recorded.createdAt,
                turnSummary = recorded.summary,
                encounter = IdempotencySupport.reconstructEncounterResult(encounter, recorded),
            )
        }

        val now = clockPort.now()
        val outcome = encounter.executeAction(
            actionRecordId = UUID.randomUUID(),
            commandId = command.commandId,
            idempotencyKey = normalizedIdemKey,
            requestFingerprint = actionFingerprint,
            expectedVersion = command.expectedVersion,
            action = command.action,
            flightPenaltyChancePercent = policySettings.flightPenaltyChancePercent(),
            randomSource = randomSource,
            now = now,
        )

        val savedEncounter = encounterRepository.save(outcome.updatedEncounter)
        val savedRecord = actionRepository.append(outcome.actionRecord)
        outcome.completedEvent?.let { completed ->
            outboxRepository.appendEncounterCompleted(
                eventId = UUID.randomUUID(),
                completed = completed,
                correlationId = correlationContextPort.currentCorrelationId(),
                causationId = command.commandId.toString(),
                createdAt = now,
            )
        }

        return ExecuteEncounterActionResult(
            commandId = savedRecord.commandId,
            sequenceNumber = savedRecord.sequenceNumber,
            actionAppliedAt = savedRecord.createdAt,
            turnSummary = savedRecord.summary,
            encounter = EncounterResult.from(savedEncounter),
        )
    }
}
