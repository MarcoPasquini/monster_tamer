package it.uni.monstertamer.collection.application.usecase

import it.uni.monstertamer.collection.application.command.SaveTeamCommand
import it.uni.monstertamer.collection.application.command.ValidateTeamForEncounterCommand
import it.uni.monstertamer.collection.application.exception.CatalogUnavailableException
import it.uni.monstertamer.collection.application.exception.EncounterSettlementPendingException
import it.uni.monstertamer.collection.application.exception.OwnershipViolationException
import it.uni.monstertamer.collection.application.exception.TeamVersionConflictException
import it.uni.monstertamer.collection.application.port.outbound.ClockPort
import it.uni.monstertamer.collection.application.port.outbound.CollectionOperationRepository
import it.uni.monstertamer.collection.application.port.outbound.OwnedMonsterRepository
import it.uni.monstertamer.collection.application.port.outbound.TeamRepository
import it.uni.monstertamer.collection.application.result.TeamResult
import it.uni.monstertamer.collection.domain.exception.DomainRuleException
import it.uni.monstertamer.collection.domain.model.CollectionOperationType
import it.uni.monstertamer.collection.domain.model.Team
import it.uni.monstertamer.collection.domain.policy.TeamValidationPolicy
import jakarta.enterprise.context.ApplicationScoped
import java.util.UUID

@ApplicationScoped
class SaveTeamUseCase(
    private val ownedMonsterRepository: OwnedMonsterRepository,
    private val teamRepository: TeamRepository,
    private val operationRepository: CollectionOperationRepository,
    private val assembler: MonsterViewAssembler,
    private val transactionRunner: TransactionRunner,
    private val clockPort: ClockPort,
) {
    fun execute(command: SaveTeamCommand): TeamResult {
        if (command.monsterIds.isEmpty()) {
            throw DomainRuleException(
                code = TeamValidationPolicy.ERR_TEAM_EMPTY,
                title = "Team cannot be saved",
                message = "Select at least one monster for your active team",
            )
        }
        if (command.monsterIds.size > Team.MAX_TEAM_SIZE) {
            throw DomainRuleException(
                code = TeamValidationPolicy.ERR_TEAM_TOO_LARGE,
                title = "Team cannot be saved",
                message = "A team can contain at most ${Team.MAX_TEAM_SIZE} monsters",
            )
        }
        if (command.monsterIds.distinct().size != command.monsterIds.size) {
            throw DomainRuleException(
                code = TeamValidationPolicy.ERR_TEAM_DUPLICATE_MONSTER,
                title = "Team cannot be saved",
                message = "Duplicate monsters are not allowed in a team",
            )
        }

        val initialSpeciesIds = transactionRunner.inNewTransaction {
            ownedMonsterRepository.findByPlayerId(command.playerId).map { it.speciesId }.toSet()
        }
        val speciesById = assembler.resolveSpecies(initialSpeciesIds).toMutableMap()

        repeat(MAX_SPECIES_ATTEMPTS) { attempt ->
            try {
                return transactionRunner.inNewTransaction {
                    operationRepository.acquireLock("player:${command.playerId}")
                    val now = clockPort.now()
                    val existingTeam = teamRepository.findByPlayerIdForUpdate(command.playerId)
                    val currentVersion = existingTeam?.version ?: 0L
                    if (command.expectedVersion != null && command.expectedVersion != currentVersion) {
                        throw TeamVersionConflictException(command.expectedVersion, currentVersion)
                    }

                    val playerMonsters = ownedMonsterRepository.findByPlayerIdForUpdate(command.playerId)
                    val playerMonsterById = playerMonsters.associateBy { it.id }

                    val missingIds = command.monsterIds.filter { it !in playerMonsterById }
                    if (missingIds.isNotEmpty()) {
                        val foreignMonsters = ownedMonsterRepository.findByIds(missingIds)
                        val foreign = foreignMonsters.firstOrNull { it.playerId != command.playerId }
                        if (foreign != null) {
                            throw OwnershipViolationException(
                                "Player '${command.playerId}' cannot assign monster '${foreign.id}' owned by another player",
                            )
                        }
                    }

                    val missingSpeciesIds = playerMonsters.map { it.speciesId }.filter { it !in speciesById }.toSet()
                    if (missingSpeciesIds.isNotEmpty()) {
                        throw UnresolvedSpeciesInTransactionException(missingSpeciesIds)
                    }

                    TeamValidationPolicy.validateSelection(command.monsterIds, playerMonsterById)

                    val updatedTeam = existingTeam?.replaceMonsters(command.monsterIds, now)
                        ?: Team.create(UUID.randomUUID(), command.playerId, command.monsterIds, now)
                    val savedTeam = teamRepository.save(updatedTeam)

                    assembler.toTeamResult(
                        playerId = command.playerId,
                        team = savedTeam,
                        monstersById = playerMonsterById,
                        speciesById = speciesById,
                    )
                }
            } catch (missing: UnresolvedSpeciesInTransactionException) {
                if (attempt == MAX_SPECIES_ATTEMPTS - 1) {
                    throw CatalogUnavailableException(
                        "Concurrent roster updates introduced unresolved species '${missing.missingSpeciesIds.first()}'",
                        missing,
                    )
                }
                speciesById.putAll(assembler.resolveSpecies(missing.missingSpeciesIds))
            }
        }
        throw CatalogUnavailableException("Unable to resolve monster species for team update")
    }

    companion object {
        private const val MAX_SPECIES_ATTEMPTS = 2
    }
}

@ApplicationScoped
class ValidateTeamForEncounterUseCase(
    private val ownedMonsterRepository: OwnedMonsterRepository,
    private val teamRepository: TeamRepository,
    private val operationRepository: CollectionOperationRepository,
    private val assembler: MonsterViewAssembler,
    private val transactionRunner: TransactionRunner,
) {
    fun execute(command: ValidateTeamForEncounterCommand): TeamResult {
        val (team, playerMonsters) = transactionRunner.inNewTransaction {
            command.lastCompletedEncounterId?.let { encounterId ->
                val applied = operationRepository.findByTypeAndKey(
                    operationType = CollectionOperationType.ENCOUNTER_CONSEQUENCES,
                    operationKey = encounterId.toString(),
                )
                if (applied == null || applied.playerId != command.playerId) {
                    throw EncounterSettlementPendingException(encounterId)
                }
            }
            val foundTeam = teamRepository.findByPlayerId(command.playerId)
            val currentVersion = foundTeam?.version ?: 0L
            if (command.expectedVersion != null && command.expectedVersion != currentVersion) {
                throw TeamVersionConflictException(command.expectedVersion, currentVersion)
            }
            foundTeam to ownedMonsterRepository.findByPlayerId(command.playerId)
        }
        val speciesById = assembler.resolveSpecies(playerMonsters.map { it.speciesId }.toSet())
        val result = assembler.toTeamResult(
            playerId = command.playerId,
            team = team,
            monstersById = playerMonsters.associateBy { it.id },
            speciesById = speciesById,
        )
        if (!result.valid) {
            val firstError = result.validationErrors.firstOrNull() ?: TeamValidationPolicy.ERR_TEAM_EMPTY
            throw DomainRuleException(
                code = firstError,
                title = "Active team is not valid for an encounter",
                message = when (firstError) {
                    TeamValidationPolicy.ERR_TEAM_EMPTY -> "Select at least one monster before starting an encounter"
                    TeamValidationPolicy.ERR_TEAM_MONSTER_INELIGIBLE ->
                        "Remove or heal exhausted monsters before starting an encounter"
                    else -> "Active team failed validation ($firstError)"
                },
            )
        }
        return result
    }
}
