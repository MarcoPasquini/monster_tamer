package it.uni.monstertamer.encounter.application.usecase

import it.uni.monstertamer.encounter.application.exception.EncounterNotFoundException
import it.uni.monstertamer.encounter.application.exception.OwnershipViolationException
import it.uni.monstertamer.encounter.application.port.outbound.EncounterActionRepository
import it.uni.monstertamer.encounter.application.port.outbound.EncounterRepository
import it.uni.monstertamer.encounter.application.query.GetActiveEncounterQuery
import it.uni.monstertamer.encounter.application.query.GetEncounterByIdQuery
import it.uni.monstertamer.encounter.application.query.ListEncounterActionsQuery
import it.uni.monstertamer.encounter.application.result.ActiveEncounterResult
import it.uni.monstertamer.encounter.application.result.EncounterActionLogResult
import it.uni.monstertamer.encounter.application.result.EncounterResult
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import jakarta.transaction.Transactional.TxType

@ApplicationScoped
class GetActiveEncounterUseCase(
    private val encounterRepository: EncounterRepository,
) {
    @Transactional(TxType.SUPPORTS)
    fun execute(query: GetActiveEncounterQuery): ActiveEncounterResult {
        val active = encounterRepository.findActiveByPlayerId(query.playerId)
        return ActiveEncounterResult(
            active = active != null,
            encounter = active?.let { EncounterResult.from(it) },
        )
    }
}

@ApplicationScoped
class GetEncounterByIdUseCase(
    private val encounterRepository: EncounterRepository,
) {
    @Transactional(TxType.SUPPORTS)
    fun execute(query: GetEncounterByIdQuery): EncounterResult {
        val encounter = encounterRepository.findById(query.encounterId)
            ?: throw EncounterNotFoundException(query.encounterId)
        if (encounter.playerId != query.playerId) {
            throw OwnershipViolationException(
                "Player '${query.playerId}' cannot view encounter '${encounter.id}' owned by another player",
            )
        }
        return EncounterResult.from(encounter)
    }
}

@ApplicationScoped
class ListEncounterActionsUseCase(
    private val encounterRepository: EncounterRepository,
    private val actionRepository: EncounterActionRepository,
) {
    @Transactional(TxType.SUPPORTS)
    fun execute(query: ListEncounterActionsQuery): EncounterActionLogResult {
        val encounter = encounterRepository.findById(query.encounterId)
            ?: throw EncounterNotFoundException(query.encounterId)
        if (encounter.playerId != query.playerId) {
            throw OwnershipViolationException(
                "Player '${query.playerId}' cannot view actions for encounter '${encounter.id}' owned by another player",
            )
        }
        val actions = actionRepository.findAllByEncounterIdOrderBySequence(encounter.id)
        return EncounterActionLogResult(
            encounterId = encounter.id,
            actions = actions,
        )
    }
}
