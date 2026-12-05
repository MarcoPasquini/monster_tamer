package it.uni.monstertamer.collection.application.usecase

import it.uni.monstertamer.collection.application.command.SaveTeamCommand
import it.uni.monstertamer.collection.application.command.ValidateTeamForEncounterCommand
import it.uni.monstertamer.collection.application.exception.OwnershipViolationException
import it.uni.monstertamer.collection.application.exception.TeamVersionConflictException
import it.uni.monstertamer.collection.application.port.outbound.ClockPort
import it.uni.monstertamer.collection.application.port.outbound.CollectionOperationRepository
import it.uni.monstertamer.collection.application.port.outbound.OwnedMonsterRepository
import it.uni.monstertamer.collection.application.port.outbound.TeamRepository
import it.uni.monstertamer.collection.application.result.TeamResult
import it.uni.monstertamer.collection.domain.exception.DomainRuleException
import it.uni.monstertamer.collection.domain.model.Team
import it.uni.monstertamer.collection.domain.policy.TeamValidationPolicy
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.util.UUID

@ApplicationScoped
class SaveTeamUseCase(
    private val ownedMonsterRepository: OwnedMonsterRepository,
    private val teamRepository: TeamRepository,
    private val operationRepository: CollectionOperationRepository,
    private val assembler: MonsterViewAssembler,
    private val clockPort: ClockPort,
) {
    @Transactional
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

        val speciesById = assembler.resolveSpecies(playerMonsters.map { it.speciesId }.toSet())
        val recoveredMonsters = assembler.recoverDueMonsters(playerMonsters, speciesById, now)
        val recoveredById = recoveredMonsters.associateBy { it.id }

        TeamValidationPolicy.validateSelection(command.monsterIds, recoveredById)

        val updatedTeam = existingTeam?.replaceMonsters(command.monsterIds, now)
            ?: Team.create(UUID.randomUUID(), command.playerId, command.monsterIds, now)
        val savedTeam = teamRepository.save(updatedTeam)

        return assembler.toTeamResult(
            playerId = command.playerId,
            team = savedTeam,
            monstersById = recoveredById,
            speciesById = speciesById,
        )
    }
}

@ApplicationScoped
class ValidateTeamForEncounterUseCase(
    private val ownedMonsterRepository: OwnedMonsterRepository,
    private val teamRepository: TeamRepository,
    private val assembler: MonsterViewAssembler,
    private val clockPort: ClockPort,
) {
    @Transactional
    fun execute(command: ValidateTeamForEncounterCommand): TeamResult {
        val team = teamRepository.findByPlayerId(command.playerId)
        val currentVersion = team?.version ?: 0L
        if (command.expectedVersion != null && command.expectedVersion != currentVersion) {
            throw TeamVersionConflictException(command.expectedVersion, currentVersion)
        }

        val playerMonsters = ownedMonsterRepository.findByPlayerId(command.playerId)
        val speciesById = assembler.resolveSpecies(playerMonsters.map { it.speciesId }.toSet())
        val recoveredMonsters = assembler.recoverDueMonsters(playerMonsters, speciesById, clockPort.now())
        val result = assembler.toTeamResult(
            playerId = command.playerId,
            team = team,
            monstersById = recoveredMonsters.associateBy { it.id },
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
